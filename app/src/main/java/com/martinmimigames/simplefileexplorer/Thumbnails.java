package com.martinmimigames.simplefileexplorer;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import java.io.File;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Small previews for the file list: the picture itself for images, the app's own icon for apk files. */
final class Thumbnails {
    private final MainActivity activity;
    private final int size;
    private final LinkedHashMap<String, Bitmap> cache = new LinkedHashMap<String, Bitmap>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(final Map.Entry<String, Bitmap> eldest) {
            return size() > 300;
        }
    };
    private final HashSet<String> busy = new HashSet<>();
    private final HashSet<String> failed = new HashSet<>();
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private boolean refreshQueued;

    Thumbnails(final MainActivity activity) {
        this.activity = activity;
        this.size = activity.dp(40);
    }

    private static String ending(final File file) {
        final String n = file.getName();
        final int dot = n.lastIndexOf('.');
        return dot < 0 ? "" : n.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** the preview when it is ready; otherwise null (and it starts loading, the list refreshes when done) */
    Drawable get(final File file) {
        final String ext = ending(file);
        final boolean apk = ext.equals("apk");
        if (!apk && !ImageViewerActivity.isImage(file)) return null;
        final String key = file.getPath() + "|" + file.lastModified();
        synchronized (this) {
            final Bitmap ready = cache.get(key);
            if (ready != null) {
                final BitmapDrawable drawable = new BitmapDrawable(activity.getResources(), ready);
                drawable.setFilterBitmap(true);
                return drawable;
            }
            if (failed.contains(key) || !busy.add(key)) return null;
        }
        pool.execute(() -> {
            Bitmap result = null;
            try {
                result = apk ? apkIcon(file) : picture(file);
            } catch (Throwable ignored) {
            }
            synchronized (this) {
                busy.remove(key);
                if (result == null) failed.add(key);
                else {
                    result.setDensity(Bitmap.DENSITY_NONE);
                    cache.put(key, result);
                }
                if (result == null || refreshQueued) return;
                refreshQueued = true;
            }
            activity.runOnUiThread(() -> {
                synchronized (this) {
                    refreshQueued = false;
                }
                activity.directoryAdapter.notifyDataSetChanged();
            });
        });
        return null;
    }

    private Bitmap picture(final File file) {
        Bitmap source = null;
        // AV1 is slow to decode on old phones, so only small files get a preview
        final int[] avifSize = ending(file).equals("avif") && file.length() <= 1_500_000L ? NativeArchives.avifInfo(file) : null;
        if (avifSize != null) {
            final long handle = NativeArchives.avifOpen(file.getAbsolutePath());
            if (handle != 0) {
                try {
                    final float scale = Math.min(1f, (float) size / Math.min(avifSize[0], avifSize[1]));
                    source = NativeArchives.avif(handle, 0, 0, avifSize[0], avifSize[1],
                            Math.max(1, Math.round(avifSize[0] * scale)), Math.max(1, Math.round(avifSize[1] * scale)));
                } finally {
                    NativeArchives.avifClose(handle);
                }
            }
        }
        final int[] webp = ending(file).equals("webp") ? NativeArchives.webpInfo(file) : null;
        if (webp != null && webp.length > 2 && webp[2] != 0) {
            // animated: the first frame
            final ImageStage.Page page = Animations.open(file);
            if (page != null) {
                if (page.anim != null) {
                    page.anim.step();
                    page.anim.close();
                }
                source = page.bmp;
            }
        } else if (webp != null) {
            // decoded straight to about the thumbnail size
            final float scale = Math.min(1f, (float) size / Math.min(webp[0], webp[1]));
            source = NativeArchives.webp(file, 0, 0, webp[0], webp[1],
                    Math.max(1, Math.round(webp[0] * scale)), Math.max(1, Math.round(webp[1] * scale)));
        }
        if (source == null && (webp == null || webp[2] == 0) && avifSize == null) {
            final BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            while (Math.min(bounds.outWidth, bounds.outHeight) / (sample * 2) >= size) sample *= 2;
            final BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            source = BitmapFactory.decodeFile(file.getPath(), options);
        }
        if (source == null) return null;
        final Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        final float scale = Math.max((float) size / source.getWidth(), (float) size / source.getHeight());
        final Matrix matrix = new Matrix();
        matrix.postScale(scale, scale);
        matrix.postTranslate((size - source.getWidth() * scale) / 2f, (size - source.getHeight() * scale) / 2f);
        final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        new Canvas(out).drawBitmap(source, matrix, paint);
        source.recycle();
        return out;
    }

    /** the app's own icon when the apk has one this Android version can show; null keeps the default icon */
    private Bitmap apkIcon(final File file) {
        final PackageManager pm = activity.getPackageManager();
        final PackageInfo info = pm.getPackageArchiveInfo(file.getPath(), 0);
        if (info == null || info.applicationInfo == null) return null;
        final ApplicationInfo app = info.applicationInfo;
        app.sourceDir = file.getPath();
        app.publicSourceDir = file.getPath();
        if (app.icon == 0) return null;
        final Drawable drawable = app.loadIcon(pm);
        if (drawable == null) return null;
        final Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, size, size);
        drawable.draw(new Canvas(out));
        return out;
    }
}
