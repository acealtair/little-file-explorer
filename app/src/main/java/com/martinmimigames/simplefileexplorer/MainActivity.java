package com.martinmimigames.simplefileexplorer;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.StatFs;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.view.View;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.view.animation.TranslateAnimation;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import com.martinmimigames.simplefileexplorer.layout.DeleteConfirmationDialogContainer;
import com.martinmimigames.simplefileexplorer.layout.DetailsDialogContainer;
import com.martinmimigames.simplefileexplorer.layout.OpenListDialogContainer;
import com.martinmimigames.simplefileexplorer.view.IconDrawable;
import com.martinmimigames.simplefileexplorer.view.ItemView;
import mg.utils.clipboard.v1.ClipBoard;
import mg.utils.helper.MainThread;
import mg.utils.notify.ToastHelper;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static android.Manifest.permission.READ_EXTERNAL_STORAGE;
import static android.Manifest.permission.WRITE_EXTERNAL_STORAGE;

public class MainActivity extends Activity {
    static final int ONGOING_OPERATION_ID = Integer.MAX_VALUE;
    private static final int HIGHLIGHT_COLOR = 0xFF00A4C9;
    private final ShortTabOnButton shortTabOnButton;
    private final LongPressOnButton longPressOnButton;
    final ArrayList<File> currentSelectedFiles;
    final ExecutorService executor;
    final FileOpener fopen;
    final AppState currentState;

    boolean allowHiddenFileDisplay;
    int hasOperations;
    private ListView mainListView;
    TextView directoryStatus;
    TextView operationStatus;
    DirectoryAdapter directoryAdapter;
    int activeRenderRequest;
    int width;
    private boolean isCutElseCopy;
    private PermissionManager permissionManager;
    final Preferences preferences;
    final FileIconProvider iconProvider;
    final DialogManager dialogs;
    private final SelectionManager selectionManager;
    private final HomePageController homePage;
    private final TabController tabController;
    private ConcurrentManager concurrentManager;
    final AtomicInteger directoryRequestId = new AtomicInteger();
    final DirectoryController directoryController;

    public MainActivity() {
        concurrentManager = new ConcurrentManager();
        shortTabOnButton = new ShortTabOnButton();
        longPressOnButton = new LongPressOnButton();
        currentSelectedFiles = new ArrayList<>(3);
        executor = Executors.newCachedThreadPool();
        fopen = new FileOpener(this);
        currentState = new AppState(this);

        preferences = new Preferences();
        iconProvider = new FileIconProvider(this);
        dialogs = new DialogManager(this);
        selectionManager = new SelectionManager(this);
        homePage = new HomePageController(this);
        directoryController = new DirectoryController(this);
        tabController = new TabController(this);

        hasOperations = 0;
    }

    // For easier concurrent processes cancelling
    // no need for custom implementation
    private static final class ConcurrentManager {
        FutureTask<Boolean> listFiles;
        FutureTask<Void> listFilesAwaitTermination;
        Future<?> md5Calculator;
    }

    private void setupUI() {
        setupIcons();
        setupTopBar();
        setupMenu();
        setupSelectMenu();
        setupSingleSelectMenu();
        setupPasteMenu();
        dialogs.setup();
    }

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (savedInstanceState != null) {
            currentState.filePath = savedInstanceState.getString(Preferences.FILE_PATH_KEY);
        }

        preferences.onCreate(this);

        var save = preferences.getSharedPreferences();
        allowHiddenFileDisplay = save.getBoolean(Preferences.TOGGLE_HIDDEN_KEY, false);
        currentState.sortMode = save.getInt(Preferences.SORT_MODE_KEY, AppState.Sort.NAME_UP);
        if (currentState.sortMode < 0 || currentState.sortMode >= AppState.Sort.COUNT)
            currentState.sortMode = AppState.Sort.NAME_UP;
        currentState.foldersFirst = save.getBoolean(Preferences.FOLDERS_FIRST_KEY, true);
        recentsDays = save.getInt(Preferences.RECENTS_DAYS_KEY, DEFAULT_RECENTS_DAYS);
        currentState.theme = save.getInt(Preferences.THEME_KEY, (Build.VERSION.SDK_INT >= Build.VERSION_CODES.FROYO) ? AppState.Theme.SYSTEM_THEME : AppState.Theme.DARK_THEME);

        loadTabs(save);
        loadBookmarks(save);
        final String startPath = tabController.currentPath();
        currentState.filePath = startPath.isEmpty() ? null : startPath;

        setTheme(getCurrentTheme());

        setContentView(R.layout.activity_main);

        permissionManager = new PermissionManager(this);

        Intent intent = getIntent();
        switch (intent.getAction()) {
            case Intent.ACTION_OPEN_DOCUMENT, Intent.ACTION_GET_CONTENT -> {
                fopen.isRequestDocument = true;
                setResult(RESULT_CANCELED);
            }
            default -> fopen.isRequestDocument = false;
        }

        mainListView = findViewById(R.id.list);
        directoryStatus = findViewById(R.id.directory_status);
        operationStatus = findViewById(R.id.operation_status);
        operationStatus.setId(ONGOING_OPERATION_ID);
        directoryAdapter = new DirectoryAdapter(this, shortTabOnButton, longPressOnButton,
                (file, count) -> iconProvider.pixelImage(file.isDirectory() ?
                        (count != null && count > 0 ? R.drawable.folder_full : R.drawable.folder_empty) : iconProvider.iconFor(file), 40).getDrawable());
        directoryAdapter.setBookmarks(new ArrayList<>(bookmarks));
        mainListView.setAdapter(directoryAdapter);
        ((com.martinmimigames.simplefileexplorer.view.PersistentScrollbar) findViewById(R.id.list_scrollbar)).attachTo(mainListView);
        mainListView.setDivider(null);
        mainListView.setCacheColorHint(Color.TRANSPARENT);
        mainListView.setItemsCanFocus(false);

        width = Resources.getSystem().getDisplayMetrics().widthPixels;
        setupUI();

        // default app state is idle state
        currentState.changeTo(AppState.Mode.IDLE);
    }

    private int getCurrentTheme() {
        int theme = currentState.theme;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.FROYO && currentState.theme == AppState.Theme.SYSTEM_THEME) {
            theme = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        }
        return (theme == AppState.Theme.LIGHT_THEME) ? R.style.app_theme_light : R.style.app_theme_default;
    }

    int getCurrentDialogTheme() {
        int theme = currentState.theme;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.FROYO && currentState.theme == AppState.Theme.SYSTEM_THEME) {
            theme = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        }
        return (theme == AppState.Theme.LIGHT_THEME) ? R.style.app_theme_dialog_light : R.style.app_theme_dialog;
    }

    @Override
    public void onSaveInstanceState(Bundle savedInstanceState) {
        super.onSaveInstanceState(savedInstanceState);
        savedInstanceState.putString(Preferences.FILE_PATH_KEY, currentState.filePath);
    }

    @Override
    protected void onStart() {
        super.onStart();

        executor.execute(() -> {
            if (currentState.filePath != null && (RECENTS_PATH.equals(currentState.filePath) || new File(currentState.filePath).exists())) {
                if (checkPermission())
                    listItem(currentState.filePath);
            } else {
                if (checkPermission()) showHome();
            }
        });
    }

    @Override
    protected void onStop() {
        super.onStop();
        currentState.changeTo(AppState.Mode.IDLE);

        var saveEditor = preferences.getSharedPreferences().edit();
        saveEditor.putBoolean(Preferences.TOGGLE_HIDDEN_KEY, allowHiddenFileDisplay);
        saveEditor.putString(Preferences.FILE_PATH_KEY, currentState.filePath);

        saveEditor.putInt(Preferences.SORT_MODE_KEY, currentState.sortMode);
        saveEditor.putBoolean(Preferences.FOLDERS_FIRST_KEY, currentState.foldersFirst);
        saveEditor.putInt(Preferences.RECENTS_DAYS_KEY, recentsDays);
        saveEditor.putInt(Preferences.THEME_KEY, currentState.theme);
        putTabs(saveEditor);
        putBookmarks(saveEditor);

        saveEditor.commit();
    }

    boolean checkPermission() {

        permissionManager.getPermission(READ_EXTERNAL_STORAGE, "Storage access is required", false);
        permissionManager.getPermission(WRITE_EXTERNAL_STORAGE, "Storage access is required", false);

        return permissionManager.havePermission(new String[]{READ_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE});
    }

    void listItem(String path) {
        listItem(new File(path));
    }

    /**
     * Directory listing is split into two phases:
     * 1. Filesystem enumeration and sorting run on the executor.
     * 2. The complete result is attached to the view hierarchy in one UI task.
     *
     * A monotonically increasing request id prevents a slow, older scan from
     * replacing a newer directory after the user navigates quickly.
     */
    private void updateDirectoryView(final File folder, final int requestId) {
        directoryController.updateDirectoryView(folder, requestId);
    }

    void listItem(final File folder) {
        listItem(folder, true);
    }

    ArrayList<String> history = new ArrayList<>();

    void pushHistory(String newPath) {
        final String current = currentState.filePath == null ? "" : currentState.filePath;
        if (current.equals(newPath)) return;
        synchronized (history) {
            history.add(current);
            if (history.size() > 100) history.remove(0);
        }
    }

    /** goes back to the previously visited location; false if there is none */
    private boolean goBack() {
        final String target;
        synchronized (history) {
            if (history.isEmpty()) return false;
            target = history.remove(history.size() - 1);
        }
        if (target.isEmpty()) showHome(false);
        else listItem(new File(target), false);
        return true;
    }

    void listItem(final File folder, final boolean record) {
        if (RECENTS_PATH.equals(folder.getPath())) {
            showRecents(record);
            return;
        }
        if (record) pushHistory(folder.getPath());
        final boolean pathChanged = !folder.getPath().equals(currentState.filePath);
        final int requestId = directoryRequestId.incrementAndGet();
        currentState.parent = folder.getParentFile();
        currentState.filePath = folder.getPath();

        runOnUiThread(() -> {
            if (requestId != directoryRequestId.get() || isFinishing()) return;
            if (pathChanged) ((TextView) findViewById(R.id.filter)).setText("");
            // Clear immediately. The list stays blank while the background scan runs.
            findViewById(R.id.home_scroll).setVisibility(View.GONE);
            findViewById(R.id.list_scroll).setVisibility(View.VISIBLE);
            findViewById(R.id.path_bar).setVisibility(View.VISIBLE);
            applyFolderChrome();
            findViewById(R.id.search_button).setVisibility(View.VISIBLE);
            directoryAdapter.setEntries(new ArrayList<>());
            directoryStatus.setText("");
            directoryStatus.setVisibility(View.GONE);
            final String shownName = folder.getName().isEmpty() ? folder.getPath() : folder.getName();
            ((TextView) findViewById(R.id.title)).setText(shownName);
            buildPathBar(folder.getPath());
        });

        executor.execute(() -> updateDirectoryView(folder, requestId));
    }

    // Directory access and filtering are owned by DirectoryController.
    boolean folderAccessible(final File folder) {
        return directoryController.folderAccessible(folder);
    }

    private void filter() {
        directoryController.filter();
    }

    // ------------------------------------------------------------ recents

    /** pseudo path used for the Recents list, so tabs, history and refresh treat it like a location */
    static final String RECENTS_PATH = "@recents";
    static final int DEFAULT_RECENTS_DAYS = 7;
    /** files added within this many days show in Recents (will become a setting) */
    int recentsDays = DEFAULT_RECENTS_DAYS;

    private void showRecents(final boolean record) {
        if (record) pushHistory(RECENTS_PATH);
        final int requestId = directoryRequestId.incrementAndGet();
        currentState.filePath = RECENTS_PATH;
        currentState.parent = null;

        runOnUiThread(() -> {
            if (requestId != directoryRequestId.get() || isFinishing()) return;
            ((TextView) findViewById(R.id.filter)).setText("");
            findViewById(R.id.home_scroll).setVisibility(View.GONE);
            findViewById(R.id.list_scroll).setVisibility(View.VISIBLE);
            findViewById(R.id.path_bar).setVisibility(View.VISIBLE);
            findViewById(R.id.path_edit_button).setVisibility(View.INVISIBLE);
            findViewById(R.id.menu_button).setVisibility(View.INVISIBLE);
            setMenuSlot(false);
            directoryAdapter.setDimHidden(false);
            findViewById(R.id.search_button).setVisibility(View.VISIBLE);
            directoryAdapter.setEntries(new ArrayList<>());
            directoryStatus.setText("");
            directoryStatus.setVisibility(View.GONE);
            ((TextView) findViewById(R.id.title)).setText("Recents");
            buildPathBar(RECENTS_PATH);
        });

        executor.execute(() -> {
            // Recents always includes hidden files
            final ArrayList<File> found = RecentsScanner.scan(this, recentsDays, true);
            runOnUiThread(() -> {
                if (requestId != directoryRequestId.get() || isFinishing()) return;
                activeRenderRequest = requestId;
                directoryAdapter.setEntries(found);
                directoryAdapter.setFilter(((TextView) findViewById(R.id.filter)).getText().toString());
                if (found.isEmpty()) {
                    directoryStatus.setText("No new files in the last " + recentsDays + (recentsDays == 1 ? " day" : " days"));
                    directoryStatus.setTextSize(16);
                    directoryStatus.setVisibility(View.VISIBLE);
                }
            });
        });
    }

    // ------------------------------------------------------------ bookmarks

    final ArrayList<String> bookmarks = new ArrayList<>();

    private void loadBookmarks(android.content.SharedPreferences save) {
        bookmarks.clear();
        try {
            final String json = save.getString(Preferences.BOOKMARKS_KEY, null);
            if (json != null) {
                final JSONArray array = new JSONArray(json);
                for (int i = 0; i < array.length(); i++) bookmarks.add(array.getString(i));
            }
        } catch (Exception ignored) {
        }
    }

    private void putBookmarks(android.content.SharedPreferences.Editor editor) {
        final JSONArray array = new JSONArray();
        for (final String path : bookmarks) array.put(path);
        editor.putString(Preferences.BOOKMARKS_KEY, array.toString());
    }

    void toggleBookmark(final File file) {
        final String path = file.getPath();
        if (!bookmarks.remove(path)) bookmarks.add(path);
        final var editor = preferences.getSharedPreferences().edit();
        putBookmarks(editor);
        editor.commit();
        directoryAdapter.setBookmarks(new ArrayList<>(bookmarks));
        final View home = findViewById(R.id.home_scroll);
        if (home != null && home.getVisibility() == View.VISIBLE) homePage.build();
    }

    @Override
    public void onBackPressed() {
        if (tabController.isSidebarOpen()) {
            setSidebarVisible(false);
            return;
        }
        if (findViewById(R.id.settings_screen).getVisibility() == View.VISIBLE) {
            setSettingsVisible(false);
            return;
        }
        if (findViewById(R.id.select_bar).getVisibility() == View.VISIBLE) {
            currentState.changeTo(AppState.Mode.IDLE);
            return;
        }
        if (!goBack())
            super.onBackPressed();
    }

    int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    // Tab state and sidebar UI are owned by TabController.
    private void loadTabs(android.content.SharedPreferences save) {
        tabController.loadTabs(save);
    }

    private void putTabs(android.content.SharedPreferences.Editor editor) {
        tabController.putTabs(editor);
    }

    private void setSettingsVisible(final boolean visible) {
        tabController.setSettingsVisible(visible);
    }

    private void setSidebarVisible(final boolean visible) {
        tabController.setSidebarVisible(visible);
    }

    @Override
    public boolean dispatchTouchEvent(final MotionEvent ev) {
        final int touch = tabController.handleTouchEvent(ev);
        if (touch == TabController.TOUCH_DRAG_START) {
            // the drawer took over this gesture: cancel whatever view was under the finger
            final MotionEvent cancel = MotionEvent.obtain(ev);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
            return true;
        }
        if (touch == TabController.TOUCH_DRAG) return true;
        return super.dispatchTouchEvent(ev);
    }

    /** shows the home page: a grid of shortcuts to storages and common folders */
    private void showHome() {
        showHome(true);
    }

    void showHome(boolean record) {
        if (record) pushHistory("");
        directoryRequestId.incrementAndGet();
        runOnUiThread(() -> {
            currentState.changeTo(AppState.Mode.IDLE);
            currentState.filePath = null;
            currentState.parent = null;
            ((TextView) findViewById(R.id.title)).setText("Files");
            findViewById(R.id.path_bar).setVisibility(View.GONE);
            setMenuSlot(true);
            findViewById(R.id.menu_button).setVisibility(View.VISIBLE);
            findViewById(R.id.search_button).setVisibility(View.INVISIBLE);
            closeSearch();
            directoryAdapter.setDimHidden(true);
            buildPathBar(null);
            homePage.build();
            findViewById(R.id.list_scroll).setVisibility(View.GONE);
            findViewById(R.id.home_scroll).setVisibility(View.VISIBLE);
        });
    }

    /**
     * Selects every item between the last two selected ones (in list order).
     */
    private void selectBetweenLastTwo() {
        final int count = currentSelectedFiles.size();
        if (count < 2) {
            ToastHelper.showShort(this, "Select two items first");
            return;
        }
        final File first = currentSelectedFiles.get(count - 2);
        final File second = currentSelectedFiles.get(count - 1);
        int from = -1, to = -1;
        for (int i = 0; i < directoryAdapter.getCount(); i++) {
            File item = directoryAdapter.getFile(i);
            if (item.equals(first)) from = i;
            if (item.equals(second)) to = i;
        }
        if (from < 0 || to < 0) return;
        for (int i = Math.min(from, to) + 1; i < Math.max(from, to); i++) {
            File item = directoryAdapter.getFile(i);
            if (!currentSelectedFiles.contains(item)) selectionManager.selectFiles(item);
        }
    }

    int foregroundColor() {
        final TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(R.attr.foreground, tv, true)
                && tv.type >= TypedValue.TYPE_FIRST_COLOR_INT && tv.type <= TypedValue.TYPE_LAST_COLOR_INT)
            return tv.data;
        return 0xFFEDEDED;
    }

    private void setIcon(int id, int type, int color) {
        ((ImageView) findViewById(id)).setImageDrawable(new IconDrawable(type, color));
    }

    private void setupIcons() {
        final int c = foregroundColor();
        setIcon(R.id.sidebar_button, IconDrawable.MENU, c);
        setIcon(R.id.search_button, IconDrawable.SEARCH, c);
        setIcon(R.id.menu_button, IconDrawable.MORE, c);
        setIcon(R.id.settings_back, IconDrawable.ARROW_BACK, c);
        setIcon(R.id.select_cancel, IconDrawable.CLOSE, c);
        setIcon(R.id.select_all, IconDrawable.SELECT_ALL, c);
        setIcon(R.id.select_range, IconDrawable.RANGE, c);
        setIcon(R.id.icon_copy, IconDrawable.COPY, c);
        setIcon(R.id.icon_move, IconDrawable.MOVE, c);
        setIcon(R.id.icon_rename, IconDrawable.RENAME, c);
        setIcon(R.id.icon_delete, IconDrawable.DELETE, c);
        setIcon(R.id.icon_more, IconDrawable.MORE, c);
        setIcon(R.id.path_edit_button, IconDrawable.RENAME, c);
        setIcon(R.id.icon_paste, IconDrawable.PASTE, c);
        setIcon(R.id.icon_cancel, IconDrawable.CLOSE, c);
    }

    /** named starting points for the path bar: every storage and every bookmarked folder */
    private ArrayList<String[]> pathAnchors() {
        final ArrayList<String[]> anchors = new ArrayList<>();
        final File[] storages = FileOperation.getAllStorages(this);
        for (int i = 0; i < storages.length; i++) {
            final String name = i == 0 ? "Main Storage" : (i == 1 ? "SD Card" : storages[i].getName());
            anchors.add(new String[]{trimSlash(storages[i].getAbsolutePath()), name});
        }
        for (final String bookmark : bookmarks) {
            if (bookmark == null || bookmark.length() == 0) continue;
            final String clean = trimSlash(bookmark);
            String name = new File(clean).getName();
            if (name.length() == 0) name = clean;
            anchors.add(new String[]{clean, name});
        }
        return anchors;
    }

    private static String trimSlash(String path) {
        while (path.length() > 1 && path.endsWith("/")) path = path.substring(0, path.length() - 1);
        return path;
    }

    private void addPathSeparator(final LinearLayout bar) {
        final TextView separator = new TextView(this);
        separator.setText(" > ");
        separator.setTextColor(0xFF9E9E9E);
        bar.addView(separator);
    }

    /** Home > Main Storage > folder, where the named start is the deepest storage or bookmark holding the path */
    void buildPathBar(String path) {
        final LinearLayout bar = findViewById(R.id.path_segments);
        bar.removeAllViews();
        final View home = makePathPart("Home");
        home.setOnClickListener(v -> showHome());
        bar.addView(home);

        if (RECENTS_PATH.equals(path)) {
            addPathSeparator(bar);
            bar.addView(makePathPart("Recents"));
        } else if (path != null) {
            String anchorPath = "";
            String anchorName = null;
            for (final String[] anchor : pathAnchors()) {
                if ((path.equals(anchor[0]) || path.startsWith(anchor[0] + "/"))
                        && anchor[0].length() > anchorPath.length()) {
                    anchorPath = anchor[0];
                    anchorName = anchor[1];
                }
            }
            final StringBuilder prefix = new StringBuilder();
            String remaining = path;
            if (anchorName != null) {
                final String target = anchorPath;
                addPathSeparator(bar);
                final View anchorView = makePathPart(anchorName);
                anchorView.setOnClickListener(v -> listItem(new File(target)));
                bar.addView(anchorView);
                prefix.append(anchorPath);
                remaining = path.substring(anchorPath.length());
            }
            for (final String part : remaining.split("/")) {
                if (part.isEmpty()) continue;
                prefix.append('/').append(part);
                final String target = prefix.toString();
                addPathSeparator(bar);
                final View segment = makePathPart(part);
                segment.setOnClickListener(v -> listItem(new File(target)));
                bar.addView(segment);
            }
        }
        final View scroll = findViewById(R.id.path_scroll);
        scroll.post(() -> ((HorizontalScrollView) scroll).fullScroll(View.FOCUS_RIGHT));
    }

    /** header state for a real folder: menu button back in place, path editing available, hidden icons dimmed */
    void applyFolderChrome() {
        setMenuSlot(true);
        findViewById(R.id.menu_button).setVisibility(View.VISIBLE);
        findViewById(R.id.path_edit_button).setVisibility(View.VISIBLE);
        directoryAdapter.setDimHidden(true);
    }

    /** Recents has no menu, so the search button slides into the menu button's place */
    private void setMenuSlot(final boolean present) {
        final View menu = findViewById(R.id.menu_button);
        final ViewGroup.LayoutParams params = menu.getLayoutParams();
        params.width = present ? dp(48) : 0;
        menu.setLayoutParams(params);
    }

    /** the selected files in the order the list shows them, so numbering follows the current sorting */
    ArrayList<File> orderedSelection() {
        final java.util.HashSet<String> picked = new java.util.HashSet<>();
        for (final File file : currentSelectedFiles) picked.add(file.getPath());
        final ArrayList<File> ordered = new ArrayList<>();
        for (int i = 0; i < directoryAdapter.getCount(); i++) {
            final File file = directoryAdapter.getFile(i);
            if (picked.remove(file.getPath())) ordered.add(file);
        }
        for (final File file : currentSelectedFiles) if (picked.contains(file.getPath())) ordered.add(file);
        return ordered;
    }

    /** bookmarks or un-bookmarks every file in one go */
    void setBookmarked(final java.util.List<File> files, final boolean on) {
        for (final File file : files) {
            if (on) {
                if (!bookmarks.contains(file.getPath())) bookmarks.add(file.getPath());
            } else {
                bookmarks.remove(file.getPath());
            }
        }
        final var editor = preferences.getSharedPreferences().edit();
        putBookmarks(editor);
        editor.commit();
        directoryAdapter.setBookmarks(new ArrayList<>(bookmarks));
        final View home = findViewById(R.id.home_scroll);
        if (home != null && home.getVisibility() == View.VISIBLE) homePage.build();
    }

    void fadeIn(final View view) {
        final AlphaAnimation fade = new AlphaAnimation(0f, 1f);
        fade.setDuration(140);
        view.startAnimation(fade);
    }

    /** search box goes back to the title; the button becomes a magnifier again */
    private void closeSearch() {
        final EditText filterBox = findViewById(R.id.filter);
        filterBox.setText("");
        filterBox.setVisibility(View.GONE);
        findViewById(R.id.title).setVisibility(View.VISIBLE);
        setIcon(R.id.search_button, IconDrawable.SEARCH, foregroundColor());
    }

    private TextView makePathPart(String text) {
        final TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(14);
        tv.setPadding(dp(4), dp(8), dp(4), dp(8));
        tv.setClickable(true);
        return tv;
    }

    private interface BoolAction {
        void run(boolean value);
    }

    private void refreshList() {
        if (currentState.filePath != null) listItem(currentState.filePath);
    }

    private TextView menuRow(final String text, final Runnable action) {
        final TextView item = new TextView(this);
        item.setText(text);
        item.setTextSize(17);
        item.setPadding(dp(20), dp(14), dp(20), dp(14));
        item.setOnClickListener(v -> action.run());
        return item;
    }

    private View toggleRow(final String text, final boolean checked, final BoolAction action) {
        final LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(dp(20), dp(6), dp(14), dp(6));
        final TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(17);
        row.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        final CheckBox box = new CheckBox(this);
        box.setChecked(checked);
        box.setClickable(false);
        box.setFocusable(false);
        row.addView(box);
        row.setClickable(true);
        row.setOnClickListener(v -> {
            box.toggle();
            action.run(box.isChecked());
        });
        return row;
    }

    /** the list menu: a small dialog in the same style as the selection's More menu */
    private void showListMenu() {
        final Dialog dialog = new Dialog(this, getCurrentDialogTheme());
        dialog.setTitle("Menu");
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final LinearLayout.LayoutParams full = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);

        box.addView(menuRow("New Folder", () -> {
            dialog.dismiss();
            dialogs.createDirectoryDialog.show();
        }), full);
        box.addView(menuRow("New Item", () -> {
            dialog.dismiss();
            dialogs.createItemDialog.show();
        }), full);
        box.addView(new View(this), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(8)));
        box.addView(toggleRow("Show Hidden", allowHiddenFileDisplay, value -> {
            allowHiddenFileDisplay = value;
            refreshList();
        }), full);
        box.addView(toggleRow("Folders first", currentState.foldersFirst, value -> {
            currentState.foldersFirst = value;
            refreshList();
        }), full);
        // each tap moves to the next sort mode: date up/down, name up/down, size up/down
        final TextView sorter = menuRow("Sort by " + AppState.Sort.label(currentState.sortMode), null);
        sorter.setOnClickListener(v -> {
            currentState.sortMode = (currentState.sortMode + 1) % AppState.Sort.COUNT;
            sorter.setText("Sort by " + AppState.Sort.label(currentState.sortMode));
            refreshList();
        });
        box.addView(sorter, full);

        dialog.setContentView(box);
        dialog.show();
    }

    private void showMoreDialog() {
        final ArrayList<String> labels = new ArrayList<>();
        final ArrayList<Runnable> actions = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.DONUT) {
            labels.add("Share");
            actions.add(() -> {
                fopen.share(getSelectedFiles());
                currentState.changeTo(AppState.Mode.IDLE);
            });
        }
        // bookmark all or remove all, but only when the selection agrees (all marked or none marked)
        int marked = 0;
        for (final File file : currentSelectedFiles) if (bookmarks.contains(file.getPath())) marked++;
        final int selectedCount = currentSelectedFiles.size();
        if (selectedCount > 0 && (marked == 0 || marked == selectedCount)) {
            final boolean remove = marked > 0;
            labels.add(selectedCount == 1 ? (remove ? "Remove bookmark" : "Bookmark")
                    : (remove ? "Remove bookmarks" : "Bookmark all"));
            final ArrayList<File> chosen = new ArrayList<>(currentSelectedFiles);
            actions.add(() -> {
                setBookmarked(chosen, !remove);
                currentState.changeTo(AppState.Mode.IDLE);
            });
        }
        if (selectedCount == 1) {
            labels.add("Copy path");
            actions.add(this::copyFilePath);
        }
        labels.add("Invert selection");
        actions.add(selectionManager::invertSelection);

        final Dialog dialog = new Dialog(this, getCurrentDialogTheme());
        dialog.setTitle("More");
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < labels.size(); i++) {
            final Runnable action = actions.get(i);
            final TextView item = new TextView(this);
            item.setText(labels.get(i));
            item.setTextSize(17);
            item.setPadding(dp(20), dp(14), dp(20), dp(14));
            item.setOnClickListener(v -> {
                dialog.dismiss();
                action.run();
            });
            box.addView(item, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        dialog.setContentView(box);
        dialog.show();
    }

    private void setupTopBar() {
        findViewById(R.id.sidebar_button).setOnClickListener(v -> setSidebarVisible(!tabController.isSidebarOpen()));
        findViewById(R.id.sidebar_scrim).setOnClickListener(v -> setSidebarVisible(false));

        findViewById(R.id.settings_back).setOnClickListener(v -> setSettingsVisible(false));
        findViewById(R.id.menu_button).setOnClickListener(v -> {
            // on the home page this button opens settings
            if (currentState.filePath == null) {
                setSettingsVisible(true);
                return;
            }
            showListMenu();
        });

        findViewById(R.id.search_button).setOnClickListener(v -> {
            final EditText filterBox = findViewById(R.id.filter);
            if (filterBox.getVisibility() == View.VISIBLE) {
                closeSearch();
            } else {
                findViewById(R.id.title).setVisibility(View.GONE);
                filterBox.setVisibility(View.VISIBLE);
                fadeIn(filterBox);
                filterBox.requestFocus();
                setIcon(R.id.search_button, IconDrawable.CLOSE, foregroundColor());
            }
        });

        findViewById(R.id.path_edit_button).setOnClickListener(v -> {
            final EditText input = findViewById(R.id.path_input);
            if (input.getVisibility() == View.VISIBLE) {
                input.setVisibility(View.GONE);
                findViewById(R.id.path_scroll).setVisibility(View.VISIBLE);
            } else {
                input.setText(currentState.filePath == null ? "" : currentState.filePath);
                findViewById(R.id.path_scroll).setVisibility(View.GONE);
                input.setVisibility(View.VISIBLE);
                input.requestFocus();
            }
        });

        ((EditText) findViewById(R.id.path_input)).setOnEditorActionListener((tv, actionId, event) -> {
            final File target = new File(tv.getText().toString().trim());
            if (target.isDirectory() && folderAccessible(target)) {
                tv.setVisibility(View.GONE);
                findViewById(R.id.path_scroll).setVisibility(View.VISIBLE);
                listItem(target);
            } else {
                ToastHelper.showShort(this, "Not a folder");
            }
            return true;
        });

        ((EditText) findViewById(R.id.filter)).addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {

            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {

            }

            @Override
            public void afterTextChanged(Editable s) {
                filter();
            }
        });
    }

    @SuppressLint("SetTextI18n")
    private void setupMenu() {
        ((TextView) findViewById(R.id.menu_toggle_theme)).setText("Theme: " + switch (currentState.theme) {
            case AppState.Theme.LIGHT_THEME -> "Light";
            case AppState.Theme.SYSTEM_THEME -> "System";
            default -> "Dark";
        });
        findViewById(R.id.menu_toggle_theme)
                .setOnClickListener(v -> {
                    currentState.theme = switch (currentState.theme) {
                        case AppState.Theme.LIGHT_THEME -> AppState.Theme.DARK_THEME;
                        case AppState.Theme.DARK_THEME ->
                                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.FROYO) ? AppState.Theme.SYSTEM_THEME : AppState.Theme.LIGHT_THEME;
                        default -> AppState.Theme.LIGHT_THEME;
                    };

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.HONEYCOMB) {
                        setTheme(currentState.theme == AppState.Theme.LIGHT_THEME ? R.style.app_theme_light : R.style.app_theme_default);
                        recreate();
                    } else {
                        ToastHelper.showShort(this, "relaunch app to apply");
                    }
                });
    }

    private void setupSingleSelectMenu() {
        findViewById(R.id.single_select_rename).setOnClickListener(v -> {
            final EditText box = dialogs.renameDialog.findViewById(R.id.new_name);
            dialogs.renameDialog.setTitle("Rename");
            if (currentSelectedFiles.size() == 1) {
                box.setHint(currentSelectedFiles.get(0).getName());
            } else {
                box.setHint("example.txt -> example_1.txt, example_2.txt ...");
            }
            box.setText("");
            dialogs.renameDialog.findViewById(R.id.rename_error).setVisibility(View.GONE);
            dialogs.renameDialog.show();
        });
    }

    private void setupSelectMenu() {
        findViewById(R.id.select_cut).setOnClickListener(v -> {
            isCutElseCopy = true;
            currentState.changeTo(AppState.Mode.PASTE);
        });
        findViewById(R.id.select_copy).setOnClickListener(v -> {
            isCutElseCopy = false;
            currentState.changeTo(AppState.Mode.PASTE);
        });

        findViewById(R.id.select_delete).setOnClickListener(v -> {
            StringBuilder list = new StringBuilder("Proceed with delete?\n");
            for (int i = 0; i < currentSelectedFiles.size(); i++) {
                list.append(currentSelectedFiles.get(i).getName());
                if (i < currentSelectedFiles.size() - 1) {
                    list.append(",\n");
                }
            }
            dialogs.deleteConfirmationDialogContainer.deleteList.setText(list.toString());
            dialogs.deleteConfirmationDialog.show();
        });
        findViewById(R.id.select_cancel).setOnClickListener(v -> currentState.changeTo(AppState.Mode.IDLE));

        findViewById(R.id.select_all).setOnClickListener(v -> selectionManager.selectAllFiles());

        findViewById(R.id.select_range).setOnClickListener(v -> selectBetweenLastTwo());

        findViewById(R.id.op_more).setOnClickListener(v -> showMoreDialog());
    }

    private void setupPasteMenu() {
        findViewById(R.id.paste_paste)
                .setOnClickListener(v -> {
                    if (currentState.filePath == null || RECENTS_PATH.equals(currentState.filePath)) {
                        ToastHelper.showShort(this, "Open a folder to paste into");
                        return;
                    }
                    executor.execute(() -> {
                    final int currentOperation = hasOperations + 1;
                    hasOperations = currentOperation;
                    if (findViewById(ONGOING_OPERATION_ID) != null)
                        setViewVisibility(ONGOING_OPERATION_ID, View.VISIBLE);

                    var selectedFiles = getSelectedFiles();
                    var dst = currentState.filePath;

                    currentState.changeTo(AppState.Mode.IDLE);

                    if (isCutElseCopy) {
                        for (var file : selectedFiles) {
                            FileOperation.move(file, new File(dst, file.getName()));
                        }
                    } else {
                        for (var file : selectedFiles) {
                            FileOperation.copy(file, new File(dst, file.getName()));
                        }
                    }

                    if (hasOperations == currentOperation)
                        hasOperations = 0;
                    if (findViewById(ONGOING_OPERATION_ID) != null)
                        setViewVisibility(ONGOING_OPERATION_ID, View.GONE);

                    listItem(currentState.filePath);
                    });
                });
        findViewById(R.id.paste_cancel).setOnClickListener(v -> currentState.changeTo(AppState.Mode.IDLE));
    }

    void setViewVisibility(int id, int visibility) {
        runOnUiThread(() -> findViewById(id).setVisibility(visibility));
    }

    /**
     * Copies the selected file's file path and place in clipboard.
     */
    private void copyFilePath() {
        ClipBoard.copyText(this, currentSelectedFiles.get(0).getAbsolutePath());
        ToastHelper.showShort(this, "copied");
        currentState.changeTo(AppState.Mode.IDLE);
    }

    File[] getSelectedFiles() {
        return currentSelectedFiles.toArray(new File[0]);
    }

    private class ShortTabOnButton implements View.OnClickListener {
        @Override
        public void onClick(final View view) {
            final File file = ((ItemView) view).file;
            if (!checkPermission())
                return;

            if (currentState.mode == AppState.Mode.SELECT) {
                selectionManager.selectFiles(file);
            } else /*if (currentState.mode == AppState.Mode.IDLE)*/ {
                if (file.isDirectory()) {
                    listItem(file);
                } else /*if (file.isFile())*/ {
                    currentState.changeTo(AppState.Mode.OPEN_FILE);
                    currentSelectedFiles.clear();
                    currentSelectedFiles.add(file);

                    dialogs.openListDialog.setTitle(file.getName());
                    dialogs.openListDialog.show();
                }
            }
        }
    }

    private class LongPressOnButton implements View.OnLongClickListener {
        @Override
        public boolean onLongClick(final View view) {
            if (fopen.isRequestDocument) return true;
            if (currentState.mode == AppState.Mode.IDLE || currentState.mode == AppState.Mode.SELECT) {
                currentState.changeTo(AppState.Mode.SELECT);
                final File file = ((ItemView) view).file;
                selectionManager.selectFiles(file);
            }
            return true;
        }
    }
}
