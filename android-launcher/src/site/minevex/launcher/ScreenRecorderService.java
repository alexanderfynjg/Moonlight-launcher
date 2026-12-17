package site.minevex.launcher;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.MediaRecorder;
import android.media.MediaScannerConnection;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.IBinder;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Native Android Screen Recorder with MediaProjection + MediaRecorder.
 * Records screen + optional microphone simultaneously, supports Pause/Resume (API 24+),
 * and saves directly to Android Movies/Minevex via MediaStore so videos appear immediately
 * in the user's Gallery / Photos & Videos app.
 */
public final class ScreenRecorderService extends Service {
    public static final String ACTION_START = "site.minevex.launcher.REC_START";
    public static final String ACTION_PAUSE_TOGGLE = "site.minevex.launcher.REC_PAUSE_TOGGLE";
    public static final String ACTION_STOP = "site.minevex.launcher.REC_STOP";

    public static final String EXTRA_RESULT_CODE = "resultCode";
    public static final String EXTRA_RESULT_DATA = "resultData";
    public static final String EXTRA_RES_HEIGHT = "resHeight";
    public static final String EXTRA_FPS = "fps";
    public static final String EXTRA_BITRATE = "bitrate";
    public static final String EXTRA_RECORD_MIC = "recordMic";

    private static final String CHANNEL_ID = "minevex_screen_recorder";
    private static final int NOTIF_ID = 44091;

    public static volatile boolean isRecording = false;
    public static volatile boolean isPaused = false;
    public static volatile long startedAtMs = 0L;
    public static volatile long pausedAccumMs = 0L;
    public static volatile long pauseStartedMs = 0L;
    public static volatile String lastSavedDisplay = "";
    public static volatile String lastError = "";

    private MediaProjection mediaProjection;
    private MediaProjection.Callback projectionCallback;
    private VirtualDisplay virtualDisplay;
    private MediaRecorder mediaRecorder;
    private ParcelFileDescriptor outputPfd;
    private File legacyOutputFile;
    private Uri mediaStoreUri;
    /** True when the output file never got a valid finalize (start failed or
     *  stop() threw): the pending MediaStore entry is deleted instead of
     *  being published as a corrupt gallery video. */
    private boolean discardOutput = false;

    public static int getElapsedSeconds() {
        if (!isRecording || startedAtMs <= 0L) return 0;
        long now = isPaused && pauseStartedMs > 0L ? pauseStartedMs : System.currentTimeMillis();
        long ms = Math.max(0L, now - startedAtMs - pausedAccumMs);
        return (int) (ms / 1000L);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;
        String action = intent.getAction();
        if (ACTION_START.equals(action)) {
            startForegroundNotification();
            int rc = intent.getIntExtra(EXTRA_RESULT_CODE, 0);
            Intent data = intent.getParcelableExtra(EXTRA_RESULT_DATA);
            int resH = intent.getIntExtra(EXTRA_RES_HEIGHT, 720);
            int fps = intent.getIntExtra(EXTRA_FPS, 30);
            int bitrate = intent.getIntExtra(EXTRA_BITRATE, 5_000_000);
            boolean mic = intent.getBooleanExtra(EXTRA_RECORD_MIC, true);
            startRecordingInternal(rc, data, resH, fps, bitrate, mic);
        } else if (ACTION_PAUSE_TOGGLE.equals(action)) {
            togglePauseInternal();
        } else if (ACTION_STOP.equals(action)) {
            stopRecordingInternal();
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private void startForegroundNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "Minevex Screen Recorder", NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(ch);
        }
        Notification.Builder nb = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        Notification n = nb
                .setContentTitle("Minevex Screen Recorder")
                .setContentText("Recording gameplay to Movies/Minevex...")
                .setSmallIcon(android.R.drawable.presence_video_online)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private void startRecordingInternal(int resultCode, Intent data, int targetH, int fps, int bitrate, boolean recordMic) {
        lastError = "";
        discardOutput = false;
        try {
            MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            if (mpm == null || data == null) throw new Exception("MediaProjection unavailable.");
            mediaProjection = mpm.getMediaProjection(resultCode, data);
            if (mediaProjection == null) throw new Exception("Screen capture permission denied.");
            // REQUIRED on Android 14+: createVirtualDisplay() throws
            // IllegalStateException when no callback is registered (official
            // media-projection docs, Resource recovery). Without this the
            // recording never starts on modern Android and the already-created
            // MediaStore entry was published empty/corrupt.
            projectionCallback = new MediaProjection.Callback() {
                @Override public void onStop() {
                    // System ended the session (status-bar chip tap, screen lock,
                    // another projection started): finalize cleanly ourselves.
                    if (isRecording) stopRecordingInternal();
                    stopSelf();
                }
            };
            mediaProjection.registerCallback(projectionCallback, new android.os.Handler(android.os.Looper.getMainLooper()));

            DisplayMetrics dm = new DisplayMetrics();
            WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            int rotation = 0;
            if (wm != null && wm.getDefaultDisplay() != null) {
                wm.getDefaultDisplay().getRealMetrics(dm);
                rotation = wm.getDefaultDisplay().getRotation();
            } else {
                dm = getResources().getDisplayMetrics();
            }
            // getRealMetrics reports the natural (portrait on phones) size even
            // in landscape gameplay; swap when rotated so the recorded video
            // matches the landscape screen instead of being squeezed portrait.
            int naturalW = Math.max(640, dm.widthPixels);
            int naturalH = Math.max(360, dm.heightPixels);
            boolean landscapeRotation = rotation == android.view.Surface.ROTATION_90
                    || rotation == android.view.Surface.ROTATION_270;
            int screenW = landscapeRotation ? Math.max(naturalW, naturalH) : Math.min(naturalW, naturalH);
            int screenH = landscapeRotation ? Math.min(naturalW, naturalH) : Math.max(naturalW, naturalH);
            int density = Math.max(160, dm.densityDpi);

            // Compute even dimensions preserving aspect ratio
            int outH = Math.min(screenH, Math.max(480, targetH));
            int outW = Math.round((float) outH * ((float) screenW / (float) screenH));
            outW = (outW / 2) * 2;
            outH = (outH / 2) * 2;

            String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(new Date());
            String fileName = "Minevex_" + stamp + ".mp4";

            mediaRecorder = new MediaRecorder();
            if (recordMic) {
                mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            }
            mediaRecorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
            mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            mediaRecorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
            if (recordMic) {
                mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                mediaRecorder.setAudioEncodingBitRate(128_000);
                mediaRecorder.setAudioSamplingRate(44_100);
            }
            mediaRecorder.setVideoSize(outW, outH);
            mediaRecorder.setVideoFrameRate(Math.max(24, Math.min(60, fps)));
            mediaRecorder.setVideoEncodingBitRate(Math.max(1_500_000, bitrate));

            if (Build.VERSION.SDK_INT >= 29) {
                ContentResolver cr = getContentResolver();
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Video.Media.DISPLAY_NAME, fileName);
                cv.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
                cv.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Minevex");
                cv.put(MediaStore.Video.Media.IS_PENDING, 1);
                mediaStoreUri = cr.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv);
                if (mediaStoreUri == null) throw new Exception("Could not create video entry in Gallery.");
                outputPfd = cr.openFileDescriptor(mediaStoreUri, "w");
                if (outputPfd == null) throw new Exception("Could not open MediaStore video stream.");
                mediaRecorder.setOutputFile(outputPfd.getFileDescriptor());
                lastSavedDisplay = "Movies/Minevex/" + fileName;
            } else {
                File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "Minevex");
                if (!dir.exists()) dir.mkdirs();
                legacyOutputFile = new File(dir, fileName);
                mediaRecorder.setOutputFile(legacyOutputFile.getAbsolutePath());
                lastSavedDisplay = legacyOutputFile.getAbsolutePath();
            }

            mediaRecorder.prepare();
            virtualDisplay = mediaProjection.createVirtualDisplay(
                    "MinevexRecorder",
                    outW, outH, density,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    mediaRecorder.getSurface(),
                    null, null
            );
            mediaRecorder.start();

            startedAtMs = System.currentTimeMillis();
            pausedAccumMs = 0L;
            pauseStartedMs = 0L;
            isPaused = false;
            isRecording = true;
        } catch (Throwable t) {
            lastError = t.getMessage() != null ? t.getMessage() : t.toString();
            LauncherLog.append(this, "RECORDER", "Start failed: " + lastError);
            discardOutput = true;
            stopRecordingInternal();
            stopSelf();
        }
    }

    private void togglePauseInternal() {
        if (!isRecording || mediaRecorder == null) return;
        try {
            if (!isPaused) {
                mediaRecorder.pause();
                pauseStartedMs = System.currentTimeMillis();
                isPaused = true;
            } else {
                mediaRecorder.resume();
                if (pauseStartedMs > 0L) {
                    pausedAccumMs += Math.max(0L, System.currentTimeMillis() - pauseStartedMs);
                }
                pauseStartedMs = 0L;
                isPaused = false;
            }
        } catch (Throwable t) {
            LauncherLog.append(this, "RECORDER", "Pause toggle error: " + t.getMessage());
        }
    }

    private void stopRecordingInternal() {
        boolean wasRecording = isRecording;
        isRecording = false;
        // stop() while paused throws IllegalStateException on most OEMs, which
        // used to be swallowed and left an unfinalized (corrupt) MP4. Resume
        // first so stop() can write the moov atom properly.
        if (isPaused && mediaRecorder != null) {
            try { mediaRecorder.resume(); } catch (Throwable ignored) {}
        }
        isPaused = false;
        try {
            if (mediaRecorder != null) {
                try { mediaRecorder.stop(); } catch (Throwable t) {
                    // No frames were ever delivered (or stop raced the source):
                    // the file cannot be finalized, so discard it below instead
                    // of publishing a corrupt entry to the gallery.
                    if (wasRecording) discardOutput = true;
                }
            }
        } catch (Throwable ignored) {}
        try {
            if (virtualDisplay != null) {
                virtualDisplay.release();
                virtualDisplay = null;
            }
        } catch (Throwable ignored) {}
        try {
            if (mediaRecorder != null) {
                try { mediaRecorder.reset(); } catch (Throwable ignored) {}
                try { mediaRecorder.release(); } catch (Throwable ignored) {}
                mediaRecorder = null;
            }
        } catch (Throwable ignored) {}
        try {
            if (mediaProjection != null) {
                mediaProjection.stop();
                mediaProjection = null;
            }
        } catch (Throwable ignored) {}
        try {
            if (outputPfd != null) {
                outputPfd.close();
                outputPfd = null;
            }
        } catch (Throwable ignored) {}

        // Publish into Android Gallery / Photos & Videos. A failed start or a
        // failed stop() never finalized the MP4, so delete the pending entry
        // instead of publishing a corrupt file the gallery cannot play.
        if (Build.VERSION.SDK_INT >= 29 && mediaStoreUri != null) {
            if (discardOutput) {
                try { getContentResolver().delete(mediaStoreUri, null, null); } catch (Throwable ignored) {}
            } else {
                try {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.Video.Media.IS_PENDING, 0);
                    getContentResolver().update(mediaStoreUri, cv, null, null);
                } catch (Throwable ignored) {}
            }
            mediaStoreUri = null;
        } else if (legacyOutputFile != null && legacyOutputFile.exists() && discardOutput) {
            try { legacyOutputFile.delete(); } catch (Throwable ignored) {}
            legacyOutputFile = null;
        } else if (legacyOutputFile != null && legacyOutputFile.exists()) {
            try {
                MediaScannerConnection.scanFile(this, new String[] { legacyOutputFile.getAbsolutePath() }, new String[] { "video/mp4" }, null);
            } catch (Throwable ignored) {}
            legacyOutputFile = null;
        }
        try { stopForeground(true); } catch (Throwable ignored) {}
    }

    @Override
    public void onDestroy() {
        if (isRecording) stopRecordingInternal();
        super.onDestroy();
    }
}
