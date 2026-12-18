package com.martinmimigames.simplefileexplorer;

import android.app.Dialog;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.view.animation.TranslateAnimation;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;

/** Manages tabs and the tab sidebar, including its swipe gestures. */
final class TabController {
    private final MainActivity activity;
    private final ArrayList<Tab> tabs = new ArrayList<>();
    private int currentTab;
    private boolean sidebarOpen;
    private float touchDownX;
    private float touchDownY;

    private static final class Tab {
        String path = "";
        String name;
        ArrayList<String> history = new ArrayList<>();
    }

    TabController(MainActivity activity) {
        this.activity = activity;
    }

    private static final class Tab {
        /** folder shown by this tab, empty for the home page */
        String path = "";
        /** user chosen name, null to use the folder name */
        String name;
        ArrayList<String> history = new ArrayList<>();
    }

    private final ArrayList<Tab> tabs = new ArrayList<>();
    private int currentTab;
    private boolean sidebarOpen;
    boolean isSidebarOpen() { return sidebarOpen; }
    String currentPath() { return tabs.get(currentTab).path; }
    private float touchDownX;
    private float touchDownY;

    void loadTabs(android.content.SharedPreferences save) {
        tabs.clear();
        try {
            final String json = save.getString(Preferences.TABS_KEY, null);
            if (json != null) {
                final JSONArray array = new JSONArray(json);
                for (int i = 0; i < array.length(); i++) {
                    final JSONObject o = array.getJSONObject(i);
                    final Tab tab = new Tab();
                    tab.path = o.optString("p", "");
                    tab.name = o.has("n") ? o.getString("n") : null;
                    tabs.add(tab);
                }
            }
        } catch (Exception ignored) {
        }
        if (tabs.isEmpty()) {
            final Tab tab = new Tab();
            final String old = save.getString(Preferences.FILE_PATH_KEY, null);
            tab.path = old == null ? "" : old;
            tabs.add(tab);
        }
        currentTab = Math.max(0, Math.min(save.getInt(Preferences.TAB_INDEX_KEY, 0), tabs.size() - 1));
        activity.history = tabs.get(currentTab).history;
    }

    /** copies where the user currently is into the active tab */
    private void syncCurrentTab() {
        final Tab tab = tabs.get(currentTab);
        tab.path = activity.currentState.filePath == null ? "" : currentState.filePath;
        tab.history = activity.history;
    }

    void putTabs(android.content.SharedPreferences.Editor editor) {
        syncCurrentTab();
        try {
            final JSONArray array = new JSONArray();
            for (final Tab tab : tabs) {
                final JSONObject o = new JSONObject();
                o.put("p", tab.path);
                if (tab.name != null) o.put("n", tab.name);
                array.put(o);
            }
            editor.putString(Preferences.TABS_KEY, array.toString());
            editor.putInt(Preferences.TAB_INDEX_KEY, currentTab);
        } catch (Exception ignored) {
        }
    }

    private void persistTabs() {
        final var editor = activity.preferences.getSharedPreferences().edit();
        putTabs(editor);
        editor.commit();
    }

    private String tabTitle(final Tab tab, final boolean isCurrent) {
        if (tab.name != null) return tab.name;
        final String path = isCurrent ? currentState.filePath : tab.path;
        if (path == null || path.isEmpty()) return "Home";
        final String name = new File(path).getName();
        return name.isEmpty() ? path : name;
    }

    /** shows the tab at index, without saving the one we are leaving */
    private void openTab(final int index) {
        currentTab = index;
        activity.setSettingsVisible(false);
        final Tab tab = tabs.get(index);
        activity.history = tab.history;
        currentState.changeTo(AppState.Mode.IDLE);
        ((TextView) activity.findViewById(R.id.filter)).setText("");
        final boolean usable = !tab.path.isEmpty() && new File(tab.path).isDirectory();
        currentState.filePath = usable ? tab.path : null;
        if (usable && activity.checkPermission()) activity.listItem(new File(tab.path), false);
        else activity.showHome(false);
        persistTabs();
    }

    private void switchTab(final int index) {
        if (index != currentTab) {
            syncCurrentTab();
            openTab(index);
        }
        setSidebarVisible(false);
    }

    private void addTab() {
        syncCurrentTab();
        tabs.add(new Tab());
        openTab(tabs.size() - 1);
        setSidebarVisible(false);
    }

    private void closeTab(final int index) {
        syncCurrentTab();
        if (tabs.size() == 1) {
            // the last tab is never removed, it just goes back to home
            final Tab tab = tabs.get(0);
            tab.path = "";
            tab.name = null;
            tab.activity.history.clear();
            openTab(0);
        } else {
            final boolean wasCurrent = index == currentTab;
            tabs.remove(index);
            if (index < currentTab) currentTab--;
            if (wasCurrent) {
                openTab(Math.min(index, tabs.size() - 1));
            } else {
                persistTabs();
            }
        }
        buildTabList();
    }

    private void showTabRenameDialog(final int index) {
        final Tab tab = tabs.get(index);
        final Dialog dialog = new Dialog(activity, activity.getCurrentDialogTheme());
        dialog.setTitle("Rename tab");
        final LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(activity.dp(12), dp(8), dp(12), dp(8));
        final EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setText(tabTitle(tab, index == currentTab));
        input.selectAll();
        input.setHint("empty = folder name");
        box.addView(input, new LinearLayout.LayoutParams(dp(260), LinearLayout.LayoutParams.WRAP_CONTENT));
        final Button ok = new Button(activity);
        ok.setText("OK");
        ok.setOnClickListener(v -> {
            final String name = input.getText().toString().trim();
            tab.name = name.isEmpty() ? null : name;
            dialog.dismiss();
            persistTabs();
            buildTabList();
        });
        box.addView(ok, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        dialog.setContentView(box);
        dialog.show();
    }

    private void buildTabList() {
        final LinearLayout list = findViewById(R.id.tab_list);
        list.removeAllViews();
        final int fg = activity.foregroundColor();
        for (int i = 0; i < tabs.size(); i++) {
            final int index = i;
            final Tab tab = tabs.get(i);

            final LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            if (i == currentTab) row.setBackgroundColor(0x4400A4C9);

            final TextView name = new TextView(activity);
            name.setText(tabTitle(tab, i == currentTab));
            name.setTextSize(16);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setPadding(dp(16), dp(14), dp(8), dp(14));
            name.setOnClickListener(v -> switchTab(index));
            name.setOnLongClickListener(v -> {
                showTabRenameDialog(index);
                return true;
            });
            row.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            if (tabs.size() > 1) {
                final ImageView close = new ImageView(activity);
                close.setImageDrawable(new IconDrawable(IconDrawable.CLOSE, fg));
                close.setScaleType(ImageView.ScaleType.FIT_CENTER);
                close.setPadding(dp(14), dp(14), dp(14), dp(14));
                close.setOnClickListener(v -> closeTab(index));
                row.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
            } else {
                // keep the row the same height as rows that have an X
                name.setMinimumHeight(dp(48));
                name.setGravity(Gravity.CENTER_VERTICAL);
            }

            list.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            list.addView(makeDivider());
        }

        final TextView add = new TextView(this);
        add.setText("New Tab +");
        add.setTextSize(16);
        add.setGravity(Gravity.CENTER);
        add.setPadding(dp(16), dp(14), dp(16), dp(14));
        add.setOnClickListener(v -> addTab());
        list.addView(add, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    private View makeDivider() {
        final View line = new View(this);
        line.setBackgroundColor(0x33808080);
        line.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
        return line;
    }

    void setSettingsVisible(final boolean visible) {
        findViewById(R.id.settings_screen).setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) findViewById(R.id.menu_list).setVisibility(View.GONE);
    }

    void setSidebarVisible(final boolean visible) {
        if (visible == sidebarOpen) return;
        sidebarOpen = visible;
        final View sidebar = findViewById(R.id.sidebar);
        final View scrim = findViewById(R.id.sidebar_scrim);
        final Animation slide = new TranslateAnimation(
                Animation.RELATIVE_TO_SELF, visible ? -1f : 0f, Animation.RELATIVE_TO_SELF, visible ? 0f : -1f,
                Animation.RELATIVE_TO_SELF, 0f, Animation.RELATIVE_TO_SELF, 0f);
        final Animation fade = new AlphaAnimation(visible ? 0f : 1f, visible ? 1f : 0f);
        slide.setDuration(180);
        fade.setDuration(180);
        if (visible) {
            buildTabList();
            sidebar.setVisibility(View.VISIBLE);
            scrim.setVisibility(View.VISIBLE);
        } else {
            slide.setAnimationListener(new Animation.AnimationListener() {
                @Override
                public void onAnimationStart(Animation animation) {
                }

                @Override
                public void onAnimationEnd(Animation animation) {
                    if (!sidebarOpen) {
                        sidebar.setVisibility(View.GONE);
                        scrim.setVisibility(View.GONE);
                    }
                }

                @Override
                public void onAnimationRepeat(Animation animation) {
                }
            });
        }
        sidebar.startAnimation(slide);
        scrim.startAnimation(fade);
    }

    /** swipe right near the left side opens the sidebar, swipe left closes it */
    boolean handleTouchEvent(final MotionEvent ev) {
        switch (ev.getAction()) {
            case MotionEvent.ACTION_DOWN -> {
                touchDownX = ev.getRawX();
                touchDownY = ev.getRawY();
            }
            case MotionEvent.ACTION_UP -> {
                final float dx = ev.getRawX() - touchDownX;
                final float dy = ev.getRawY() - touchDownY;
                if (Math.abs(dx) > activity.dp(70) && Math.abs(dx) > 2 * Math.abs(dy)) {
                    if (dx < 0 && sidebarOpen) {
                        setSidebarVisible(false);
                    } else if (dx > 0 && !sidebarOpen && touchDownX < activity.width * 0.35f && !startedOnPathBar()) {
                        setSidebarVisible(true);
                    }
                }
            }
            default -> {
            }
        }
        return false;
    }

    /** the path bar scrolls sideways itself, so swipes starting there must not open the sidebar */
    private boolean startedOnPathBar() {
        final View bar = findViewById(R.id.path_bar);
        final int[] pos = new int[2];
        bar.getLocationOnScreen(pos);
        return touchDownY >= pos[1] && touchDownY <= pos[1] + bar.getHeight();
    }


}
