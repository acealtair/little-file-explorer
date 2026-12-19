package com.martinmimigames.simplefileexplorer;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.content.res.Configuration;
import android.os.Build;
import android.view.View;

import java.io.File;

import mg.utils.helper.MainThread;

final class AppState {
    private final MainActivity activity;

    int sortMode = Sort.NAME_UP;
    boolean foldersFirst = true;

    String filePath;
    File parent;
    int theme;
    byte mode;

        /** Themes, in the order the Settings button cycles through them. */
        static final class Theme {
            static final int BASIC_DARK = 0;
            static final int BASIC_LIGHT = 1;
            static final int HOLO = 2;
            static final int HOLO_WALLPAPER = 3;
            static final int MATERIAL_LIGHT = 4;
            static final int MATERIAL_DARK = 5;
            static final int SYSTEM = 6;
            static final int COUNT = 7;

            /** themes that need a newer Android are skipped on older ones */
            static boolean available(int theme) {
                switch (theme) {
                    case HOLO:
                    case HOLO_WALLPAPER:
                        return Build.VERSION.SDK_INT >= 11;
                    case MATERIAL_LIGHT:
                    case MATERIAL_DARK:
                        return Build.VERSION.SDK_INT >= 21;
                    default:
                        return theme >= 0 && theme < COUNT;
                }
            }

            static int next(int theme) {
                int candidate = theme;
                do {
                    candidate = (candidate + 1) % COUNT;
                } while (!available(candidate));
                return candidate;
            }

            static String label(int theme) {
                switch (theme) {
                    case BASIC_LIGHT: return "Basic Light";
                    case HOLO: return "Holo";
                    case HOLO_WALLPAPER: return "Holo Wallpaper";
                    case MATERIAL_LIGHT: return "Material Light";
                    case MATERIAL_DARK: return "Material Dark";
                    case SYSTEM: return "System Default";
                    default: return "Basic Dark";
                }
            }
        }

        /** sort modes in the order the menu cycles through them; up = ascending (A-Z, small first, old first) */
        static final class Sort {
            static final int DATE_UP = 0;
            static final int DATE_DOWN = 1;
            static final int NAME_UP = 2;
            static final int NAME_DOWN = 3;
            static final int SIZE_UP = 4;
            static final int SIZE_DOWN = 5;
            static final int COUNT = 6;

            static String name(int mode) {
                switch (mode / 2) {
                    case 0: return "Date";
                    case 1: return "Name";
                    default: return "Size";
                }
            }

            static String label(int mode) {
                final String arrow = (mode % 2 == 0) ? " \u2191" : " \u2193";
                switch (mode / 2) {
                    case 0: return "Date" + arrow;
                    case 1: return "Name" + arrow;
                    default: return "Size" + arrow;
                }
            }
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
