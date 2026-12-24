package com.perfillibre;

import android.app.Application;
import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.service.notification.StatusBarNotification;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/** SystemUI: notificaciones y mosaico "Apps de trabajo". */
final class SystemUiHooks {
    private static final Set<Object> FILTERS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<Object> TILES = Collections.newSetFromMap(new WeakHashMap<>());
    private static Context app;

    private SystemUiHooks() {}

    static void init(ClassLoader cl) {
        Hook.safe("contexto", () -> XposedHelpers.findAndHookMethod(Instrumentation.class,
                "callApplicationOnCreate", Application.class, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (app != null) return;
                        app = (Context) param.args[0];
                        Hook.safe("estado", () -> Flag.watch(app, SystemUiHooks::refresh));
                    }
                }));

        Hook.safe("notificaciones", () -> XposedBridge.hookAllMethods(
                XposedHelpers.findClass("com.android.systemui.statusbar.notification.collection."
                        + "coordinator.HideNotifsForOtherUsersCoordinator$1", cl),
                "shouldFilterOut", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        FILTERS.add(param.thisObject);
                        StatusBarNotification sbn = (StatusBarNotification)
                                XposedHelpers.callMethod(param.args[0], "getSbn");
                        if (Flag.hides(sbn.getUser().hashCode())) param.setResult(true);
                    }
                }));

        Hook.safe("perfil apagado", () -> XposedHelpers.findAndHookMethod(
                "com.android.systemui.statusbar.phone.ManagedProfileControllerImpl", cl,
                "isWorkModeEnabled", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (Flag.hidden()) param.setResult(false);
                    }
                }));

        Hook.safe("mosaico", () -> {
            Class<?> tile = XposedHelpers.findClass("com.android.systemui.qs.tiles.WorkModeTile", cl);
            XposedBridge.hookAllConstructors(tile, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    TILES.add(param.thisObject);
                }
            });
            XposedBridge.hookAllMethods(tile, "handleClick", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!Flag.hidden() || app == null) return;
                    Hook.safe("desbloqueo", () -> {
                        app.sendBroadcast(new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS));
                        app.startActivity(new Intent()
                                .setComponent(new ComponentName("com.perfillibre",
                                        "com.perfillibre.UnlockActivity"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    });
                    param.setResult(null);
                }
            });
        });
    }

    private static void refresh() {
        for (Object filter : FILTERS.toArray()) {
            Hook.safe("refrescar avisos", () -> XposedHelpers.callMethod(filter, "invalidateList", "PerfilLibre"));
        }
        for (Object tile : TILES.toArray()) {
            Hook.safe("refrescar mosaico", () -> XposedHelpers.callMethod(tile, "refreshState"));
        }
    }
}
