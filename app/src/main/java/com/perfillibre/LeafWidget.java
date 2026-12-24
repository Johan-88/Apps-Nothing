package com.perfillibre;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** Widget 1x1: hoja llena = perfil oculto; contorno = perfil visible. */
public class LeafWidget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        update(context, Flag.read(context));
    }

    static void update(Context context, boolean hidden) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget);
        views.setImageViewResource(R.id.widget_icon,
                hidden ? R.drawable.ic_leaf : R.drawable.ic_leaf_outline);
        Intent intent = new Intent(context, UnlockActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        views.setOnClickPendingIntent(R.id.widget_icon, PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        AppWidgetManager.getInstance(context)
                .updateAppWidget(new ComponentName(context, LeafWidget.class), views);
    }
}
