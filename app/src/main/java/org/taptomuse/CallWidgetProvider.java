package org.taptomuse;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** Home-screen widget trigger — prototype path and degraded-mode fallback. */
public class CallWidgetProvider extends AppWidgetProvider {
    @Override
    public void onUpdate(Context c, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) {
            RemoteViews views = new RemoteViews(c.getPackageName(), R.layout.widget_layout);
            Intent tap = new Intent(c, CallWidgetProvider.class)
                    .setAction("org.taptomuse.WIDGET_CALL");
            PendingIntent pi = PendingIntent.getBroadcast(c, id, tap,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            views.setOnClickPendingIntent(R.id.widget_root, pi);
            mgr.updateAppWidget(id, views);
        }
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        super.onReceive(c, intent);
        if (intent != null && "org.taptomuse.WIDGET_CALL".equals(intent.getAction())) {
            CallLauncher.startCall(c, "widget");
        }
    }
}

