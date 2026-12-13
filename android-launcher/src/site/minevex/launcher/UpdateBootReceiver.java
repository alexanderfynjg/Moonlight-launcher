package site.minevex.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Restores background update notifications after device reboot / app update
 * and handles periodic AlarmManager update check triggers while the app is closed.
 */
public final class UpdateBootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(final Context context, Intent intent) {
        if (context == null) return;
        final Context app = context.getApplicationContext();
        UpdateNotificationService.scheduleBackgroundChecks(app);

        final PendingResult pr = goAsync();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    UpdateNotificationService.checkAndNotify(app, false);
                } catch (Throwable ignored) {
                } finally {
                    try { pr.finish(); } catch (Throwable ignored) {}
                }
            }
        }, "MinevexAlarmUpdateCheck").start();
    }
}
