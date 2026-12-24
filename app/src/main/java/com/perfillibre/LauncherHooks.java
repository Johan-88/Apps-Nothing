package com.perfillibre;

import android.app.Application;
import android.app.Instrumentation;
import android.content.Context;
import android.os.UserHandle;
import android.view.View;

import java.lang.reflect.Array;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * Nothing Launcher: solo cambia lo que se pinta. No toca la base de datos del
 * escritorio, así que los accesos directos no se pierden.
 */
final class LauncherHooks {
    /** Último contenido completo de cada cajón de apps. */
    private static final Map<Object, Object[]> STORES = new WeakHashMap<>();
    private static final Set<View> ICONS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<Object> RECENTS = Collections.newSetFromMap(new WeakHashMap<>());
    private static boolean watching;

    private LauncherHooks() {}

    static void init(ClassLoader cl) {
        Hook.safe("contexto", () -> XposedHelpers.findAndHookMethod(Instrumentation.class,
                "callApplicationOnCreate", Application.class, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (watching) return;
                        watching = true;
                        Context context = (Context) param.args[0];
                        Hook.safe("estado", () -> Flag.watch(context, LauncherHooks::refresh));
                    }
                }));

        Hook.safe("cajón", () -> XposedBridge.hookAllMethods(
                XposedHelpers.findClass("com.android.launcher3.allapps.AllAppsStore", cl),
                "setApps", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        // Solo la versión completa (4 parámetros); la corta acaba llamándola
                        if (param.args.length != 4 || param.args[0] == null) return;
                        STORES.put(param.thisObject, param.args.clone());
                        if (Flag.hidden()) param.args[0] = visibleOnly(param.args[0]);
                    }
                }));

        Hook.safe("iconos", () -> {
            Class<?> icon = XposedHelpers.findClass("com.android.launcher3.BubbleTextView", cl);
            XposedBridge.hookAllMethods(icon, "onDraw", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    View view = (View) param.thisObject;
                    ICONS.add(view);
                    if (isHidden(view.getTag())) param.setResult(null);
                }
            });
            XC_MethodHook block = new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    View view = (View) param.thisObject;
                    if (icon.isInstance(view) && isHidden(view.getTag())) param.setResult(true);
                }
            };
            XposedBridge.hookAllMethods(View.class, "performClick", block);
            XposedBridge.hookAllMethods(View.class, "performLongClick", block);
        });

        Hook.safe("recientes", () -> XposedBridge.hookAllConstructors(
                XposedHelpers.findClass("com.android.quickstep.RecentTasksList", cl), new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        RECENTS.add(param.thisObject);
                    }
                }));
    }

    private static boolean isHidden(Object itemInfo) {
        if (itemInfo == null || !Flag.hidden()) return false;
        try {
            Object user = XposedHelpers.getObjectField(itemInfo, "user");
            return user instanceof UserHandle && Flag.hides(user.hashCode());
        } catch (Throwable t) {
            return false;
        }
    }

    /** Copia del array de apps sin las del perfil oculto, en el mismo orden. */
    private static Object visibleOnly(Object apps) {
        int length = Array.getLength(apps);
        Object[] kept = new Object[length];
        int count = 0;
        for (int i = 0; i < length; i++) {
            Object app = Array.get(apps, i);
            if (!isHidden(app)) kept[count++] = app;
        }
        Object result = Array.newInstance(apps.getClass().getComponentType(), count);
        for (int i = 0; i < count; i++) Array.set(result, i, kept[i]);
        return result;
    }

    private static void refresh() {
        // Copia previa: setApps vuelve a escribir en STORES
        Map<Object, Object[]> stores = new java.util.HashMap<>(STORES);
        for (Map.Entry<Object, Object[]> entry : stores.entrySet()) {
            Hook.safe("refrescar cajón", () -> XposedHelpers.callMethod(
                    entry.getKey(), "setApps", entry.getValue().clone()));
        }
        for (View icon : ICONS.toArray(new View[0])) icon.invalidate();
        for (Object recents : RECENTS.toArray()) {
            Hook.safe("refrescar recientes", () -> XposedHelpers.callMethod(recents, "onRecentTasksChanged"));
        }
    }
}
