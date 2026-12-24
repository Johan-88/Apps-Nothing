package com.perfillibre;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

/** Estado "oculto", compartido entre procesos mediante Settings.Global. */
final class Flag {
    static final String KEY = "perfillibre_oculto";
    static final String ACTION_HIDE = "com.perfillibre.HIDE";
    static final String ACTION_SHOW = "com.perfillibre.SHOW";
    static final String PERMISSION = "com.perfillibre.CONTROL";

    private static volatile boolean hidden;

    private Flag() {}

    static boolean hidden() {
        return hidden;
    }

    static boolean read(Context context) {
        return Settings.Global.getInt(context.getContentResolver(), KEY, 0) == 1;
    }

    static void watch(Context context, Runnable onChange) {
        ContentResolver resolver = context.getContentResolver();
        hidden = read(context);
        resolver.registerContentObserver(Settings.Global.getUriFor(KEY), false,
                new ContentObserver(new Handler(Looper.getMainLooper())) {
                    @Override
                    public void onChange(boolean selfChange) {
                        hidden = read(context);
                        if (onChange != null) onChange.run();
                    }
                });
    }

    /** true si ese usuario es un perfil secundario y ahora está oculto. */
    static boolean hides(int userId) {
        return hidden && userId >= 10;
    }
}
