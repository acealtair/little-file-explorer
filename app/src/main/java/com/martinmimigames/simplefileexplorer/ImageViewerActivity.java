package com.martinmimigames.simplefileexplorer;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AlphaAnimation;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.martinmimigames.simplefileexplorer.view.IconDrawable;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Image viewer: swipe between the pictures of a folder, pinch to zoom, tap to hide the bar. */
public class ImageViewerActivity extends Activity implements ImageStage.Host {
    private final ArrayList<File> files = new ArrayList<>();
    private final HashMap<Integer, ImageStage.Page> pages = new HashMap<>();
    private final HashSet<Integer> loading = new HashSet<>();
    private final ExecutorService loader = Executors.newFixedThreadPool(2);
    private final ExecutorService detailThread = Executors.newSingleThreadExecutor();
    private ImageStage stage;
    private View bar;
    private TextView counter, nameView;
    private int foreground;
    private boolean complained;
    private File regionFor;
    private android.graphics.BitmapRegionDecoder region;

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    /** what the viewer can show for now (gif and video are left to other apps) */
    static boolean isImage(final File file) {
        final String n = file.getName().toLowerCase(Locale.ROOT);
        if (n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".bmp")) return true;
        return n.endsWith(".webp") && Build.VERSION.SDK_INT >= 14;
    }

    @Override
    protected void onCreate(final Bundle saved) {
        applySavedTheme();
        super.onCreate(saved);
        final Uri uri = getIntent() == null ? null : getIntent().getData();
        if (uri == null) {
            finish();
            return;
        }
        File opened;
        try {
            opened = "file".equals(uri.getScheme()) && uri.getPath() != null
                    ? new File(uri.getPath()) : Utils.copyToCache(this, uri);
        } catch (IOException | RuntimeException e) {
            Toast.makeText(this, "Could not open the image", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        // the other pictures in the same folder (an image from another app is shown alone)
        final File dir = opened.getParentFile();
        if (dir != null && !opened.getPath().startsWith(getCacheDir().getPath())) {
            final File[] list = dir.listFiles();
            if (list != null) {
                Arrays.sort(list, new Comparator<File>() {
                    @Override
                    public int compare(final File a, final File b) {
                        return a.getName().toLowerCase(Locale.ROOT).compareTo(b.getName().toLowerCase(Locale.ROOT));
                    }
                });
                for (File f : list) if (f.isFile() && isImage(f)) files.add(f);
            }
        }
        int start = -1;
        for (int i = 0; i < files.size(); i++) if (files.get(i).getName().equals(opened.getName())) start = i;
        if (start < 0) {
            files.add(opened);
            start = files.size() - 1;
        }
        buildUi();
        stage.setCount(files.size());
        final int first = start;
        stage.post(() -> stage.show(first));
    }

    private void applySavedTheme() {
        final SharedPreferences prefs = getSharedPreferences(getPackageName(), MODE_PRIVATE);
        switch (prefs.getInt(Preferences.THEME_KEY, AppState.Theme.BASIC_DARK)) {
            case AppState.Theme.BASIC_LIGHT: setTheme(R.style.app_theme_light); break;
            case AppState.Theme.AMOLED: setTheme(R.style.app_theme_amoled); break;
            case AppState.Theme.NATIVE: setTheme(R.style.app_theme_system); break;
            default: setTheme(R.style.app_theme_default);
        }
    }

    private int color(final int attr, final int fallback) {
        final TypedValue value = new TypedValue();
        if (getTheme().resolveAttribute(attr, value, true)
                && value.type >= TypedValue.TYPE_FIRST_COLOR_INT && value.type <= TypedValue.TYPE_LAST_COLOR_INT)
            return value.data;
        return fallback;
    }

    private void buildUi() {
        foreground = color(R.attr.foreground, color(android.R.attr.textColorPrimary, 0xFFEEEEEE));
        final int barColor = color(R.attr.topbarbg, color(R.attr.background, 0xFF202020)) | 0xFF000000;
        final FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        stage = new ImageStage(this, this);
        root.addView(stage, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(barColor);
        row.addView(icon(IconDrawable.CLOSE, v -> finish()), new LinearLayout.LayoutParams(dp(52), dp(52)));
        final LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        counter = new TextView(this);
        counter.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        counter.setTextColor((foreground & 0x00FFFFFF) | 0xB0000000);
        nameView = new TextView(this);
        nameView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        nameView.setTextColor(foreground);
        nameView.setSingleLine(true);
        nameView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        titles.addView(counter);
        titles.addView(nameView);
        row.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(icon(IconDrawable.MENU, v -> menu()), new LinearLayout.LayoutParams(dp(52), dp(52)));
        bar = row;
        root.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        setContentView(root);
    }

    private ImageView icon(final int kind, final View.OnClickListener click) {
        final ImageView v = new ImageView(this);
        v.setImageDrawable(new IconDrawable(kind, foreground));
        v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        v.setPadding(dp(14), dp(14), dp(14), dp(14));
        v.setOnClickListener(click);
        return v;
    }

    // ------------------------------------------------------------ host

    @Override
    public ImageStage.Page page(final int index) {
        return pages.get(index);
    }

    @Override
    public void tapped() {
        final boolean show = bar.getVisibility() != View.VISIBLE;
        final AlphaAnimation fade = show ? new AlphaAnimation(0f, 1f) : new AlphaAnimation(1f, 0f);
        fade.setDuration(150);
        bar.startAnimation(fade);
        bar.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    @Override
    public void indexChanged(final int index) {
        for (int i = index - 1; i <= index + 1; i++) ensure(i);
        final HashSet<Integer> drop = new HashSet<>();
        for (Integer key : pages.keySet()) if (Math.abs(key - index) > 1) drop.add(key);
        for (Integer key : drop) pages.remove(key);
        if (index >= 0 && index < files.size()) {
            counter.setText((index + 1) + "/" + files.size());
            nameView.setText(files.get(index).getName());
        }
    }

    private void ensure(final int i) {
        if (i < 0 || i >= files.size() || pages.containsKey(i) || !loading.add(i)) return;
        final File file = files.get(i);
        loader.execute(() -> {
            final ImageStage.Page p = decode(file);
            runOnUiThread(() -> {
                loading.remove(i);
                if (isFinishing() || i >= files.size() || !files.get(i).equals(file)) return;
                if (p == null) {
                    if (i == stage.index() && !complained) {
                        complained = true;
                        Toast.makeText(this, "Cannot show this image", Toast.LENGTH_SHORT).show();
                    }
                    return;
                }
                if (Math.abs(i - stage.index()) <= 1) pages.put(i, p);
                stage.pageLoaded(i);
            });
        });
    }

    /** decodes a copy reduced to what the screen can use; huge pictures are never loaded at full size */
    private ImageStage.Page decode(final File file) {
        try {
            final BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), bounds);
            final int w = bounds.outWidth, h = bounds.outHeight;
            if (w <= 0 || h <= 0) return null;
            final android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            final int screenW = Math.max(dm.widthPixels, dm.heightPixels), screenH = Math.min(dm.widthPixels, dm.heightPixels);
            // the largest reduction that still has full detail when the picture is fitted to the screen
            final float fitted = Math.max(Math.min((float) screenW / w, (float) screenH / h),
                    Math.min((float) screenH / w, (float) screenW / h));
            int sample = 1;
            while (sample * 2 <= 1f / fitted) sample *= 2;
            while ((long) (w / sample) * (h / sample) > 12_000_000L) sample *= 2;
            Bitmap bmp = null;
            for (int tries = 0; tries < 3 && bmp == null; tries++) {
                try {
                    final BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inSampleSize = sample;
                    bmp = BitmapFactory.decodeFile(file.getPath(), o);
                } catch (OutOfMemoryError oom) {
                    sample *= 2;
                }
            }
            if (bmp == null) return null;
            int turn = 0;
            if (Build.VERSION.SDK_INT >= 5 && file.getName().toLowerCase(Locale.ROOT).matches(".*\\.jpe?g")) {
                try {
                    final int o = new android.media.ExifInterface(file.getPath())
                            .getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
                    turn = o == 6 ? 90 : o == 3 ? 180 : o == 8 ? 270 : 0;
                } catch (IOException ignored) {
                }
            }
            final ImageStage.Page page = new ImageStage.Page();
            page.fullW = turn % 180 == 0 ? w : h;
            page.fullH = turn % 180 == 0 ? h : w;
            if (turn != 0) {
                final Matrix m = new Matrix();
                m.postRotate(turn);
                final Bitmap rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
                if (rotated != bmp) bmp.recycle();
                bmp = rotated;
            }
            page.bmp = bmp;
            page.detailOk = turn == 0 && Build.VERSION.SDK_INT >= 10 && sample > 1;
            return page;
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public void wantDetail(final int index, final Rect rect, final int sample) {
        if (index < 0 || index >= files.size()) return;
        final File file = files.get(index);
        detailThread.execute(() -> {
            try {
                if (region == null || !file.equals(regionFor)) {
                    if (region != null) region.recycle();
                    region = android.graphics.BitmapRegionDecoder.newInstance(file.getPath(), false);
                    regionFor = file;
                }
                final BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = Math.max(1, sample);
                final Bitmap sharp = region.decodeRegion(rect, o);
                if (sharp != null) runOnUiThread(() -> stage.setDetail(index, sharp, rect));
            } catch (Throwable ignored) {
            }
        });
    }

    // ------------------------------------------------------------ popups (follow the app theme)

    private int dialogTheme() {
        final int theme = getSharedPreferences(getPackageName(), MODE_PRIVATE)
                .getInt(Preferences.THEME_KEY, AppState.Theme.BASIC_DARK);
        switch (theme) {
            case AppState.Theme.BASIC_LIGHT: return R.style.app_theme_dialog_light;
            case AppState.Theme.AMOLED: return R.style.app_theme_dialog_amoled;
            case AppState.Theme.NATIVE:
                if (Build.VERSION.SDK_INT >= 14) {
                    final boolean night = (getResources().getConfiguration().uiMode
                            & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                            == android.content.res.Configuration.UI_MODE_NIGHT_YES;
                    return (Build.VERSION.SDK_INT < 29 || night)
                            ? android.R.style.Theme_DeviceDefault_Dialog : android.R.style.Theme_DeviceDefault_Light_Dialog;
                }
                return android.R.style.Theme_Dialog;
            default: return R.style.app_theme_dialog;
        }
    }

    private TextView row(final CharSequence text, final Runnable action) {
        final TextView row = new TextView(this);
        row.setText(text);
        row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        row.setGravity(Gravity.CENTER);
        row.setPadding(dp(12), 0, dp(12), 0);
        row.setMinHeight(dp(48));
        if (action != null) {
            row.setClickable(true);
            final android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
            states.addState(new int[]{android.R.attr.state_pressed},
                    new android.graphics.drawable.ColorDrawable((foreground & 0x00FFFFFF) | 0x33000000));
            states.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(0));
            row.setBackgroundDrawable(states);
            row.setOnClickListener(v -> action.run());
        }
        return row;
    }

    private View line() {
        final View line = new View(this);
        line.setBackgroundColor((foreground & 0x00FFFFFF) | 0x22000000);
        line.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        return line;
    }

    private Dialog popup(final String title, final View content) {
        final Dialog dialog = new Dialog(this, dialogTheme());
        dialog.setTitle(title);
        dialog.setContentView(content);
        dialog.show();
        final SharedPreferences prefs = getSharedPreferences(getPackageName(), MODE_PRIVATE);
        if (dialog.getWindow() != null) {
            if (prefs.getInt(Preferences.THEME_KEY, AppState.Theme.BASIC_DARK) != AppState.Theme.NATIVE) {
                final android.graphics.drawable.GradientDrawable back = new android.graphics.drawable.GradientDrawable();
                back.setColor(color(R.attr.background, 0xFF202020) | 0xFF000000);
                back.setCornerRadius(prefs.getBoolean(Preferences.ROUNDED_KEY, true) ? dp(12) : 0);
                dialog.getWindow().setBackgroundDrawable(back);
            }
            final int width = Math.min(dp(340), (int) (getResources().getDisplayMetrics().widthPixels * 0.85f));
            dialog.getWindow().setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        final TextView t = (TextView) dialog.findViewById(android.R.id.title);
        if (t != null) t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        return dialog;
    }

    private void menu() {
        if (files.isEmpty()) return;
        final File file = files.get(stage.index());
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final String[] names = {"Share", "Info", "Set as wallpaper", "Delete"};
        final Runnable[] actions = {() -> share(file), () -> info(file), () -> wallpaper(file), () -> confirmDelete(file)};
        for (int i = 0; i < names.length; i++) {
            if (i > 0) box.addView(line());
            final Runnable action = actions[i];
            box.addView(row(names[i], () -> {
                holder[0].dismiss();
                action.run();
            }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        holder[0] = popup(file.getName(), box);
    }

    private void share(final File file) {
        try {
            final Intent send = new Intent(Intent.ACTION_SEND);
            send.setType(FileProvider.getFileType(file));
            send.putExtra(Intent.EXTRA_STREAM, FileProvider.fileToUri(file));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "Share"));
        } catch (RuntimeException e) {
            Toast.makeText(this, "Cannot share this file", Toast.LENGTH_SHORT).show();
        }
    }

    private void info(final File file) {
        final ImageStage.Page page = pages.get(stage.index());
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final String[][] data = {
                {"Name", file.getName()},
                {"Folder", String.valueOf(file.getParent())},
                {"Size", FileOperation.getReadableMemorySize(file.length())},
                {"Dimensions", page == null ? "?" : page.fullW + " x " + page.fullH},
                {"Modified", java.text.DateFormat.getDateTimeInstance().format(new java.util.Date(file.lastModified()))}};
        for (String[] pair : data) {
            final TextView t = new TextView(this);
            t.setText(pair[0] + ": " + pair[1]);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            t.setPadding(dp(16), dp(6), dp(16), dp(6));
            box.addView(t);
        }
        final Dialog[] holder = new Dialog[1];
        box.addView(line());
        box.addView(row("OK", () -> holder[0].dismiss()));
        holder[0] = popup("Info", box);
    }

    private void wallpaper(final File file) {
        if (Build.VERSION.SDK_INT < 5) {
            Toast.makeText(this, "Not available on this Android version", Toast.LENGTH_SHORT).show();
            return;
        }
        new Thread(() -> {
            boolean ok = true;
            try {
                final FileInputStream in = new FileInputStream(file);
                try {
                    android.app.WallpaperManager.getInstance(this).setStream(in);
                } finally {
                    in.close();
                }
            } catch (IOException | RuntimeException e) {
                ok = false;
            }
            final boolean done = ok;
            runOnUiThread(() -> Toast.makeText(this, done ? "Wallpaper set" : "Could not set wallpaper", Toast.LENGTH_SHORT).show());
        }).start();
    }

    private void confirmDelete(final File file) {
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final TextView name = new TextView(this);
        name.setText(file.getName());
        name.setGravity(Gravity.CENTER);
        name.setPadding(dp(16), dp(10), dp(16), dp(10));
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        box.addView(name);
        box.addView(line());
        final LinearLayout pair = new LinearLayout(this);
        pair.addView(row("Cancel", () -> holder[0].dismiss()), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final View divider = new View(this);
        divider.setBackgroundColor((foreground & 0x00FFFFFF) | 0x22000000);
        pair.addView(divider, new LinearLayout.LayoutParams(1, ViewGroup.LayoutParams.MATCH_PARENT));
        pair.addView(row("Delete", () -> {
            holder[0].dismiss();
            deleteCurrent(file);
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(pair);
        holder[0] = popup("Delete image?", box);
    }

    private void deleteCurrent(final File file) {
        new Thread(() -> {
            final boolean ok = FileOperation.delete(file);
            runOnUiThread(() -> {
                if (!ok && file.exists()) {
                    Toast.makeText(this, "Could not delete", Toast.LENGTH_SHORT).show();
                    return;
                }
                final int at = stage.index();
                files.remove(file);
                pages.clear();
                loading.clear();
                if (files.isEmpty()) {
                    finish();
                    return;
                }
                stage.setCount(files.size());
                stage.show(Math.min(at, files.size() - 1));
            });
        }).start();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        loader.shutdown();
        detailThread.execute(() -> {
            if (region != null) region.recycle();
        });
        detailThread.shutdown();
    }
}
