package com.perfillibre;

import android.app.Application;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.UserHandle;
import android.view.View;
import android.view.ViewGroup;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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
    private static final Set<View> FOLDERS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<View> CONTAINERS = Collections.newSetFromMap(new WeakHashMap<>());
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
                        Hook.safe("cargar iconos", () -> IconHooks.start(context));
                    }
                }));

        IconHooks.init(cl);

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

        // Escritorio, dock y carpetas abiertas: no se pinta el hueco (icono o widget)
        Hook.safe("escritorio", () -> {
            Class<?> container = XposedHelpers.findClass("com.android.launcher3.ShortcutAndWidgetContainer", cl);
            XposedBridge.hookAllMethods(ViewGroup.class, "drawChild", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!container.isInstance(param.thisObject)) return;
                    CONTAINERS.add((View) param.thisObject);
                    if (isHidden(((View) param.args[1]).getTag())) param.setResult(false);
                }
            });
        });

        Hook.safe("widgets", () -> {
            Class<?> widget = XposedHelpers.findClass("com.android.launcher3.widget.LauncherAppWidgetHostView", cl);
            XposedBridge.hookAllMethods(ViewGroup.class, "dispatchTouchEvent", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (widget.isInstance(param.thisObject) && isHidden(((View) param.thisObject).getTag())) {
                        param.setResult(false);
                    }
                }
            });
        });

        // Miniaturas de las carpetas cerradas
        Hook.safe("carpetas", () -> XposedBridge.hookAllMethods(
                XposedHelpers.findClass("com.android.launcher3.folder.FolderIcon", cl),
                "getPreviewItemsOnPage", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        FOLDERS.add((View) param.thisObject);
                        List<?> items = (List<?>) param.getResult();
                        if (!Flag.hidden() || items == null) return;
                        List<Object> kept = new ArrayList<>();
                        for (Object item : items) {
                            if (!isHidden(item)) kept.add(item);
                        }
                        param.setResult(kept);
                    }
                }));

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
            if (user instanceof UserHandle && Flag.hides(user.hashCode())) return true;
            return Flag.hides(insularTarget(itemInfo));
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Los accesos directos que crea Insular pertenecen al perfil personal; el perfil
     * de destino va en el id ("launch:paquete@10") o en la dirección ("app://10@paquete").
     * Devuelve 0 si no es uno de ellos.
     */
    private static int insularTarget(Object itemInfo) {
        Object value = XposedHelpers.callMethod(itemInfo, "getIntent");
        if (!(value instanceof Intent)) return 0;
        Intent intent = (Intent) value;
        String id = intent.getStringExtra("shortcut_id");
        String owner = intent.getPackage();
        if (id != null && owner != null && owner.startsWith("com.oasisfeng.") && id.startsWith("launch:")) {
            int at = id.lastIndexOf('@');
            return at < 0 ? 0 : number(id.substring(at + 1));
        }
        String action = intent.getAction();
        Uri data = intent.getData();
        if (action != null && action.startsWith("com.oasisfeng.island.action.") && data != null) {
            return number(data.getUserInfo());
        }
        return 0;
    }

    private static int number(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return 0;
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
        for (View folder : FOLDERS.toArray(new View[0])) {
            Hook.safe("refrescar carpeta", () -> XposedHelpers.callMethod(folder, "updatePreviewItems", false));
            folder.invalidate();
        }
        for (View container : CONTAINERS.toArray(new View[0])) container.invalidate();
        for (Object recents : RECENTS.toArray()) {
            Hook.safe("refrescar recientes", () -> XposedHelpers.callMethod(recents, "onRecentTasksChanged"));
        }
    }
}
