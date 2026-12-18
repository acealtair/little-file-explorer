package com.martinmimigames.simplefileexplorer;

import android.app.Dialog;
import android.os.Build;
import android.os.StatFs;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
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

        HomeTile(String label, String info, int icon, File target) {
            activity(label, info, icon, target, true, false);
        }

        HomeTile(String label, String info, int icon, File target, boolean enabled, boolean bookmark) {
            activity.label = label;
            activity.info = info;
            activity.icon = icon;
            activity.target = target;
            activity.enabled = enabled;
            activity.bookmark = bookmark;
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


    private void build() {
        final LinearLayout content = findViewById(R.id.home_content);
        content.removeAllViews();

        // main storage, SD card (or a greyed out placeholder), recents (not built yet)
        final ArrayList<HomeTile> storageTiles = new ArrayList<>();
        final File[] storages = FileOperation.getAllStorages(activity);
        if (storages.length > 0)
            storageTiles.add(new HomeTile("Main Storage", storageInfo(storages[0]), R.drawable.folder_full, storages[0]));
        if (storages.length > 1 && folderAccessible(storages[1]))
            storageTiles.add(new HomeTile("SD Card", storageInfo(storages[1]), R.drawable.folder_full, storages[1]));
        else
            storageTiles.add(new HomeTile("SD Card", "UNAVAILABLE", R.drawable.folder_empty, null, false, false));
        storageTiles.add(new HomeTile("Recents", "Coming soon", R.drawable.folder_empty, null, false, false));
        for (int i = 2; i < storages.length; i++)
            if (folderAccessible(storages[i]))
                storageTiles.add(new HomeTile(storages[i].getName(), storageInfo(storages[i]), R.drawable.folder_full, storages[i]));
        addTileRows(content, storageTiles);

        // bookmarks the user added
        final ArrayList<HomeTile> marks = new ArrayList<>();
        for (final String path : bookmarks) {
            final File file = new File(path);
            if (file.exists()) marks.add(new HomeTile(file.getName(), "", iconProvider.iconFor(file), file, true, true));
        }
        addTileRows(content, marks);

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
            final LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            params.setMargins(dp(4), dp(4), dp(4), dp(4));
            row.addView(makeTile(tiles.get(i)), params);
        }
        if (row != null && tiles.size() % perRow != 0) {
            for (int k = tiles.size() % perRow; k < perRow; k++) {
                row.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1f));
            }
        }
    }

    private View makeTile(final HomeTile tile) {
        final LinearLayout view = new LinearLayout(activity);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setGravity(Gravity.CENTER);
        view.setMinimumHeight(dp(120));
        view.setPadding(dp(6), dp(14), dp(6), dp(14));
        view.setBackgroundResource(R.drawable.tile_bg);
        view.setClickable(tile.enabled);

        final ImageView icon = iconProvider.pixelImage(tile.icon, 48);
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
            view.addView(info, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        if (tile.enabled) {
            view.setOnClickListener(v -> {
                if (!checkPermission()) return;
                if (tile.target.isDirectory()) {
                    listItem(tile.target);
                } else {
                    currentState.changeTo(AppState.Mode.OPEN_FILE);
                    currentSelectedFiles.clear();
                    currentSelectedFiles.add(tile.target);
                    dialogs.openListDialog.setTitle(tile.target.getName());
                    dialogs.openListDialog.show();
                }
            });
        }
        if (tile.bookmark) {
            view.setOnLongClickListener(v -> {
                showRemoveBookmarkDialog(tile.target);
                return true;
            });
        }
        return view;
    }

    private void showRemoveBookmarkDialog(final File file) {
        final Dialog dialog = new Dialog(activity, getCurrentDialogTheme());
        dialog.setTitle(file.getName());
        final Button remove = new Button(activity);
        remove.setText("Remove bookmark");
        remove.setOnClickListener(v -> {
            dialog.dismiss();
            toggleBookmark(file);
            build();
        });
        dialog.setContentView(remove);
        dialog.show();
    }


}
