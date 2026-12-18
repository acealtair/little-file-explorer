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
        if (storages.length > 1 && activity.folderAccessible(storages[1]))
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

        // Bookmarks are a separate section, using the exact same three-column tile layout.
        if (!activity.bookmarks.isEmpty() || SHOW_EMPTY_BOOKMARKS) {
            final TextView heading = new TextView(activity);
            heading.setText("Bookmarks (" + activity.bookmarks.size() + ")");
            heading.setTextSize(18);
            heading.setTextColor(0xFFFFFFFF);
            heading.setPadding(activity.dp(8), activity.dp(18), activity.dp(8), activity.dp(6));
            content.addView(heading, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

            final ArrayList<HomeTile> bookmarkTiles = new ArrayList<>();
            String problem = null;
            for (final String path : new ArrayList<>(activity.bookmarks)) {
                if (path == null || path.length() == 0) continue;
                try {
                    final File file = new File(path);
                    String name = file.getName();
                    if (name.length() == 0) name = path;
                    final String date = file.exists()
                            ? new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(new Date(file.lastModified()))
                            : "Missing";
                    bookmarkTiles.add(new HomeTile(name, date, activity.iconProvider.iconFor(file), file, true, true));
                } catch (Throwable error) {
                    problem = String.valueOf(error);
                }
            }
            try {
                addTileRows(content, bookmarkTiles);
            } catch (Throwable error) {
                problem = String.valueOf(error);
            }
            if (problem != null || bookmarkTiles.isEmpty()) {
                // never leave a heading with nothing under it: say what went wrong
                final TextView note = new TextView(activity);
                note.setText("Bookmarks could not be shown: "
                        + (problem != null ? problem : activity.bookmarks.size() + " saved, none readable"));
                note.setTextSize(12);
                note.setTextColor(0xFFFF8A80);
                note.setPadding(activity.dp(8), activity.dp(4), activity.dp(8), activity.dp(4));
                content.addView(note);
            }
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

    /** temporary: keep the Bookmarks heading (with its count) even with none saved, while bookmarks are debugged */
    private static final boolean SHOW_EMPTY_BOOKMARKS = true;

    private View makeTile(final HomeTile tile) {
        final LinearLayout view = new LinearLayout(activity);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setGravity(Gravity.CENTER);
        view.setMinimumHeight(activity.dp(120));
        view.setPadding(activity.dp(6), activity.dp(14), activity.dp(6), activity.dp(14));
        view.setBackgroundResource(R.drawable.tile_bg);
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
                    activity.currentState.changeTo(AppState.Mode.OPEN_FILE);
                    activity.currentSelectedFiles.clear();
                    activity.currentSelectedFiles.add(tile.target);
                    activity.dialogs.openListDialog.setTitle(tile.target.getName());
                    activity.dialogs.openListDialog.show();
                }
            });
        }
        if (tile.bookmark) {
            view.setOnLongClickListener(v -> {
                showRemoveBookmarkDialog(tile.target);
                return true;
            });
        }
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

    private void showRemoveBookmarkDialog(final File file) {
        final Dialog dialog = new Dialog(activity, activity.getCurrentDialogTheme());
        dialog.setTitle(file.getName());
        final Button remove = new Button(activity);
        remove.setText("Remove bookmark");
        remove.setOnClickListener(v -> {
            dialog.dismiss();
            activity.toggleBookmark(file);
            build();
        });
        dialog.setContentView(remove);
        dialog.show();
    }


}
