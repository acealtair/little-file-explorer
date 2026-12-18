package com.martinmimigames.simplefileexplorer;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.widget.ImageView;

import java.io.File;
import java.util.Locale;

/** Loads, scales, and caches the file-type icons used by the list and home screen. */
final class FileIconProvider {
    private final Activity activity;
    private final android.util.SparseArray<Bitmap> iconCache = new android.util.SparseArray<>();

    FileIconProvider(Activity activity) {
        this.activity = activity;
    }

    private int dp(int value) {
        return (int) (value * activity.getResources().getDisplayMetrics().density + 0.5f);
    }

    private ImageView getImageView(int imageId) {
        return pixelImage(imageId, 40);
    }

    private final android.util.SparseArray<Bitmap> iconCache = new android.util.SparseArray<>();

    /**
     * Pixel art icon enlarged by a whole number so every pixel stays a sharp square.
     */
    private ImageView pixelImage(final int res, final int dpSize) {
        final ImageView view = new ImageView(this);
        final Bitmap scaled;
        // All file icons are 12x12 atlas cells. Check the scaled cache before
        // decoding the source PNG: the previous code decoded it for every row.
        final int factor = Math.max(1, Math.round(dp(dpSize) / 12.0f));
        final int key = res * 64 + factor;
        synchronized (iconCache) {
            Bitmap cached = iconCache.get(key);
            if (cached == null) {
                final Bitmap source = BitmapFactory.decodeResource(getResources(), res, noScaling());
                if (source == null) return view;
                cached = Bitmap.createScaledBitmap(source, source.getWidth() * factor,
                        source.getHeight() * factor, false);
                if (cached != source) source.recycle();
                cached.setDensity(Bitmap.DENSITY_NONE);
                iconCache.put(key, cached);
            }
            scaled = cached;
        }
        final BitmapDrawable drawable = new BitmapDrawable(getResources(), scaled);
        drawable.setFilterBitmap(false);
        view.setImageDrawable(drawable);
        view.setScaleType(ImageView.ScaleType.CENTER);
        return view;
    }

    private static BitmapFactory.Options noScaling() {
        final BitmapFactory.Options options = new BitmapFactory.Options();
        options.inScaled = false;
        return options;
    }

    /** picks an icon from the folder state or the file extension */
    private int iconFor(final File file) {
        if (file.isDirectory()) {
            // Folder contents are intentionally not inspected while listing a parent.
            return R.drawable.folder_full;
        }
        final String name = file.getName().toLowerCase(Locale.ROOT);
        final int dot = name.lastIndexOf('.');
        final String ext = dot < 0 ? "" : name.substring(dot + 1);
        switch (ext) {
            case "apk", "apks", "xapk":
                return R.drawable.apk;
            case "pdf":
                return R.drawable.pdf;
            case "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "jar", "lz", "zst", "cab", "iso", "dmg":
                return R.drawable.archive;
            case "doc", "docx", "odt", "rtf", "xls", "xlsx", "ods", "ppt", "pptx", "odp",
                    "csv", "html", "htm", "epub", "mobi", "azw", "azw3":
                return R.drawable.document;
            case "oga", "ogg", "opus", "mp3", "m4a", "aac", "flac", "wav", "wma", "aiff", "aif", "mid", "midi":
                return R.drawable.audio;
            case "txt", "log", "md", "markdown", "json", "jsonl", "xml", "ini", "cfg", "conf",
                    "properties", "yml", "yaml", "toml", "sql", "csvs",
                    "java", "kt", "kts", "c", "h", "cc", "cpp", "hh", "hpp", "rs", "go",
                    "py", "pyw", "js", "jsx", "ts", "tsx", "css", "scss", "less",
                    "sh", "bash", "zsh", "bat", "cmd", "ps1", "gradle", "lua", "rb", "php",
                    "swift", "dart", "make", "mk", "cmake", "diff", "patch":
                return R.drawable.text;
            default:
                break;
        }
        switch (FileProvider.getFileType(file).split("/")[0]) {
            case "image":
                return R.drawable.image;
            case "video":
                return R.drawable.video;
            case "audio":
                return R.drawable.audio;
            case "text":
                return R.drawable.text;
            default:
                return R.drawable.unknown;
        }
    }


}
