package com.martinmimigames.simplefileexplorer;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.content.res.Configuration;
import android.os.Build;
import android.view.View;

import java.io.File;
import java.util.Comparator;

import mg.utils.helper.MainThread;

final class AppState {
    private final MainActivity activity;

    private String sorterName;
    private boolean sorterAscending;

    String filePath;
    File parent;
    int theme;
    byte mode;

        @TargetApi(Build.VERSION_CODES.FROYO)
        static final class Theme {

            @SuppressLint("InlinedApi")
            static final int LIGHT_THEME = Configuration.UI_MODE_NIGHT_NO;
            @SuppressLint("InlinedApi")
            static final int DARK_THEME = Configuration.UI_MODE_NIGHT_YES;
            @TargetApi(Build.VERSION_CODES.FROYO)
            static final int SYSTEM_THEME = -1;

        }

        static final class Sorters {
            private static final Comparator<Long> LONG_COMPARATOR = (i1, i2) -> Math.toIntExact(Math.max(Math.min(i1 - i2, 1), -1));

            static final Comparator<File> DESCENDING_CHARACTER = (f1, f2) -> f2.getName().compareToIgnoreCase(f1.getName());
            static final String DESCENDING_CHARACTER_SORTER_TAG = "character";

            static final Comparator<File> DESCENDING_MODIFIED_TIME = (f1, f2) -> LONG_COMPARATOR.compare(f2.lastModified(), f1.lastModified());
            static final String DESCENDING_MODIFIED_TIME_SORTER_TAG = "modified";

            static final Comparator<File> DESCENDING_FILE_SIZE = (f1, f2) -> LONG_COMPARATOR.compare(f2.length(), f1.length());
            static final String DESCENDING_FILE_SIZE_TAG = "size";
        }

        static final class Mode {

            static final byte IDLE = 0;
            static final byte SELECT = 1;
            static final byte PASTE = 2;
            static final byte OPEN_FILE = 3;
        }

        void enterIdle() {
            activity.setViewVisibility(R.id.paste_operation, View.GONE);
            activity.setViewVisibility(R.id.select_operation, View.GONE);
            activity.setViewVisibility(R.id.select_bar, View.GONE);
            activity.currentSelectedFiles.clear();
            activity.directoryAdapter.clearSelection();
        }

        void enterSelect() {
            activity.setViewVisibility(R.id.paste_operation, View.GONE);
            activity.setViewVisibility(R.id.select_operation, View.VISIBLE);
            activity.setViewVisibility(R.id.select_bar, View.VISIBLE);
            activity.setViewVisibility(R.id.menu_list, View.GONE);
        }

        void enterPaste() {
            activity.setViewVisibility(R.id.select_operation, View.GONE);
            activity.setViewVisibility(R.id.select_bar, View.GONE);
            activity.setViewVisibility(R.id.paste_operation, View.VISIBLE);
        }

        void enterOpenFile() {
            // empty
        }

    AppState(MainActivity activity) {
        this.activity = activity;
            mode = Mode.IDLE;
        }

    public void changeTo(byte state) {
            mode = state;
            MainThread.run(() -> {
                switch (state) {
                    case Mode.SELECT -> enterSelect();
                    case Mode.PASTE -> enterPaste();
                    case Mode.OPEN_FILE -> enterOpenFile();
                    // case idle -> enterIdle();
                    default -> enterIdle();
                }
            });
        }
    }

}
