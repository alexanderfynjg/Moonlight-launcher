package site.minevex.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/**
 * Private non-exported BroadcastReceiver for Android PackageInstaller.Session self-update commits.
 */
public final class ApkInstallReceiver extends BroadcastReceiver {
    public static final String ACTION_INSTALL_RESULT = "site.minevex.launcher.ACTION_SELF_UPDATE_RESULT";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (intent == null) return;
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    ctx.startActivity(confirm);
                } catch (Throwable t) {
                    LauncherLog.append(ctx, "UPDATER", "Failed to launch system installer confirmation: " + t);
                }
            }
        } else if (status == PackageInstaller.STATUS_SUCCESS) {
            LauncherLog.append(ctx, "UPDATER", "Self-update PackageInstaller session succeeded");
            Toast.makeText(ctx, "Minevex Launcher updated!", Toast.LENGTH_SHORT).show();
        } else if (status == PackageInstaller.STATUS_FAILURE_ABORTED) {
            LauncherLog.append(ctx, "UPDATER", "Self-update cancelled by user");
        } else {
            LauncherLog.append(ctx, "UPDATER", "Self-update failed status=" + status + " msg=" + msg);
            Toast.makeText(ctx, "Update install failed: " + (msg != null ? msg : ("code " + status)), Toast.LENGTH_LONG).show();
        }
    }
}
