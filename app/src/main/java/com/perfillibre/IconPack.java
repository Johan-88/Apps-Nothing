package com.perfillibre;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.util.DisplayMetrics;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Packs de iconos (formato appfilter.xml).
 * Enfoque tomado de Murine Launcher (Apache 2.0, © 2026 Alex Sim).
 */
final class IconPack {
    private static final String[] ACTIONS = {
            "org.adw.launcher.THEMES",
            "com.gau.go.launcherex.theme",
            "com.novalauncher.THEME",
            "com.dlto.atom.launcher.THEME",
            "com.fede.launcher.THEME_ICONPACK",
            "com.anddoes.launcher.THEME",
            "com.teslacoilsw.launcher.THEME",
            "ch.deletescape.lawnchair.ICONPACK"
    };

    private final String packageName;
    private final Resources resources;

    IconPack(Context context, String packageName) throws PackageManager.NameNotFoundException {
        this.packageName = packageName;
        this.resources = context.getPackageManager().getResourcesForApplication(packageName);
    }

    /** Packs instalados: paquete y nombre. */
    static Map<String, String> installed(Context context) {
        PackageManager manager = context.getPackageManager();
        Map<String, String> packs = new LinkedHashMap<>();
        for (String action : ACTIONS) {
            for (ResolveInfo info : manager.queryIntentActivities(new Intent(action), 0)) {
                packs.put(info.activityInfo.packageName, info.loadLabel(manager).toString());
            }
        }
        return packs;
    }

    Drawable drawable(String name) {
        int id = resources.getIdentifier(name, "drawable", packageName);
        if (id == 0) return null;
        try {
            return resources.getDrawableForDensity(id, DisplayMetrics.DENSITY_XXXHIGH, null);
        } catch (Resources.NotFoundException e) {
            return null;
        }
    }

    /** Todos los iconos del pack; primero los que propone para esa app. */
    List<String> names(ComponentName app) {
        Set<String> suggested = new LinkedHashSet<>();
        Set<String> all = new LinkedHashSet<>();
        parse("appfilter", app.getPackageName(), suggested, all);
        parse("drawable", app.getPackageName(), suggested, all);
        List<String> names = new ArrayList<>(suggested);
        for (String name : all) {
            if (!suggested.contains(name)) names.add(name);
        }
        return names;
    }

    private void parse(String file, String app, Set<String> suggested, Set<String> all) {
        try {
            int id = resources.getIdentifier(file, "xml", packageName);
            if (id != 0) {
                read(resources.getXml(id), app, suggested, all);
                return;
            }
            try (InputStream stream = resources.getAssets().open(file + ".xml")) {
                XmlPullParser parser = Xml.newPullParser();
                parser.setInput(stream, "UTF-8");
                read(parser, app, suggested, all);
            }
        } catch (Exception ignored) {
            // El pack no trae ese archivo o está mal formado
        }
    }

    private void read(XmlPullParser parser, String app, Set<String> suggested, Set<String> all)
            throws Exception {
        for (int event = parser.getEventType(); event != XmlPullParser.END_DOCUMENT; event = parser.next()) {
            if (event != XmlPullParser.START_TAG || !"item".equals(parser.getName())) continue;
            String name = parser.getAttributeValue(null, "drawable");
            if (name == null) continue;
            all.add(name);
            String component = parser.getAttributeValue(null, "component");
            if (component != null && component.contains("{" + app + "/")) suggested.add(name);
        }
    }
}
