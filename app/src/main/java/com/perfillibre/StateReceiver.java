package com.perfillibre;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Órdenes del sistema: aviso señuelo y estado del widget. */
public class StateReceiver extends BroadcastReceiver {
    static final String ACTION_ALERT = "com.perfillibre.ALERT";
    static final String ACTION_STATE = "com.perfillibre.STATE";
    static final String EXTRA_HIDDEN = "hidden";
    private static final String CHANNEL = "modo_verde";
    private static final int ID = 1;

    @Override
    public void onReceive(Context context, Intent intent) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (ACTION_ALERT.equals(intent.getAction())) {
            if (!Flag.read(context)) return;
            NotificationChannel channel = new NotificationChannel(CHANNEL,
                    context.getString(R.string.app_name), NotificationManager.IMPORTANCE_DEFAULT);
            channel.setSound(null, null);
            channel.enableVibration(false);
            manager.createNotificationChannel(channel);
            // Sin acción al tocarlo; si se borra, vuelve con el siguiente mensaje
            manager.notify(ID, new Notification.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_leaf)
                    .setContentTitle(context.getString(R.string.alert_title))
                    .setContentText(context.getString(R.string.alert_text))
                    .setOnlyAlertOnce(true)
                    .build());
        } else if (ACTION_STATE.equals(intent.getAction())) {
            boolean hidden = intent.getBooleanExtra(EXTRA_HIDDEN, true);
            if (!hidden) manager.cancel(ID);
            LeafWidget.update(context, hidden);
        }
    }
}
