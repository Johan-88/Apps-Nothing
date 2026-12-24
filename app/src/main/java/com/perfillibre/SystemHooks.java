package com.perfillibre;

import android.app.Notification;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.UserHandle;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/** system_server: órdenes de ocultar/mostrar, silencio y recientes. */
final class SystemHooks {
    private static boolean registered;
    private static Context system;
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());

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
                        int user = sbn.getUser().hashCode();
                        if (user < 10) return;
                        // Se lee el estado en el momento, no la copia en memoria
                        boolean hidden = system != null ? Flag.read(system) : Flag.hidden();
                        XposedBridge.log("PerfilLibre aviso: " + sbn.getPackageName()
                                + " usuario=" + user + " oculto=" + hidden
                                + " copia=" + Flag.hidden()
                                + " categoria=" + sbn.getNotification().category
                                + " flags=" + sbn.getNotification().flags
                                + " importancia="
                                + XposedHelpers.callMethod(param.args[0], "getImportance"));
                        if (!hidden) return;
                        param.setResult(0);
                        int skip = Notification.FLAG_ONGOING_EVENT
                                | Notification.FLAG_FOREGROUND_SERVICE
                                | Notification.FLAG_GROUP_SUMMARY;
                        String category = sbn.getNotification().category;
                        // Mensajes y llamadas aunque sean silenciosos; el resto, importancia 3 o más
                        boolean talk = Notification.CATEGORY_MESSAGE.equals(category)
                                || Notification.CATEGORY_CALL.equals(category)
                                || Notification.CATEGORY_MISSED_CALL.equals(category);
                        if (Notification.CATEGORY_CALL.equals(category)) {
                            skip = Notification.FLAG_GROUP_SUMMARY;
                        }
                        if ((sbn.getNotification().flags & skip) == 0 && (talk || (int)
                                XposedHelpers.callMethod(param.args[0], "getImportance") >= 3)) {
                            XposedBridge.log("PerfilLibre aviso: llamando a Modo Verde");
                            HANDLER.post(() -> Hook.safe("aviso",
                                    () -> tellApp(new Intent(StateReceiver.ACTION_ALERT))));
                        }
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
        system = context;
        XposedBridge.log("PerfilLibre 0.4 cargado en el sistema");
        Flag.watch(context, null);

        context.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                set(context, Flag.ACTION_HIDE.equals(intent.getAction()));
            }
        }, filter(Flag.ACTION_HIDE, Flag.ACTION_SHOW), Flag.PERMISSION, HANDLER, Context.RECEIVER_EXPORTED);

        context.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                set(context, true);
            }
        }, new IntentFilter(Intent.ACTION_SCREEN_OFF), null, HANDLER, Context.RECEIVER_NOT_EXPORTED);
    }

    private static IntentFilter filter(String... actions) {
        IntentFilter filter = new IntentFilter();
        for (String action : actions) filter.addAction(action);
        return filter;
    }

    private static void set(Context context, boolean hidden) {
        Settings.Global.putInt(context.getContentResolver(), Flag.KEY, hidden ? 1 : 0);
        Hook.safe("estado app", () -> tellApp(new Intent(StateReceiver.ACTION_STATE)
                .putExtra(StateReceiver.EXTRA_HIDDEN, hidden)));
    }

    /** Envía una orden a la app, en el usuario principal. */
    private static void tellApp(Intent intent) {
        if (system == null) return;
        intent.setComponent(new ComponentName("com.perfillibre", "com.perfillibre.StateReceiver"))
                .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES | Intent.FLAG_RECEIVER_FOREGROUND);
        system.sendBroadcastAsUser(intent, UserHandle.getUserHandleForUid(Process.myUid()));
    }
}
