package com.perfillibre;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/** system_server: órdenes de ocultar/mostrar, silencio y recientes. */
final class SystemHooks {
    private static boolean registered;

    private SystemHooks() {}

    static void init(ClassLoader cl) {
        Hook.safe("arranque", () -> XposedHelpers.findAndHookMethod(
                "com.android.server.notification.NotificationManagerService", cl,
                "onBootPhase", int.class, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        // 1000 = PHASE_BOOT_COMPLETED
                        if ((int) param.args[0] != 1000 || registered) return;
                        registered = true;
                        Context context = (Context) XposedHelpers.callMethod(param.thisObject, "getContext");
                        Hook.safe("receptores", () -> register(context));
                    }
                }));

        Hook.safe("sonido", () -> XposedBridge.hookAllMethods(
                XposedHelpers.findClass("com.android.server.notification.NotificationAttentionHelper", cl),
                "buzzBeepBlinkLocked", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        StatusBarNotification sbn = (StatusBarNotification)
                                XposedHelpers.callMethod(param.args[0], "getSbn");
                        // UserHandle.hashCode() es el id de usuario
                        if (Flag.hides(sbn.getUser().hashCode())) param.setResult(0);
                    }
                }));

        Hook.safe("recientes", () -> XposedBridge.hookAllMethods(
                XposedHelpers.findClass("com.android.server.wm.RecentTasks", cl),
                "getRecentTasksImpl", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!Flag.hidden() || !(param.getResult() instanceof ArrayList)) return;
                        ArrayList<?> tasks = (ArrayList<?>) param.getResult();
                        tasks.removeIf(task -> Flag.hides(XposedHelpers.getIntField(task, "userId")));
                    }
                }));
    }

    private static void register(Context context) {
        Flag.watch(context, null);
        Handler handler = new Handler(Looper.getMainLooper());

        context.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                set(context, Flag.ACTION_HIDE.equals(intent.getAction()));
            }
        }, filter(Flag.ACTION_HIDE, Flag.ACTION_SHOW), Flag.PERMISSION, handler, Context.RECEIVER_EXPORTED);

        context.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                set(context, true);
            }
        }, new IntentFilter(Intent.ACTION_SCREEN_OFF), null, handler, Context.RECEIVER_NOT_EXPORTED);
    }

    private static IntentFilter filter(String... actions) {
        IntentFilter filter = new IntentFilter();
        for (String action : actions) filter.addAction(action);
        return filter;
    }

    private static void set(Context context, boolean hidden) {
        Settings.Global.putInt(context.getContentResolver(), Flag.KEY, hidden ? 1 : 0);
    }
}
