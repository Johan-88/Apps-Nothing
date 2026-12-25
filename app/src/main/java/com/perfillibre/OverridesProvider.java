package com.perfillibre;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/** Entrega los nombres e iconos propios al launcher, y a nadie más. */
public class OverridesProvider extends ContentProvider {
    static final Uri URI = Uri.parse("content://com.perfillibre.iconos");

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        if (!"com.nothing.launcher".equals(getCallingPackage())) return null;
        Context context = getContext();
        MatrixCursor cursor = new MatrixCursor(new String[] {"key", "label", "icon"});
        for (String key : Overrides.keys(context)) {
            byte[] icon = null;
            File file = Overrides.icon(context, key);
            if (file.exists()) {
                try {
                    icon = Files.readAllBytes(file.toPath());
                } catch (IOException ignored) {
                    // Sin icono: se queda el original
                }
            }
            cursor.addRow(new Object[] {key, Overrides.label(context, key), icon});
        }
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] args) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] args) {
        return 0;
    }
}
