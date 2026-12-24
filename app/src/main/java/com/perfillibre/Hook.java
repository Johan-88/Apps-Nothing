package com.perfillibre;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;

public class Hook implements IXposedHookLoadPackage {
    @Override
    public void handleLoadPackage(LoadPackageParam lpparam) {
        switch (lpparam.packageName) {
            case "android":
                SystemHooks.init(lpparam.classLoader);
                break;
            case "com.android.systemui":
                SystemUiHooks.init(lpparam.classLoader);
                break;
            case "com.nothing.launcher":
                LauncherHooks.init(lpparam.classLoader);
                break;
            default:
                break;
        }
    }

    /** Cada enganche va aislado: si uno falla, el resto sigue y el móvil arranca. */
    static void safe(String name, Runnable hook) {
        try {
            hook.run();
        } catch (Throwable t) {
            XposedBridge.log("PerfilLibre [" + name + "]: " + t);
        }
    }
}
