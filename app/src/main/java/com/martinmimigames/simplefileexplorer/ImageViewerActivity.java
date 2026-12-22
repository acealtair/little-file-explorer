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
        if (n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".bmp") || n.endsWith(".gif")) return true;
        if (n.endsWith(".avif")) return NativeArchives.webpAvailable();
        if (n.endsWith(".jxl")) return NativeJxl.available();
        return n.endsWith(".webp") && (NativeArchives.webpAvailable() || Build.VERSION.SDK_INT >= 14);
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
        final String[] given = getIntent().getStringArrayExtra("files");
        if (given != null) {
            // opened from Recents: the pictures of that list, in its order
            for (final String path : given) {
                final File f = new File(path);
                if (f.isFile()) files.add(f);
            }
        }
        final File dir = opened.getParentFile();
        final String cache = getCacheDir().getPath();
        // incoming copies from other apps are shown alone; an archive's unpacked folder is a folder like any other
        final boolean copy = opened.getPath().startsWith(cache) && !opened.getPath().startsWith(cache + "/manager/");
        if (given == null && dir != null && !copy) {
            File[] list = dir.listFiles();
            if (list != null) {
                // same order as the folder shows them
                final int savedSort = getSharedPreferences(getPackageName(), MODE_PRIVATE)
                        .getInt(Preferences.SORT_MODE_KEY, AppState.Sort.NAME_UP);
                final int mode = getIntent().getIntExtra("sort", savedSort);
                list = DirectoryController.sortFiles(list, mode >= 0 && mode < AppState.Sort.COUNT ? mode : AppState.Sort.NAME_UP, false);
                for (File f : list) if (f.isFile() && isImage(f)) files.add(f);
            }
        }
        int start = -1;
        for (int i = 0; i < files.size(); i++) if (files.get(i).equals(opened) || given == null && files.get(i).getName().equals(opened.getName())) start = i;
        if (start < 0) {
            files.add(opened);
            start = files.size() - 1;
        }
        final int chosen = getIntent().getIntExtra("transition", getSharedPreferences(getPackageName(), MODE_PRIVATE).getInt(Preferences.GALLERY_ANIM_KEY, 1));
        comic = chosen == 14;
        buildUi();
        stage.transition = chosen;
        if (comic) stage.setComic(true);
        SystemBars.color(this, 0xFF000000, 0xFF000000);
        stage.setCount(files.size());
        final int first = start;
        stage.post(() -> stage.show(first));
        if (comic) scanSizes(first);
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

    private boolean comic;
    private volatile boolean gone;

    /** the shape of one picture from its header alone (nothing is decoded), or null */
    private float[] shapeOf(final File file) {
        try {
            final String name = file.getName().toLowerCase(Locale.ROOT);
            int[] size = name.endsWith(".webp") ? NativeArchives.webpInfo(file) : null;
            if (size == null && Pictures.kind(file) != Pictures.NONE) size = Pictures.info(file);
            int w, h;
            if (size != null) {
                w = size[0];
                h = size[1];
            } else {
                final BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(file.getPath(), o);
                w = o.outWidth;
                h = o.outHeight;
                if (w > 0 && h > 0 && Build.VERSION.SDK_INT >= 5 && name.matches(".*\\.jpe?g")) {
                    final int turn = new android.media.ExifInterface(file.getPath())
                            .getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
                    if (turn == 6 || turn == 8 || turn == 5 || turn == 7) {
                        final int t = w;
                        w = h;
                        h = t;
                    }
                }
            }
            return w > 0 && h > 0 ? new float[]{w, h} : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** reads every picture's size in the background, outward from the one opened, so the strip's heights are exact */
    private void scanSizes(final int start) {
        final ArrayList<File> list = new ArrayList<>(files);
        final Thread scan = new Thread(() -> {
            int[] idx = new int[64];
            float[] asp = new float[64];
            int n = 0;
            long flushed = System.currentTimeMillis();
            for (int d = 0; d < list.size() && !gone; d++) {
                for (int side = 0; side < 2; side++) {
                    final int i = side == 0 ? start + d : start - d;
                    if (i < 0 || i >= list.size() || (d == 0 && side == 1)) continue;
                    final float[] shape = shapeOf(list.get(i));
                    if (shape == null) continue;
                    idx[n] = i;
                    asp[n++] = shape[1] / shape[0];
                    if (n == idx.length || System.currentTimeMillis() - flushed > 120) {
                        final int[] sendI = java.util.Arrays.copyOf(idx, n);
                        final float[] sendA = java.util.Arrays.copyOf(asp, n);
                        n = 0;
                        flushed = System.currentTimeMillis();
                        runOnUiThread(() -> { if (!gone) stage.sizesKnown(sendI, sendA); });
                    }
                }
            }
            if (n > 0 && !gone) {
                final int[] sendI = java.util.Arrays.copyOf(idx, n);
                final float[] sendA = java.util.Arrays.copyOf(asp, n);
                runOnUiThread(() -> { if (!gone) stage.sizesKnown(sendI, sendA); });
            }
        });
        scan.setDaemon(true);
        scan.start();
    }

    private void buildUi() {
        foreground = color(R.attr.foreground, color(android.R.attr.textColorPrimary, 0xFFEEEEEE));
        final int barColor = color(R.attr.topbarbg, color(R.attr.background, 0xFF202020)) | 0xFF000000;
        final FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        stage = new ImageStage(this, this);
        root.addView(stage, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (comic) {
            // reading mode: a narrow side column; the pages take the rest, and all of it when the column is hidden
            final LinearLayout side = new LinearLayout(this);
            side.setOrientation(LinearLayout.VERTICAL);
            side.setGravity(Gravity.CENTER_HORIZONTAL);
            side.addView(icon(IconDrawable.CLOSE, v -> finish()), new LinearLayout.LayoutParams(dp(52), dp(52)));
            counter = new TextView(this);
            counter.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            counter.setSingleLine(true);
            counter.setGravity(Gravity.CENTER);
            counter.setTextColor((foreground & 0x00FFFFFF) | 0xB0000000);
            side.addView(counter, new LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.WRAP_CONTENT));
            final com.martinmimigames.simplefileexplorer.view.VerticalText name = new com.martinmimigames.simplefileexplorer.view.VerticalText(this);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            name.setTextColor((foreground & 0x00FFFFFF) | 0xB0000000);
            name.setPadding(dp(4), dp(8), dp(4), dp(8));
            nameView = name;
            side.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 0, 1f));
            side.addView(icon(IconDrawable.MENU, v -> menu()), new LinearLayout.LayoutParams(dp(52), dp(52)));
            // the column, then the scrollbar against its right edge
            final FrameLayout column = new FrameLayout(this);
            column.setBackgroundColor(barColor);
            column.addView(side, new FrameLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.MATCH_PARENT));
            final com.martinmimigames.simplefileexplorer.view.ScrollStrip strip =
                    new com.martinmimigames.simplefileexplorer.view.ScrollStrip(this, foreground);
            strip.attach(new com.martinmimigames.simplefileexplorer.view.ScrollStrip.Source() {
                @Override public float position() { return stage.comicPosition(); }
                @Override public float span() { return stage.comicSpan(); }
                @Override public void seek(final float position) { stage.comicSeek(position); }
                @Override public int page() { return stage.index(); }
            });
            strip.setHaptics(getIntent().getBooleanExtra("haptics", true));
            stage.strip = strip;
            column.addView(strip, new FrameLayout.LayoutParams(dp(14), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.RIGHT));
            bar = column;
            root.removeView(stage);
            final LinearLayout split = new LinearLayout(this);
            split.setBackgroundColor(0xFF000000);
            split.addView(column, new LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.MATCH_PARENT));
            split.addView(stage, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            setContentView(split);
            return;
        }
        final LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(barColor);
        row.addView(icon(IconDrawable.CLOSE, v -> finish()), new LinearLayout.LayoutParams(dp(52), dp(52)));
        final LinearLayout titles = new LinearLayout(this);
        titles.setGravity(Gravity.CENTER_VERTICAL);
        counter = new TextView(this);
        counter.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        counter.setPadding(0, 0, dp(8), 0);
        counter.setTextColor((foreground & 0x00FFFFFF) | 0xB0000000);
        nameView = new TextView(this);
        nameView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        nameView.setTextColor(foreground);
        nameView.setSingleLine(true);
        nameView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        titles.addView(counter);
        titles.addView(nameView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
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
        stage.shading = show;
        stage.invalidate();
        SystemBars.hide(this, !show);
    }

    private int winFirst, winLast;

    /** in the normal viewer the neighbours stay loaded; in comic everything on screen and two more each way */
    private boolean inWindow(final int i) {
        return comic ? i >= winFirst - 2 && i <= winLast + 2 : Math.abs(i - stage.index()) <= 1;
    }

    @Override
    public void wantRange(final int first, final int last) {
        winFirst = first;
        winLast = last;
        for (int i = first - 2; i <= last + 2; i++) ensure(i);
        final HashSet<Integer> drop = new HashSet<>();
        for (Integer key : pages.keySet()) if (!inWindow(key)) drop.add(key);
        for (Integer key : drop) release(pages.remove(key));
    }

    @Override
    public void indexChanged(final int index) {
        if (!comic) {
            for (int i = index - 1; i <= index + 1; i++) ensure(i);
            final HashSet<Integer> drop = new HashSet<>();
            for (Integer key : pages.keySet()) if (Math.abs(key - index) > 1) drop.add(key);
            stopAnimation();
            for (Integer key : drop) release(pages.remove(key));
            restartAnimation();
        }
        if (index >= 0 && index < files.size()) {
            {
                final String one = "(" + (index + 1) + "/" + files.size() + ")";
                // in the narrow column it goes on one line if it fits, otherwise stacked
                final boolean fits = !comic || counter.getPaint().measureText(one) <= dp(48);
                counter.setSingleLine(fits);
                counter.setText(fits ? one : (index + 1) + "\n-\n" + files.size());
            }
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
                    final ImageStage.Page bad = new ImageStage.Page();
                    bad.failed = true;
                    if (inWindow(i)) pages.put(i, bad);
                    stage.pageLoaded(i);
                    return;
                }
                if (inWindow(i)) pages.put(i, p);
                else release(p);
                stage.pageLoaded(i);
                if (i == stage.index()) restartAnimation();
            });
        });
    }

    /** decodes a copy reduced to what the screen can use; huge pictures are never loaded at full size */
    private ImageStage.Page decode(final File file) {
        try {
            final ImageStage.Page moving = Animations.open(file);
            if (moving != null) return moving;
            final ImageStage.Page avif = decodeAvif(file);
            if (avif != null) return avif;
            final int[] webpSize = file.getName().toLowerCase(Locale.ROOT).endsWith(".webp")
                    ? NativeArchives.webpInfo(file) : null;
            final BitmapFactory.Options bounds = new BitmapFactory.Options();
            if (webpSize == null) {
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(file.getPath(), bounds);
            } else {
                bounds.outWidth = webpSize[0];
                bounds.outHeight = webpSize[1];
            }
            final int w = bounds.outWidth, h = bounds.outHeight;
            if (w <= 0 || h <= 0) return null;
            final android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            final int screenW = Math.max(dm.widthPixels, dm.heightPixels), screenH = Math.min(dm.widthPixels, dm.heightPixels);
            // the largest reduction that still has full detail when the picture is fitted to the screen
            // comic pages are as wide as the screen however tall they are
            final float fitted = comic ? (float) screenH / w : Math.max(Math.min((float) screenW / w, (float) screenH / h),
                    Math.min((float) screenH / w, (float) screenW / h));
            int sample = 1;
            while (sample * 2 <= 1f / fitted) sample *= 2;
            while ((long) (w / sample) * (h / sample) > 12_000_000L) sample *= 2;
            Bitmap bmp = null;
            for (int tries = 0; tries < 3 && bmp == null; tries++) {
                try {
                    if (webpSize != null) {
                        bmp = NativeArchives.webp(file, 0, 0, w, h, Math.max(1, w / sample), Math.max(1, h / sample));
                    } else {
                        final BitmapFactory.Options o = new BitmapFactory.Options();
                        o.inSampleSize = sample;
                        bmp = BitmapFactory.decodeFile(file.getPath(), o);
                    }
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
            page.detailOk = turn == 0 && sample > 1 && (webpSize != null || Build.VERSION.SDK_INT >= 10);
            return page;
        } catch (Throwable t) {
            return null;
        }
    }

    private final Object avifLock = new Object();
    private long avifHandle;
    private File avifFor;

    private static boolean isAvif(final File file) {
        return Pictures.kind(file) != Pictures.NONE;
    }

    /** AV1 pictures are decoded one at a time (they are heavy); only a reduced copy is kept */
    private ImageStage.Page decodeAvif(final File file) {
        if (!isAvif(file)) return null;
        final int[] size = Pictures.info(file);
        if (size == null) return null;
        synchronized (avifLock) {
            final int w = size[0], h = size[1];
            final android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            final int longSide = Math.max(dm.widthPixels, dm.heightPixels), shortSide = Math.min(dm.widthPixels, dm.heightPixels);
            final float fitted = Math.max(Math.min((float) longSide / w, (float) shortSide / h),
                    Math.min((float) shortSide / w, (float) longSide / h));
            int sample = 1;
            while (sample * 2 <= 1f / fitted) sample *= 2;
            final long handle = Pictures.open(file);
            if (handle == 0) return null;
            Bitmap bmp;
            try {
                bmp = NativeArchives.avif(handle, 0, 0, w, h, Math.max(1, w / sample), Math.max(1, h / sample));
            } finally {
                NativeArchives.avifClose(handle);
            }
            if (bmp == null) return null;
            final ImageStage.Page page = new ImageStage.Page();
            page.bmp = bmp;
            page.fullW = w;
            page.fullH = h;
            page.detailOk = sample > 1;
            return page;
        }
    }

    @Override
    public void wantDetail(final int index, final Rect rect, final int sample) {
        if (index < 0 || index >= files.size()) return;
        final File file = files.get(index);
        detailThread.execute(() -> {
            try {
                if (isAvif(file)) {
                    synchronized (avifLock) {
                        if (!file.equals(avifFor)) {
                            if (avifHandle != 0) NativeArchives.avifClose(avifHandle);
                            avifHandle = Pictures.open(file);
                            avifFor = file;
                        }
                        if (avifHandle == 0) return;
                        final Bitmap sharp = NativeArchives.avif(avifHandle, rect.left, rect.top, rect.width(), rect.height(),
                                Math.max(1, rect.width() / Math.max(1, sample)), Math.max(1, rect.height() / Math.max(1, sample)));
                        if (sharp != null) runOnUiThread(() -> stage.setDetail(index, sharp, rect));
                    }
                    return;
                }
                if (file.getName().toLowerCase(Locale.ROOT).endsWith(".webp") && NativeArchives.webpInfo(file) != null) {
                    // the decoder wants an even left and top edge
                    final int left = rect.left & ~1, top = rect.top & ~1;
                    final Rect exact = new Rect(left, top, rect.right, rect.bottom);
                    final Bitmap sharp = NativeArchives.webp(file, left, top, exact.width(), exact.height(),
                            Math.max(1, exact.width() / Math.max(1, sample)), Math.max(1, exact.height() / Math.max(1, sample)));
                    if (sharp != null) runOnUiThread(() -> stage.setDetail(index, sharp, exact));
                    return;
                }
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

    // ------------------------------------------------------------ popups (the same ones the rest of the app uses)

    private TextView row(final CharSequence text, final Runnable action) {
        return PopupDialog.row(this, foreground, text, action);
    }

    private View line() {
        return PopupDialog.line(this, foreground);
    }

    private Dialog popup(final String title, final View content) {
        final PopupDialog dialog = new PopupDialog(this);
        dialog.setTitle(title);
        dialog.setContentView(content);
        dialog.show();
        return dialog;
    }

    private void menu() {
        if (files.isEmpty()) return;
        final File file = files.get(stage.index());
        PopupDialog.choose(this, foreground, file.getName(),
                new String[]{"Share", "Info", "Set as wallpaper", "Delete"},
                new Runnable[]{() -> share(file), () -> info(file), () -> wallpaper(file), () -> confirmDelete(file)});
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
                stopAnimation();
                for (ImageStage.Page old : pages.values()) release(old);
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

    // ------------------------------------------------------------ animated pictures

    private Thread animator;
    private boolean paused;

    private void release(final ImageStage.Page page) {
        if (page != null && page.anim != null) page.anim.close();
    }

    private void stopAnimation() {
        if (animator != null) {
            animator.interrupt();
            animator = null;
        }
    }

    /** plays the current picture when it is animated (the neighbours stay on their first frame) */
    private void restartAnimation() {
        stopAnimation();
        final ImageStage.Page page = pages.get(stage.index());
        if (paused || page == null || page.anim == null) return;
        final ImageStage.Anim anim = page.anim;
        animator = new Thread(() -> {
            try {
                while (!Thread.currentThread().isInterrupted() && anim.step()) {
                    stage.postInvalidate();
                    Thread.sleep(Math.max(20, anim.delay()));
                }
            } catch (InterruptedException ignored) {
            }
        });
        animator.start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        paused = true;
        stopAnimation();
    }

    @Override
    protected void onResume() {
        super.onResume();
        paused = false;
        if (stage != null) restartAnimation();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        gone = true;
        stopAnimation();
        for (ImageStage.Page old : pages.values()) release(old);
        loader.shutdown();
        detailThread.execute(() -> {
            if (region != null) region.recycle();
            synchronized (avifLock) {
                if (avifHandle != 0) NativeArchives.avifClose(avifHandle);
                avifHandle = 0;
            }
        });
        detailThread.shutdown();
    }
}
