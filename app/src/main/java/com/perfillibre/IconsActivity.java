package com.perfillibre;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.graphics.ImageDecoder;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.UserHandle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Cambiar nombre e icono de las apps de cada perfil. */
public class IconsActivity extends Activity {
    private static final int PICK_IMAGE = 1;

    private final List<LauncherActivityInfo> apps = new ArrayList<>();
    private final List<LauncherActivityInfo> shown = new ArrayList<>();
    private Adapter adapter;
    private LinearLayout tabs;
    private EditText search;
    private UserHandle profile;
    private String pendingKey;
    private boolean changed;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) pendingKey = state.getString("key");
        profile = android.os.Process.myUserHandle();

        LinearLayout root = column();
        root.setFitsSystemWindows(true);
        tabs = new LinearLayout(this);
        root.addView(tabs);
        search = new EditText(this);
        search.setHint("Buscar app");
        search.setSingleLine(true);
        search.addTextChangedListener(onText(this::filter));
        root.addView(search);
        ListView list = new ListView(this);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> edit(shown.get(position)));
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    @Override
    protected void onStart() {
        super.onStart();
        // Con el perfil oculto no se enseña nada de él
        boolean hidden = Flag.read(this);
        if (hidden) profile = android.os.Process.myUserHandle();
        tabs.removeAllViews();
        for (UserHandle user : getSystemService(LauncherApps.class).getProfiles()) {
            boolean personal = user.equals(android.os.Process.myUserHandle());
            if (hidden && !personal) continue;
            Button button = new Button(this);
            button.setText(personal ? "Personal" : "Trabajo");
            button.setOnClickListener(view -> {
                profile = user;
                load();
            });
            tabs.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        }
        load();
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Avisa al launcher para que se reinicie con los cambios
        if (changed) {
            changed = false;
            // Aquí no se puede usar Hook: la API de Xposed no existe en la propia app
            getContentResolver().notifyChange(OverridesProvider.URI, null);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("key", pendingKey);
    }

    private void load() {
        for (int i = 0; i < tabs.getChildCount(); i++) {
            Button button = (Button) tabs.getChildAt(i);
            boolean personal = profile.equals(android.os.Process.myUserHandle());
            button.setAlpha("Personal".contentEquals(button.getText()) == personal ? 1f : 0.5f);
        }
        apps.clear();
        apps.addAll(getSystemService(LauncherApps.class).getActivityList(null, profile));
        apps.sort((a, b) -> a.getLabel().toString().compareToIgnoreCase(b.getLabel().toString()));
        filter();
    }

    private void filter() {
        String text = search.getText().toString().toLowerCase();
        shown.clear();
        for (LauncherActivityInfo app : apps) {
            String own = Overrides.label(this, key(app));
            if (app.getLabel().toString().toLowerCase().contains(text)
                    || own != null && own.toLowerCase().contains(text)) shown.add(app);
        }
        adapter.notifyDataSetChanged();
    }

    private static String key(LauncherActivityInfo app) {
        return app.getComponentName().flattenToString() + "|" + app.getUser().hashCode();
    }

    private void edit(LauncherActivityInfo app) {
        String key = key(app);
        String own = Overrides.label(this, key);
        String[] options = {"Cambiar nombre", "Icono de un pack", "Icono de la galería", "Restaurar original"};
        new AlertDialog.Builder(this)
                .setTitle(own != null ? own : app.getLabel())
                .setItems(options, (dialog, which) -> {
                    if (which == 0) rename(app);
                    else if (which == 1) choosePack(app);
                    else if (which == 2) {
                        pendingKey = key;
                        startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT)
                                .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), PICK_IMAGE);
                    } else {
                        Overrides.reset(this, key);
                        done();
                    }
                })
                .show();
    }

    private void rename(LauncherActivityInfo app) {
        String key = key(app);
        String own = Overrides.label(this, key);
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(own != null ? own : app.getLabel());
        new AlertDialog.Builder(this)
                .setTitle("Nombre")
                .setView(input)
                .setPositiveButton("Guardar", (dialog, which) -> {
                    String name = input.getText().toString().trim();
                    boolean original = name.isEmpty() || name.contentEquals(app.getLabel());
                    Overrides.setLabel(this, key, original ? null : name);
                    done();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void choosePack(LauncherActivityInfo app) {
        Map<String, String> packs = IconPack.installed(this);
        if (packs.isEmpty()) {
            Toast.makeText(this, "No hay packs de iconos instalados", Toast.LENGTH_SHORT).show();
            return;
        }
        List<String> ids = new ArrayList<>(packs.keySet());
        new AlertDialog.Builder(this)
                .setTitle("Pack")
                .setItems(packs.values().toArray(new String[0]),
                        (dialog, which) -> chooseIcon(app, ids.get(which)))
                .show();
    }

    private void chooseIcon(LauncherActivityInfo app, String packageName) {
        IconPack pack;
        try {
            pack = new IconPack(this, packageName);
        } catch (Exception e) {
            return;
        }
        ComponentName component = app.getComponentName();
        List<String> all = pack.names(component);
        List<String> names = new ArrayList<>(all);

        LinearLayout content = column();
        EditText filter = new EditText(this);
        filter.setHint("Buscar icono");
        filter.setSingleLine(true);
        content.addView(filter);
        GridView grid = new GridView(this);
        grid.setNumColumns(4);
        BaseAdapter icons = new BaseAdapter() {
            @Override
            public int getCount() {
                return names.size();
            }

            @Override
            public Object getItem(int position) {
                return names.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View view, ViewGroup parent) {
                ImageView image = view != null ? (ImageView) view : new ImageView(IconsActivity.this);
                image.setLayoutParams(new AbsListView.LayoutParams(-1, dp(64)));
                image.setPadding(dp(8), dp(8), dp(8), dp(8));
                image.setImageDrawable(pack.drawable(names.get(position)));
                return image;
            }
        };
        grid.setAdapter(icons);
        content.addView(grid, new LinearLayout.LayoutParams(-1, dp(360)));
        filter.addTextChangedListener(onText(() -> {
            String text = filter.getText().toString().toLowerCase().replace(' ', '_');
            names.clear();
            for (String name : all) {
                if (name.toLowerCase().contains(text)) names.add(name);
            }
            icons.notifyDataSetChanged();
        }));

        AlertDialog dialog = new AlertDialog.Builder(this).setView(content).show();
        grid.setOnItemClickListener((parent, view, position, id) -> {
            Drawable drawable = pack.drawable(names.get(position));
            if (drawable == null) return;
            save(key(app), drawable, false);
            dialog.dismiss();
        });
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_IMAGE || result != RESULT_OK || data == null
                || data.getData() == null || pendingKey == null) return;
        try {
            Drawable drawable = ImageDecoder.decodeDrawable(
                    ImageDecoder.createSource(getContentResolver(), data.getData()),
                    (decoder, info, source) -> {
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        int side = Math.min(info.getSize().getWidth(), info.getSize().getHeight());
                        if (side > 512) decoder.setTargetSampleSize(side / 512);
                    });
            save(pendingKey, drawable, true);
        } catch (Exception e) {
            Toast.makeText(this, "No se pudo abrir la imagen", Toast.LENGTH_SHORT).show();
        }
    }

    private void save(String key, Drawable drawable, boolean photo) {
        try {
            Overrides.saveIcon(this, key, drawable, photo);
            done();
        } catch (Exception e) {
            Toast.makeText(this, "No se pudo guardar el icono", Toast.LENGTH_SHORT).show();
        }
    }

    private void done() {
        changed = true;
        adapter.notifyDataSetChanged();
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static TextWatcher onText(Runnable action) {
        return new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                action.run();
            }
        };
    }

    private final class Adapter extends BaseAdapter {
        @Override
        public int getCount() {
            return shown.size();
        }

        @Override
        public Object getItem(int position) {
            return shown.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View view, ViewGroup parent) {
            LinearLayout row = (LinearLayout) view;
            if (row == null) {
                row = new LinearLayout(IconsActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(16), dp(8), dp(16), dp(8));
                row.addView(new ImageView(IconsActivity.this), new LinearLayout.LayoutParams(dp(44), dp(44)));
                TextView text = new TextView(IconsActivity.this);
                text.setTextSize(16);
                text.setPadding(dp(16), 0, 0, 0);
                row.addView(text);
            }
            LauncherActivityInfo app = shown.get(position);
            String key = key(app);
            ImageView image = (ImageView) row.getChildAt(0);
            File own = Overrides.icon(IconsActivity.this, key);
            if (own.exists()) {
                image.setImageDrawable(Drawable.createFromPath(own.getPath()));
            } else {
                image.setImageDrawable(app.getIcon(0));
            }
            String label = Overrides.label(IconsActivity.this, key);
            ((TextView) row.getChildAt(1)).setText(label != null ? label : app.getLabel());
            return row;
        }
    }
}
