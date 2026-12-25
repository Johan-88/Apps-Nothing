package com.perfillibre;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Path;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/** Nombres e iconos propios. La clave es "paquete/actividad|usuario". */
final class Overrides {
    private static final int SIZE = 192;
    /** Parte que ocupa el dibujo, igual de grande que los demás iconos. */
    private static final float CONTENT = 0.92f;

    private Overrides() {}

    private static SharedPreferences names(Context context) {
        return context.getSharedPreferences("nombres", Context.MODE_PRIVATE);
    }

    private static File dir(Context context) {
        File dir = new File(context.getFilesDir(), "iconos");
        dir.mkdirs();
        return dir;
    }

    static String label(Context context, String key) {
        return names(context).getString(key, null);
    }

    static void setLabel(Context context, String key, String label) {
        if (label == null) names(context).edit().remove(key).apply();
        else names(context).edit().putString(key, label).apply();
    }

    static File icon(Context context, String key) {
        return new File(dir(context), key.replace('/', '#'));
    }

    static void reset(Context context, String key) {
        setLabel(context, key, null);
        icon(context, key).delete();
    }

    static Set<String> keys(Context context) {
        Set<String> keys = new HashSet<>(names(context).getAll().keySet());
        String[] files = dir(context).list();
        if (files != null) {
            for (String file : files) keys.add(file.replace('#', '/'));
        }
        return keys;
    }

    /** Guarda el icono. Las fotos de la galería se recortan con la forma de los iconos del sistema. */
    static void saveIcon(Context context, String key, Drawable drawable, boolean photo) throws IOException {
        Bitmap bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        int size = Math.round(SIZE * CONTENT);
        canvas.translate((SIZE - size) / 2f, (SIZE - size) / 2f);
        int width = drawable.getIntrinsicWidth();
        int height = drawable.getIntrinsicHeight();
        if (photo && width > 0 && height > 0) {
            AdaptiveIconDrawable shape = new AdaptiveIconDrawable(new ColorDrawable(Color.BLACK), null);
            shape.setBounds(0, 0, size, size);
            Path mask = new Path(shape.getIconMask());
            canvas.clipPath(mask);
            // Recorte centrado, sin deformar
            float scale = Math.max((float) size / width, (float) size / height);
            Matrix matrix = new Matrix();
            matrix.setScale(scale, scale);
            matrix.postTranslate((size - width * scale) / 2f, (size - height * scale) / 2f);
            canvas.concat(matrix);
            drawable.setBounds(0, 0, width, height);
        } else {
            drawable.setBounds(0, 0, size, size);
        }
        drawable.draw(canvas);
        try (FileOutputStream out = new FileOutputStream(icon(context, key))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }
}
