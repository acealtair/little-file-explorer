package com.martinmimigames.simplefileexplorer;

import android.content.SharedPreferences;
import android.view.View;

import org.json.JSONArray;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Owns bookmark persistence and keeps bookmark-dependent views synchronized. */
final class BookmarkManager {
    private final MainActivity activity;
    private final ArrayList<String> paths = new ArrayList<>();

    BookmarkManager(MainActivity activity) {
        this.activity = activity;
    }

    ArrayList<String> getPaths() {
        return paths;
    }

    void load(SharedPreferences save) {
        paths.clear();
        try {
            String json = save.getString(Preferences.BOOKMARKS_KEY, null);
            if (json != null) {
                JSONArray array = new JSONArray(json);
                for (int i = 0; i < array.length(); i++) paths.add(array.getString(i));
            }
        } catch (Exception ignored) {
        }
    }

    void put(SharedPreferences.Editor editor) {
        JSONArray array = new JSONArray();
        for (String path : paths) array.put(path);
        editor.putString(Preferences.BOOKMARKS_KEY, array.toString());
    }

    void toggle(File file) {
        String path = file.getPath();
        if (!paths.remove(path)) paths.add(path);
        saveAndRefresh();
    }

    void set(List<File> files, boolean on) {
        for (File file : files) {
            if (on) {
                if (!paths.contains(file.getPath())) paths.add(file.getPath());
            } else {
                paths.remove(file.getPath());
            }
        }
        saveAndRefresh();
    }

    private void saveAndRefresh() {
        SharedPreferences.Editor editor = activity.preferences.getSharedPreferences().edit();
        put(editor);
        editor.commit();
        activity.directoryAdapter.setBookmarks(new ArrayList<>(paths));
        View home = activity.findViewById(R.id.home_scroll);
        if (home != null && home.getVisibility() == View.VISIBLE) activity.homePage.build();
    }
}
