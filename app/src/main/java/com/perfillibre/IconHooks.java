package com.perfillibre;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.UserHandle;
import android.view.View;
import android.widget.TextView;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;

/** Pinta en el launcher de Nothing los nombres e iconos propios. No toca su base de datos. */
final class IconHooks {
    private static final class Custom {
        String label;
        Bitmap icon;
    }

    private static final Map<String, Custom> BY_COMPONENT = new HashMap<>();
    /** "paquete|usuario", para los accesos directos de Insular. */
    private static final Map<String, Custom> BY_PACKAGE = new HashMap<>();
    private static final Set<View> VIEWS = Collections.newSetFromMap(new WeakHashMap<>());
    private static Class<?> drawableClass;

    private IconHooks() {}

    static void init(ClassLoader cl) {
        Hook.safe("iconos propios", () -> {
            drawableClass = XposedHelpers.findClass("com.android.launcher3.icons.FastBitmapDrawable", cl);
            Class<?> view = XposedHelpers.findClass("com.android.launcher3.BubbleTextView", cl);
            Class<?> info = XposedHelpers.findClass("com.android.launcher3.model.data.ItemInfo", cl);
            Class<?> withIcon = XposedHelpers.findClass("com.android.launcher3.model.data.ItemInfoWithIcon", cl);

            XposedHelpers.findAndHookMethod(view, "applyIconAndLabel", withIcon, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    VIEWS.add((View) param.thisObject);
                    Custom custom = find(param.args[0]);
                    if (custom != null && custom.icon != null) {
                        XposedHelpers.callMethod(param.thisObject, "setIcon", drawable(custom.icon));
                    }
                }
            });
            XposedHelpers.findAndHookMethod(view, "applyLabel", info, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Custom custom = find(param.args[0]);
                    if (custom != null && custom.label != null) {
                        TextView text = (TextView) param.thisObject;
                        text.setText(custom.label);
                        text.setContentDescription(custom.label);
                    }
                }
            });
        });

        // Miniaturas de las carpetas cerradas
        Hook.safe("iconos propios en carpetas", () -> XposedHelpers.findAndHookMethod(
                "com.android.launcher3.folder.PreviewItemManager", cl, "setDrawable",
                "com.android.launcher3.folder.PreviewItemDrawingParams",
                "com.android.launcher3.model.data.ItemInfo", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        Custom custom = find(param.args[1]);
                        if (custom == null || custom.icon == null) return;
                        Drawable old = (Drawable) XposedHelpers.getObjectField(param.args[0], "drawable");
                        if (old == null) return;
                        Drawable own = drawable(custom.icon);
                        own.setBounds(old.getBounds());
                        own.setCallback(old.getCallback());
                        XposedHelpers.setObjectField(param.args[0], "drawable", own);
                    }
                }));
    }

    private static Drawable drawable(Bitmap bitmap) {
        return (Drawable) XposedHelpers.newInstance(drawableClass, bitmap);
    }

    /** Se llama al arrancar el launcher. Antes del primer desbloqueo aún no hay datos: reintenta. */
    static void start(Context context) {
        Handler handler = new Handler(Looper.getMainLooper());
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (load(context)) {
                    Hook.safe("vigilar iconos", () -> watch(context, handler));
                    reapply();
                } else {
                    handler.postDelayed(this, 5000);
                }
            }
        });
    }

    /** Al cambiar algo se reinicia el launcher, así no quedan iconos antiguos en memoria. */
    private static void watch(Context context, Handler handler) {
        context.getContentResolver().registerContentObserver(OverridesProvider.URI, false,
                new ContentObserver(handler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        Process.killProcess(Process.myPid());
                    }
                });
    }

    private static boolean load(Context context) {
        try (Cursor cursor = context.getContentResolver()
                .query(OverridesProvider.URI, null, null, null, null)) {
            if (cursor == null) return false;
            while (cursor.moveToNext()) {
                String key = cursor.getString(0);
                Custom custom = new Custom();
                custom.label = cursor.getString(1);
                byte[] data = cursor.getBlob(2);
                if (data != null) custom.icon = BitmapFactory.decodeByteArray(data, 0, data.length);
                BY_COMPONENT.put(key, custom);
                int slash = key.indexOf('/');
                int bar = key.lastIndexOf('|');
                if (slash > 0 && bar > slash) {
                    BY_PACKAGE.put(key.substring(0, slash) + key.substring(bar), custom);
                }
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void reapply() {
        for (View view : VIEWS.toArray(new View[0])) {
            Object tag = view.getTag();
            if (tag != null && find(tag) != null) {
                Hook.safe("repintar icono", () -> XposedHelpers.callMethod(view, "reapplyItemInfo", tag));
            }
        }
    }

    private static Custom find(Object itemInfo) {
        if (itemInfo == null || BY_COMPONENT.isEmpty()) return null;
        try {
            Object user = XposedHelpers.getObjectField(itemInfo, "user");
            if (!(user instanceof UserHandle)) return null;
            int userId = user.hashCode();
            Object intent = XposedHelpers.callMethod(itemInfo, "getIntent");
            String shortcut = intent instanceof Intent
                    ? ((Intent) intent).getStringExtra("shortcut_id") : null;
            if (shortcut != null) {
                // Solo los de Insular; los demás accesos directos conservan su icono
                String owner = ((Intent) intent).getPackage();
                if (owner == null || !owner.startsWith("com.oasisfeng.")
                        || !shortcut.startsWith("launch:")) return null;
                String target = shortcut.substring("launch:".length());
                if (target.indexOf('@') < 0) target += "@" + userId;
                return BY_PACKAGE.get(target.replace('@', '|'));
            }
            Object component = XposedHelpers.callMethod(itemInfo, "getTargetComponent");
            if (!(component instanceof ComponentName)) return null;
            return BY_COMPONENT.get(((ComponentName) component).flattenToString() + "|" + userId);
        } catch (Throwable t) {
            return null;
        }
    }
}
