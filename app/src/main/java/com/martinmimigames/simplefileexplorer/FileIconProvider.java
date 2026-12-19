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

    ImageView getImageView(int imageId) {
        return pixelImage(imageId, 40);
    }

    /**
     * Pixel art icon enlarged by a whole number so every pixel stays a sharp square.
     */
    ImageView pixelImage(final int res, final int dpSize) {
        final ImageView view = new ImageView(activity);
        final Bitmap scaled;
        // All file icons are 12x12 atlas cells. Check the scaled cache before
        // decoding the source PNG: the previous code decoded it for every row.
        final int factor = Math.max(1, Math.round(dp(dpSize) / 12.0f));
        final int key = res * 64 + factor;
        synchronized (iconCache) {
            Bitmap cached = iconCache.get(key);
            if (cached == null) {
                final Bitmap source = BitmapFactory.decodeResource(activity.getResources(), res, noScaling());
                if (source == null) return view;
                cached = Bitmap.createScaledBitmap(source, source.getWidth() * factor,
                        source.getHeight() * factor, false);
                if (cached != source) source.recycle();
                cached.setDensity(Bitmap.DENSITY_NONE);
                iconCache.put(key, cached);
            }
            scaled = cached;
        }
        final BitmapDrawable drawable = new BitmapDrawable(activity.getResources(), scaled);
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
    int iconFor(final File file) {
        if (file.isDirectory()) {
            // Folder contents are intentionally not inspected while listing a parent,
            // so a folder starts as the empty icon.
            return R.drawable.folder_empty;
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
            case "oga", "ogg", "opus", "mp3", "m4a", "aac", "flac", "wav", "wma", "aiff", "aif", "mid", "midi",
                    "m4b", "m4r", "m4p", "weba", "amr", "awb", "3ga", "mka", "ape", "wv", "au", "snd",
                    "ac3", "eac3", "dts", "mp2", "mp1", "mpga", "mpc", "tta", "ra", "ram", "caf", "ogx",
                    "spx", "gsm", "dsf", "dff", "voc", "mod", "xm", "it", "s3m", "kar", "rmi", "wave":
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
