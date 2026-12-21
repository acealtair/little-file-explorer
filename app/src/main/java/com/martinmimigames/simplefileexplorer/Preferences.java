package com.martinmimigames.simplefileexplorer;

import android.content.Context;
import android.content.SharedPreferences;

final class Preferences {

    static final String FILE_PATH_KEY = "file_path";
    static final String TOGGLE_HIDDEN_KEY = "toggle_hidden";

    static final String BOOKMARKS_KEY = "bookmarks";
    static final String TABS_KEY = "tabs";
    static final String TAB_INDEX_KEY = "tab_index";

    static final String SORT_MODE_KEY = "sort_mode";
    static final String FOLDERS_FIRST_KEY = "folders_first";
    static final String RECENTS_DAYS_KEY = "recents_days";
    static final String WALLPAPER_KEY = "wallpaper";
    static final String ROUNDED_KEY = "rounded_tiles";
    static final String HAPTICS_KEY = "haptics";
    static final String THUMBNAILS_KEY = "thumbnails";
    static final String GALLERY_ANIM_KEY = "gallery_transition";
    static final String ROOT_KEY = "root_enabled";
    static final String THEME_KEY = "theme7";

    SharedPreferences sharedPreferences;


    void onCreate(Context context) {
        sharedPreferences = context.getSharedPreferences(context.getPackageName(), Context.MODE_PRIVATE);
    }

    SharedPreferences getSharedPreferences() {
        return sharedPreferences;
    }
}
