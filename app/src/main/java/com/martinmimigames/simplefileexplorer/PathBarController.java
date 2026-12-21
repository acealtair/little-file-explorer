package com.martinmimigames.simplefileexplorer;

import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;

/** Builds the breadcrumb path bar and resolves storage/bookmark anchors. */
final class PathBarController {
    private final MainActivity activity;

    PathBarController(MainActivity activity) {
        this.activity = activity;
    }

    private ArrayList<String[]> pathAnchors() {
        ArrayList<String[]> anchors = new ArrayList<>();
        File[] storages = FileOperation.getAllStorages(activity);
        for (int i = 0; i < storages.length; i++) {
            String name = i == 0 ? "Main Storage" : (i == 1 ? "SD Card" : storages[i].getName());
            anchors.add(new String[]{trimSlash(storages[i].getAbsolutePath()), name});
        }
        for (String bookmark : activity.bookmarks) {
            if (bookmark == null || bookmark.length() == 0) continue;
            String clean = trimSlash(bookmark);
            String name = new File(clean).getName();
            if (name.length() == 0) name = clean;
            anchors.add(new String[]{clean, name});
        }
        return anchors;
    }

    private static String trimSlash(String path) {
        while (path.length() > 1 && path.endsWith("/"))
            path = path.substring(0, path.length() - 1);
        return path;
    }

    private void addSeparator(LinearLayout bar) {
        if (bar.getChildCount() == 0) return; // the path starts at its first place: no Home in front
        TextView separator = new TextView(activity);
        separator.setText(" > ");
        separator.setTextColor(0xFF9E9E9E);
        bar.addView(separator);
    }

    private TextView makePart(String text) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextSize(14);
        tv.setPadding(activity.dp(4), activity.dp(8), activity.dp(4), activity.dp(8));
        tv.setClickable(true);
        return tv;
    }

    void build(String path) {
        LinearLayout bar = activity.findViewById(R.id.path_segments);
        bar.removeAllViews();
        if (activity.archive != null) {
            // inside an archive the archive is the root: /folder/file
            final File root = activity.archive.work;
            final View top = makePart(activity.archive.source != null ? activity.archive.source.getName() : "/");
            top.setOnClickListener(v -> activity.listItem(root));
            bar.addView(top);
            StringBuilder rel = new StringBuilder();
            for (String part : (path == null ? "" : path).split("/")) {
                if (part.isEmpty()) continue;
                rel.append('/').append(part);
                final File target = new File(root, rel.toString());
                addSeparator(bar);
                final View segment = makePart(part);
                segment.setOnClickListener(v -> activity.listItem(target));
                bar.addView(segment);
            }
            final View end = activity.findViewById(R.id.path_scroll);
            end.post(() -> ((HorizontalScrollView) end).fullScroll(View.FOCUS_RIGHT));
            return;
        }
        if (MainActivity.RECENTS_PATH.equals(path)) {
            addSeparator(bar);
            bar.addView(makePart("Recents"));
        } else if (path != null && activity.archives.recentsOrigin(path) != null) {
            // an archive opened from Recents: Home > Recents > test.zip > folder
            addSeparator(bar);
            final View recents = makePart("Recents");
            recents.setOnClickListener(v -> activity.listItem(new File(MainActivity.RECENTS_PATH)));
            bar.addView(recents);
            final String origin = activity.archives.recentsOrigin(path);
            final String parent = new File(origin).getParent() == null ? "" : new File(origin).getParent();
            StringBuilder prefix = new StringBuilder(parent.equals("/") ? "" : parent);
            for (String part : path.substring(parent.equals("/") ? 0 : parent.length()).split("/")) {
                if (part.isEmpty()) continue;
                prefix.append('/').append(part);
                final String target = prefix.toString();
                addSeparator(bar);
                View segment = makePart(part);
                segment.setOnClickListener(v -> activity.listItem(new File(target)));
                bar.addView(segment);
            }
        } else if (path != null) {
            String anchorPath = "";
            String anchorName = null;
            for (String[] anchor : pathAnchors()) {
                if ((path.equals(anchor[0]) || path.startsWith(anchor[0] + "/"))
                        && anchor[0].length() > anchorPath.length()) {
                    anchorPath = anchor[0];
                    anchorName = anchor[1];
                }
            }
            StringBuilder prefix = new StringBuilder();
            String remaining = path;
            if (anchorName != null) {
                final String target = anchorPath;
                addSeparator(bar);
                View anchorView = makePart(anchorName);
                anchorView.setOnClickListener(v -> activity.listItem(new File(target)));
                bar.addView(anchorView);
                prefix.append(anchorPath);
                remaining = path.substring(anchorPath.length());
            }
            for (String part : remaining.split("/")) {
                if (part.isEmpty()) continue;
                prefix.append('/').append(part);
                final String target = prefix.toString();
                addSeparator(bar);
                View segment = makePart(part);
                segment.setOnClickListener(v -> activity.listItem(new File(target)));
                bar.addView(segment);
            }
        }
        View scroll = activity.findViewById(R.id.path_scroll);
        scroll.post(() -> ((HorizontalScrollView) scroll).fullScroll(View.FOCUS_RIGHT));
    }
}
