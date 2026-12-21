package com.martinmimigames.simplefileexplorer;

import android.app.Dialog;
import android.os.Build;
import android.os.StatFs;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import com.martinmimigames.simplefileexplorer.view.IconDrawable;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;

final class HomePageController {
    private final MainActivity activity;

    HomePageController(MainActivity activity) { this.activity = activity; }

    /** one shortcut on the home page */
    private static final class HomeTile {
        final String label;
        final String info;
        final int icon;
        final File target;
        final boolean enabled;
        final boolean bookmark;
        /** filled in by makeTile so a tile can be updated after it is shown */
        ImageView iconView;
        TextView infoView;

        HomeTile(String label, String info, int icon, File target) {
            this(label, info, icon, target, true, false);
        }

        HomeTile(String label, String info, int icon, File target, boolean enabled, boolean bookmark) {
            this.label = label;
            this.info = info;
            this.icon = icon;
            this.target = target;
            this.enabled = enabled;
            this.bookmark = bookmark;
        }
    }

    private String storageInfo(File storage) {
        try {
            if (Build.VERSION.SDK_INT >= 18) {
                StatFs stat = new StatFs(storage.getPath());
                long total = stat.getTotalBytes();
                long used = total - stat.getAvailableBytes();
                return FileOperation.getReadableMemorySize(used) + " / " + FileOperation.getReadableMemorySize(total);
            }
        } catch (Exception ignored) {
        }
        return "";
    }


    void build() {
        final LinearLayout content = activity.findViewById(R.id.home_content);
        content.removeAllViews();

        // main storage, SD card (or a greyed out placeholder), recents
        final ArrayList<HomeTile> storageTiles = new ArrayList<>();
        final File[] storages = FileOperation.getAllStorages(activity);
        if (storages.length > 0)
            storageTiles.add(new HomeTile("Main Storage", storageInfo(storages[0]), R.drawable.folder_full, storages[0]));
        if (storages.length > 1 && (activity.folderAccessible(storages[1]) || storages[1].isDirectory()))
            storageTiles.add(new HomeTile("SD Card", storageInfo(storages[1]), R.drawable.folder_full, storages[1]));
        else
            storageTiles.add(new HomeTile("SD Card", "UNAVAILABLE", R.drawable.folder_empty, null, false, false));
        final HomeTile recentsTile = new HomeTile("Recents", "Counting...", R.drawable.folder_full,
                new File(MainActivity.RECENTS_PATH));
        storageTiles.add(recentsTile);
        for (int i = 2; i < storages.length; i++)
            if (activity.folderAccessible(storages[i]))
                storageTiles.add(new HomeTile(storages[i].getName(), storageInfo(storages[i]), R.drawable.folder_full, storages[i]));
        // Permanent shortcuts keep their own first grid.
        addTileRows(content, storageTiles);
        fillRecentsTile(recentsTile);

        // Show the section only when at least one bookmark can be displayed.
        final ArrayList<HomeTile> bookmarkTiles = new ArrayList<>();
        for (final String path : new ArrayList<>(activity.bookmarks)) {
            if (path == null || path.length() == 0) continue;
            final File file = new File(path);
            String name = file.getName();
            if (name.length() == 0) name = path;
            final String date = file.exists()
                    ? new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(new Date(file.lastModified()))
                    : "Missing";
            bookmarkTiles.add(new HomeTile(name, date, activity.iconProvider.iconFor(file), file, true, true));
        }
        if (!bookmarkTiles.isEmpty()) {
            final TextView heading = new TextView(activity);
            heading.setText("Bookmarks");
            heading.setTextSize(18);
            heading.setTextColor(activity.foregroundColor());
            heading.setPadding(activity.dp(8), activity.dp(18), activity.dp(8), activity.dp(6));
            content.addView(heading, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            addTileRows(content, bookmarkTiles);
        }
    }

    /** lays tiles out three to a row; unused slots stay empty so tiles keep the same width */
    private void addTileRows(final LinearLayout content, final ArrayList<HomeTile> tiles) {
        final int perRow = 3;
        LinearLayout row = null;
        for (int i = 0; i < tiles.size(); i++) {
            if (i % perRow == 0) {
                row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                content.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            }
            final LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, activity.dp(124), 1f);
            params.setMargins(activity.dp(4), activity.dp(4), activity.dp(4), activity.dp(4));
            row.addView(makeTile(tiles.get(i)), params);
        }
        if (row != null && tiles.size() % perRow != 0) {
            for (int k = tiles.size() % perRow; k < perRow; k++) {
                row.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1f));
            }
        }
    }

    /** counts the recent files in the background, then shows the count and the newest file's icon */
    private void fillRecentsTile(final HomeTile tile) {
        activity.executor.execute(() -> {
            final ArrayList<File> found = RecentsScanner.scan(activity, activity.recentsDays, true);
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || tile.infoView == null) return;
                final int n = found.size();
                tile.infoView.setText(n >= RecentsScanner.MAX_RESULTS ? n + "+ items" : n + (n == 1 ? " item" : " items"));
                if (n > 0)
                    tile.iconView.setImageDrawable(
                            activity.iconProvider.pixelImage(activity.iconProvider.iconFor(found.get(0)), 48).getDrawable());
                setIconAlpha(tile.iconView, n == 0 ? 128 : 255);
            });
        });
    }

    @SuppressWarnings("deprecation")
    private static void setIconAlpha(final ImageView view, final int alpha) {
        view.setAlpha(alpha);
    }

    /** rounded tile in the theme's text color at low opacity, a bit stronger while pressed */
    private android.graphics.drawable.Drawable tileBackground() {
        final int radius = activity.roundedCorners ? activity.dp(12) : 0;
        final android.util.TypedValue solid = new android.util.TypedValue();
        if (activity.getTheme().resolveAttribute(R.attr.tilebg, solid, true)
                && solid.type >= android.util.TypedValue.TYPE_FIRST_COLOR_INT
                && solid.type <= android.util.TypedValue.TYPE_LAST_COLOR_INT) {
            final android.graphics.drawable.GradientDrawable fill = new android.graphics.drawable.GradientDrawable();
            fill.setColor(solid.data);
            fill.setCornerRadius(radius);
            final android.graphics.drawable.GradientDrawable press = new android.graphics.drawable.GradientDrawable();
            press.setColor(solid.data + 0x00181818);
            press.setCornerRadius(radius);
            final android.graphics.drawable.StateListDrawable opaque = new android.graphics.drawable.StateListDrawable();
            opaque.addState(new int[]{android.R.attr.state_pressed}, press);
            opaque.addState(new int[]{}, fill);
            return opaque;
        }
        final int rgb = activity.foregroundColor() & 0x00FFFFFF;
        final android.graphics.drawable.GradientDrawable normal = new android.graphics.drawable.GradientDrawable();
        normal.setColor(rgb | 0x22000000);
        normal.setCornerRadius(radius);
        final android.graphics.drawable.GradientDrawable pressed = new android.graphics.drawable.GradientDrawable();
        pressed.setColor(rgb | 0x44000000);
        pressed.setCornerRadius(radius);
        final android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, pressed);
        states.addState(new int[]{}, normal);
        return states;
    }

    private View makeTile(final HomeTile tile) {
        final LinearLayout view = new LinearLayout(activity);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setGravity(Gravity.CENTER);
        view.setMinimumHeight(activity.dp(120));
        view.setPadding(activity.dp(6), activity.dp(14), activity.dp(6), activity.dp(14));
        view.setBackgroundDrawable(tileBackground());
        view.setClickable(tile.enabled);

        final ImageView icon = activity.iconProvider.pixelImage(tile.icon, 48);
        tile.iconView = icon;
        // unavailable things (no SD card) look half faded, like hidden files in the list
        if (!tile.enabled) setIconAlpha(icon, 128);
        view.addView(icon, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        final TextView label = new TextView(activity);
        label.setText(tile.label);
        label.setTextSize(14);
        label.setGravity(Gravity.CENTER);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        if (!tile.enabled) label.setTextColor(0xFF7A7A7A);
        view.addView(label, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        if (!tile.info.isEmpty()) {
            final TextView info = new TextView(activity);
            info.setText(tile.info);
            info.setTextSize(11);
            info.setTextColor(0xFF9E9E9E);
            info.setGravity(Gravity.CENTER);
            info.setSingleLine(true);
            tile.infoView = info;
            view.addView(info, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        if (tile.enabled) {
            view.setOnClickListener(v -> {
                if (!activity.checkPermission()) return;
                if (MainActivity.RECENTS_PATH.equals(tile.target.getPath()) || tile.target.isDirectory()) {
                    activity.listItem(tile.target);
                } else {
                    activity.openFile(tile.target);
                }
            });
        }
        if (tile.bookmark) {
            view.setOnLongClickListener(v -> {
                showRemoveBookmarkDialog(tile.target);
                return true;
            });
        }
        if (tile.bookmark && activity.thumbnailsEnabled && tile.target.isFile()) showThumbnail(tile, 0);
        if (tile.bookmark) {
            // bookmark ribbon in the corner, like the one in the file list
            final FrameLayout frame = new FrameLayout(activity);
            frame.addView(view, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            final ImageView mark = new ImageView(activity);
            mark.setImageDrawable(new IconDrawable(IconDrawable.BOOKMARK_FILLED, 0xFF00A4C9));
            final FrameLayout.LayoutParams markParams = new FrameLayout.LayoutParams(
                    activity.dp(20), activity.dp(20), Gravity.TOP | Gravity.RIGHT);
            markParams.setMargins(0, activity.dp(6), activity.dp(6), 0);
            frame.addView(mark, markParams);
            return frame;
        }
        return view;
    }

    /** a bookmarked picture or apk shows its preview instead of the generic icon (not the Recents tile) */
    private void showThumbnail(final HomeTile tile, final int attempt) {
        final android.graphics.drawable.Drawable preview = activity.thumbnails.get(tile.target);
        if (preview != null) {
            if (tile.iconView != null) {
                tile.iconView.setImageDrawable(preview);
                tile.iconView.setScaleType(ImageView.ScaleType.CENTER_CROP);
                tile.iconView.setLayoutParams(new LinearLayout.LayoutParams(activity.dp(56), activity.dp(56)));
            }
            return;
        }
        if (attempt < 20 && tile.iconView != null) tile.iconView.postDelayed(() -> showThumbnail(tile, attempt + 1), 500);
    }

    private void showRemoveBookmarkDialog(final File file) {
        final Dialog dialog = new PopupDialog(activity);
        dialog.setTitle(file.getName());
        final LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        final TextView remove = activity.newListRow("Remove bookmark");
        remove.setOnClickListener(v -> {
            dialog.dismiss();
            activity.toggleBookmark(file);
            build();
        });
        final TextView cancel = activity.newListRow("Cancel");
        cancel.setOnClickListener(v -> dialog.dismiss());
        box.addView(activity.newRowPair(cancel, remove));
        dialog.setContentView(box);
        dialog.show();
    }


}
