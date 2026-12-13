package site.minevex.launcher;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Minimal, sandboxed ContentProvider serving ONLY launcher latest.log for user crash reports.
 */
public final class MinevexFileProvider extends ContentProvider {
    public static final String AUTHORITY = "site.minevex.launcher.apkprovider";

    @Override
    public boolean onCreate() {
        return true;
    }

    private File resolveSafeLog(Uri uri) throws FileNotFoundException {
        if (getContext() == null || uri == null) throw new FileNotFoundException("No context");
        String seg = uri.getLastPathSegment();
        if (!"latest.log".equals(seg)) {
            throw new FileNotFoundException("Unsupported path segment");
        }
        File log = new File(new File(getContext().getFilesDir(), "launcher"), "latest.log");
        if (!log.exists() || !log.isFile()) throw new FileNotFoundException("Log not found");
        return log;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = resolveSafeLog(uri);
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return "text/plain";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        try {
            File f = resolveSafeLog(uri);
            String[] cols = new String[] { OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE };
            MatrixCursor mc = new MatrixCursor(cols, 1);
            mc.addRow(new Object[] { f.getName(), f.length() });
            return mc;
        } catch (Exception e) {
            return null;
        }
    }

    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}
