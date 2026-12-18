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
    private static final int ONGOING_OPERATION_ID = Integer.MAX_VALUE;
    private static final int HIGHLIGHT_COLOR = 0xFF00A4C9;
    private final ShortTabOnButton shortTabOnButton;
    private final LongPressOnButton longPressOnButton;
    private final ArrayList<File> currentSelectedFiles;
    private final ExecutorService executor;
    private final FileOpener fopen;
    private final AppState currentState;

    private boolean allowHiddenFileDisplay;
    private int hasOperations;
    private LinearLayout mainListView;
    private ScrollView directoryScrollView;
    private ArrayList<File> pendingDirectoryItems = new ArrayList<>();
    private int nextDirectoryItem;
    private int activeRenderRequest;
    private String pendingStorageSummary;
    private boolean batchAppendScheduled;
    private static final int DIRECTORY_BATCH_SIZE = 100;
    private int width;
    private boolean isCutElseCopy;
    private PermissionManager permissionManager;
    private Dialog openListDialog;
    private Dialog deleteConfirmationDialog;
    private DeleteConfirmationDialogContainer deleteConfirmationDialogContainer;
    private Dialog createDirectoryDialog;
    private Dialog renameDialog;
    private Dialog detailsDialog;
    private final Preferences preferences;
    private ConcurrentManager concurrentManager;
    private final AtomicInteger directoryRequestId = new AtomicInteger();

    public MainActivity() {
        concurrentManager = new ConcurrentManager();
        shortTabOnButton = new ShortTabOnButton();
        longPressOnButton = new LongPressOnButton();
        currentSelectedFiles = new ArrayList<>(3);
        executor = Executors.newCachedThreadPool();
        fopen = new FileOpener(this);
        currentState = new AppState();

        preferences = new Preferences();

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
        setupOpenListDialogue();
        setupRenameDialog();
        setupDeleteDialog();
        setupCreateDirectoryDialog();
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
        currentState.sorterName = save.getString(Preferences.SORTER_KEY, AppState.Sorters.DESCENDING_CHARACTER_SORTER_TAG);
        currentState.sorterAscending = save.getBoolean(Preferences.SORTER_FLIP, true);
        currentState.theme = save.getInt(Preferences.THEME_KEY, (Build.VERSION.SDK_INT >= Build.VERSION_CODES.FROYO) ? AppState.Theme.SYSTEM_THEME : AppState.Theme.DARK_THEME);

        loadTabs(save);
        loadBookmarks(save);
        final String startPath = tabs.get(currentTab).path;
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
        directoryScrollView = findViewById(R.id.list_scroll);

        width = Resources.getSystem().getDisplayMetrics().widthPixels;
        setupUI();
        directoryScrollView.getViewTreeObserver().addOnScrollChangedListener(() -> {
            if (directoryScrollView.getChildCount() == 0 || batchAppendScheduled) return;
            View content = directoryScrollView.getChildAt(0);
            int remaining = content.getHeight() - (directoryScrollView.getScrollY() + directoryScrollView.getHeight());
            if (remaining <= dp(180)) scheduleNextDirectoryBatch();
        });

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

    private int getCurrentDialogTheme() {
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
            if (currentState.filePath != null && new File(currentState.filePath).exists()) {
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

        saveEditor.putString(Preferences.SORTER_KEY, currentState.sorterName);
        saveEditor.putInt(Preferences.THEME_KEY, currentState.theme);
        putTabs(saveEditor);
        putBookmarks(saveEditor);

        saveEditor.commit();
    }

    private boolean checkPermission() {

        permissionManager.getPermission(READ_EXTERNAL_STORAGE, "Storage access is required", false);
        permissionManager.getPermission(WRITE_EXTERNAL_STORAGE, "Storage access is required", false);

        return permissionManager.havePermission(new String[]{READ_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE});
    }

    private void listItem(String path) {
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
        final String folderPath = folder.getPath();
        final String shownName = folder.getName().isEmpty() ? folderPath : folder.getName();

        if (!folderAccessible(folder)) {
            renderDirectory(folder, requestId, null, null);
            return;
        }

        final File[] items;
        try {
            File[] listed = folder.listFiles(file -> allowHiddenFileDisplay || !file.isHidden());
            if (listed == null) {
                renderDirectory(folder, requestId, null, null);
                return;
            }
            items = listed;
        } catch (SecurityException e) {
            renderDirectory(folder, requestId, null, null);
            return;
        }

        final Comparator<File> sorter = switch (currentState.sorterName) {
            case AppState.Sorters.DESCENDING_MODIFIED_TIME_SORTER_TAG -> AppState.Sorters.DESCENDING_MODIFIED_TIME;
            case AppState.Sorters.DESCENDING_FILE_SIZE_TAG -> AppState.Sorters.DESCENDING_FILE_SIZE;
            default -> AppState.Sorters.DESCENDING_CHARACTER;
        };
        if (currentState.sorterAscending) {
            Arrays.sort(items, (f1, f2) -> sorter.compare(f2, f1));
        } else {
            Arrays.sort(items, sorter);
        }

        if (Thread.currentThread().isInterrupted() || requestId != directoryRequestId.get()) return;
        renderDirectory(folder, requestId, items, storageSummary(folder));
    }

    /** Builds the visible rows in one UI-thread pass rather than queueing one
     * main-thread task per filesystem entry. */
    private void renderDirectory(final File folder, final int requestId,
                                 final File[] items, final String storageSummary) {
        runOnUiThread(() -> {
            if (requestId != directoryRequestId.get() || isFinishing()) return;

            findViewById(R.id.home_scroll).setVisibility(View.GONE);
            findViewById(R.id.list_scroll).setVisibility(View.VISIBLE);
            findViewById(R.id.path_bar).setVisibility(View.VISIBLE);
            findViewById(R.id.search_button).setVisibility(View.VISIBLE);
            mainListView.removeAllViews();
            pendingDirectoryItems.clear();
            nextDirectoryItem = 0;
            pendingStorageSummary = null;

            final String path = folder.getPath();
            final String shownName = folder.getName().isEmpty() ? path : folder.getName();
            ((TextView) findViewById(R.id.title)).setText(shownName);
            buildPathBar(path);

            addIdDialog("cutting/copying/deleting files...", 16, ONGOING_OPERATION_ID);
            if (hasOperations == 0) setViewVisibility(ONGOING_OPERATION_ID, View.GONE);

            if (items == null) {
                if (path.contains("Android/data") || path.contains("Android/obb")) {
                    addDialog("For Android 11 or higher, Android/data and Android/obb may be inaccessible.\n", 16);
                } else {
                    addDialog("Access Denied", 16);
                }
                return;
            }

            pendingDirectoryItems.clear();
            // Keep directories before files, matching the previous listing order.
            for (File item : items) if (item.isDirectory()) pendingDirectoryItems.add(item);
            for (File item : items) if (item.isFile()) pendingDirectoryItems.add(item);
            nextDirectoryItem = 0;
            activeRenderRequest = requestId;
            pendingStorageSummary = storageSummary;
            batchAppendScheduled = false;

            if (pendingDirectoryItems.isEmpty()) {
                addDialog("Empty folder!", 16);
                appendStorageSummary();
            } else {
                appendNextDirectoryBatch();
            }
        });
    }

    /**
     * Append a limited number of rows per UI frame. This keeps large directories
     * responsive while the user starts browsing; more rows are added near the
     * end of the current scroll content.
     */
    private void scheduleNextDirectoryBatch() {
        if (batchAppendScheduled || nextDirectoryItem >= pendingDirectoryItems.size()) return;
        batchAppendScheduled = true;
        directoryScrollView.post(() -> {
            batchAppendScheduled = false;
            if (activeRenderRequest != directoryRequestId.get() || isFinishing()) return;
            appendNextDirectoryBatch();
        });
    }

    private void appendNextDirectoryBatch() {
        if (activeRenderRequest != directoryRequestId.get() || isFinishing()) return;
        int end = Math.min(nextDirectoryItem + DIRECTORY_BATCH_SIZE, pendingDirectoryItems.size());
        ArrayList<ItemView> folderRows = new ArrayList<>();
        while (nextDirectoryItem < end) {
            File item = pendingDirectoryItems.get(nextDirectoryItem++);
            if (item.isDirectory()) folderRows.add(addDirectory(item));
            else if (item.isFile()) addItem(getImageView(iconFor(item)), item);
        }
        loadFolderCounts(folderRows, activeRenderRequest);
        filter();
        if (nextDirectoryItem >= pendingDirectoryItems.size()) {
            appendStorageSummary();
        } else {
            // If the first batch does not fill the viewport, keep filling it
            // without requiring the user to perform an impossible scroll.
            // Continue loading while idle too. The short pause lets Android
            // draw and process input between batches instead of monopolizing
            // the UI thread until the whole directory has been attached.
            directoryScrollView.postDelayed(() -> {
                if (activeRenderRequest != directoryRequestId.get() || batchAppendScheduled) return;
                scheduleNextDirectoryBatch();
            }, 80);
        }
    }

    private void appendStorageSummary() {
        if (pendingStorageSummary != null && !pendingStorageSummary.isEmpty()) {
            addDialog(pendingStorageSummary + "\n", 16);
            pendingStorageSummary = null;
        }
    }

    private String storageSummary(final File folder) {
        if (Build.VERSION.SDK_INT < 9) return null;
        try {
            final StatFs stat = new StatFs(folder.getPath());
            final long available = Build.VERSION.SDK_INT >= 18
                    ? stat.getBlockSizeLong() * stat.getAvailableBlocksLong()
                    : (long) stat.getBlockSize() * stat.getAvailableBlocks();
            String info = "Available size: " + FileOperation.getReadableMemorySize(available);
            if (Build.VERSION.SDK_INT >= 18) {
                info += "\nCapacity size: " + FileOperation.getReadableMemorySize(stat.getTotalBytes());
            }
            return info;
        } catch (Exception ignored) {
            return null;
        }
    }

    private void listItem(final File folder) {
        listItem(folder, true);
    }

    private ArrayList<String> history = new ArrayList<>();

    private void pushHistory(String newPath) {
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

    private void listItem(final File folder, final boolean record) {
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
            findViewById(R.id.search_button).setVisibility(View.VISIBLE);
            mainListView.removeAllViews();
            final String shownName = folder.getName().isEmpty() ? folder.getPath() : folder.getName();
            ((TextView) findViewById(R.id.title)).setText(shownName);
            buildPathBar(folder.getPath());
        });

        executor.execute(() -> updateDirectoryView(folder, requestId));
    }

    private void addIdDialog(final String dialog, final int textSize, final int id) {
        final TextView tv = new TextView(this);
        tv.setText(dialog);
        tv.setBackgroundColor(Color.TRANSPARENT);
        tv.setTextSize(textSize);
        tv.setId(id);
        mainListView.addView(tv);
    }

    private void addDialog(final String dialog, final int textSize) {
        addIdDialog(dialog, textSize, View.NO_ID);
    }

    //return true if can read
    private boolean folderAccessible(final File folder) {
        try {
            return folder.canRead();
        } catch (SecurityException e) {
            return false;
        }
    }

    private ItemView addDirectory(final File folder) {
        return addItem(getImageView(iconFor(folder)), folder);
    }

    private ItemView addItem(final ImageView imageView, final File file) {
        return new ItemView(this, mainListView, imageView, file, width, shortTabOnButton, longPressOnButton, bookmarks.contains(file.getPath()));
    }

    private void loadFolderCounts(final ArrayList<ItemView> rows, final int requestId) {
        if (rows.isEmpty()) return;
        executor.execute(() -> {
            final ArrayList<ItemView> completedRows = new ArrayList<>();
            final ArrayList<Integer> counts = new ArrayList<>();
            for (ItemView row : rows) {
                if (requestId != directoryRequestId.get() || Thread.currentThread().isInterrupted()) return;
                try {
                    File[] children = row.file.listFiles();
                    if (children != null) {
                        completedRows.add(row);
                        counts.add(children.length);
                    }
                } catch (SecurityException ignored) { }
            }
            runOnUiThread(() -> {
                if (requestId != directoryRequestId.get() || isFinishing()) return;
                for (int i = 0; i < completedRows.size(); i++) {
                    int count = counts.get(i);
                    completedRows.get(i).setFolderCount(count,
                            pixelImage(count == 0 ? R.drawable.folder_empty : R.drawable.folder_full, 40).getDrawable());
                }
            });
        });
    }

    /**
     * filter through each item using filter text entered in filter bar
     */
    private void filter() {
        var filter = ((TextView) findViewById(R.id.filter)).getText().toString().toLowerCase();
        runOnUiThread(() -> {
            forEachItem(item -> item.setVisibility(item.file.getName().toLowerCase().contains(filter) ? View.VISIBLE : View.GONE));
        });
    }

    private ImageView getImageView(int imageId) {
        return pixelImage(imageId, 40);
    }

    private final android.util.SparseArray<Bitmap> iconCache = new android.util.SparseArray<>();

    /**
     * Pixel art icon enlarged by a whole number so every pixel stays a sharp square.
     */
    private ImageView pixelImage(final int res, final int dpSize) {
        final ImageView view = new ImageView(this);
        final Bitmap scaled;
        // All file icons are 12x12 atlas cells. Check the scaled cache before
        // decoding the source PNG: the previous code decoded it for every row.
        final int factor = Math.max(1, Math.round(dp(dpSize) / 12.0f));
        final int key = res * 64 + factor;
        synchronized (iconCache) {
            Bitmap cached = iconCache.get(key);
            if (cached == null) {
                final Bitmap source = BitmapFactory.decodeResource(getResources(), res, noScaling());
                if (source == null) return view;
                cached = Bitmap.createScaledBitmap(source, source.getWidth() * factor,
                        source.getHeight() * factor, false);
                if (cached != source) source.recycle();
                cached.setDensity(Bitmap.DENSITY_NONE);
                iconCache.put(key, cached);
            }
            scaled = cached;
        }
        final BitmapDrawable drawable = new BitmapDrawable(getResources(), scaled);
        drawable.setFilterBitmap(false);
        view.setImageDrawable(drawable);
        view.setScaleType(ImageView.ScaleType.CENTER);
        return view;
    }

    private static BitmapFactory.Options noScaling() {
        final BitmapFactory.Options options = new BitmapFactory.Options();
        options.inScaled = false;
        return options;
    }

    /** picks an icon from the folder state or the file extension */
    private int iconFor(final File file) {
        if (file.isDirectory()) {
            // Folder contents are intentionally not inspected while listing a parent.
            return R.drawable.folder_full;
        }
        final String name = file.getName().toLowerCase(Locale.ROOT);
        final int dot = name.lastIndexOf('.');
        final String ext = dot < 0 ? "" : name.substring(dot + 1);
        switch (ext) {
            case "apk", "apks", "xapk":
                return R.drawable.apk;
            case "pdf":
                return R.drawable.pdf;
            case "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "jar", "lz", "zst":
                return R.drawable.archive;
            case "doc", "docx", "odt", "rtf", "xls", "xlsx", "ods", "ppt", "pptx", "odp", "csv":
                return R.drawable.document;
            case "txt", "log", "md", "json", "xml", "ini", "cfg", "conf", "properties", "yml", "yaml", "toml",
                    "java", "kt", "c", "h", "cpp", "hpp", "py", "js", "ts", "html", "htm", "css", "sh", "bat", "gradle", "lua":
                return R.drawable.text;
            default:
                break;
        }
        switch (FileProvider.getFileType(file).split("/")[0]) {
            case "image":
                return R.drawable.image;
            case "video":
                return R.drawable.video;
            case "audio":
                return R.drawable.audio;
            case "text":
                return R.drawable.text;
            default:
                return R.drawable.unknown;
        }
    }

    // ------------------------------------------------------------ bookmarks

    private final ArrayList<String> bookmarks = new ArrayList<>();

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

    private void toggleBookmark(final File file) {
        final String path = file.getPath();
        if (!bookmarks.remove(path)) bookmarks.add(path);
        final var editor = preferences.getSharedPreferences().edit();
        putBookmarks(editor);
        editor.commit();
        forEachItem(item -> item.setBookmarked(bookmarks.contains(item.file.getPath())));
    }

    private void selectFiles(File file, View view) {
        if (!currentSelectedFiles.contains(file)) {
            currentSelectedFiles.add(file);
            view.setBackgroundColor(HIGHLIGHT_COLOR);
        } else {
            currentSelectedFiles.remove(file);
            view.setBackgroundColor(Color.TRANSPARENT);
        }
        if (currentSelectedFiles.isEmpty()) {
            currentState.changeTo(AppState.Mode.IDLE);
        } else {
            if (currentState.mode != AppState.Mode.SELECT)
                currentState.changeTo(AppState.Mode.SELECT);
            updateSelectionUi();
        }
    }

    private void updateSelectionUi() {
        int total = 0;
        for (int i = 0; i < mainListView.getChildCount(); i++)
            if (mainListView.getChildAt(i) instanceof ItemView) total++;
        ((TextView) findViewById(R.id.select_count)).setText(currentSelectedFiles.size() + "/" + total);
        findViewById(R.id.single_select_rename).setVisibility(currentSelectedFiles.size() == 1 ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onBackPressed() {
        if (sidebarOpen) {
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

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    // ---------------------------------------------------------------- tabs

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
    private float touchDownX;
    private float touchDownY;

    private void loadTabs(android.content.SharedPreferences save) {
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
        history = tabs.get(currentTab).history;
    }

    /** copies where the user currently is into the active tab */
    private void syncCurrentTab() {
        final Tab tab = tabs.get(currentTab);
        tab.path = currentState.filePath == null ? "" : currentState.filePath;
        tab.history = history;
    }

    private void putTabs(android.content.SharedPreferences.Editor editor) {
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
        final var editor = preferences.getSharedPreferences().edit();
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
        setSettingsVisible(false);
        final Tab tab = tabs.get(index);
        history = tab.history;
        currentState.changeTo(AppState.Mode.IDLE);
        ((TextView) findViewById(R.id.filter)).setText("");
        final boolean usable = !tab.path.isEmpty() && new File(tab.path).isDirectory();
        currentState.filePath = usable ? tab.path : null;
        if (usable && checkPermission()) listItem(new File(tab.path), false);
        else showHome(false);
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
            tab.history.clear();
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
        final Dialog dialog = new Dialog(this, getCurrentDialogTheme());
        dialog.setTitle("Rename tab");
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(8), dp(12), dp(8));
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(tabTitle(tab, index == currentTab));
        input.selectAll();
        input.setHint("empty = folder name");
        box.addView(input, new LinearLayout.LayoutParams(dp(260), LinearLayout.LayoutParams.WRAP_CONTENT));
        final Button ok = new Button(this);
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
        final int fg = foregroundColor();
        for (int i = 0; i < tabs.size(); i++) {
            final int index = i;
            final Tab tab = tabs.get(i);

            final LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            if (i == currentTab) row.setBackgroundColor(0x4400A4C9);

            final TextView name = new TextView(this);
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
                final ImageView close = new ImageView(this);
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

    private void setSettingsVisible(final boolean visible) {
        findViewById(R.id.settings_screen).setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) findViewById(R.id.menu_list).setVisibility(View.GONE);
    }

    private void setSidebarVisible(final boolean visible) {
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
    @Override
    public boolean dispatchTouchEvent(final MotionEvent ev) {
        switch (ev.getAction()) {
            case MotionEvent.ACTION_DOWN -> {
                touchDownX = ev.getRawX();
                touchDownY = ev.getRawY();
            }
            case MotionEvent.ACTION_UP -> {
                final float dx = ev.getRawX() - touchDownX;
                final float dy = ev.getRawY() - touchDownY;
                if (Math.abs(dx) > dp(70) && Math.abs(dx) > 2 * Math.abs(dy)) {
                    if (dx < 0 && sidebarOpen) {
                        setSidebarVisible(false);
                    } else if (dx > 0 && !sidebarOpen && touchDownX < width * 0.35f && !startedOnPathBar()) {
                        setSidebarVisible(true);
                    }
                }
            }
            default -> {
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    /** the path bar scrolls sideways itself, so swipes starting there must not open the sidebar */
    private boolean startedOnPathBar() {
        final View bar = findViewById(R.id.path_bar);
        final int[] pos = new int[2];
        bar.getLocationOnScreen(pos);
        return touchDownY >= pos[1] && touchDownY <= pos[1] + bar.getHeight();
    }

    /** one shortcut on the home page */
    private static final class HomeTile {
        final String label;
        final String info;
        final int icon;
        final File target;
        final boolean enabled;
        final boolean bookmark;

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

    /** shows the home page: a grid of shortcuts to storages and common folders */
    private void showHome() {
        showHome(true);
    }

    private void showHome(boolean record) {
        if (record) pushHistory("");
        directoryRequestId.incrementAndGet();
        runOnUiThread(() -> {
            currentState.changeTo(AppState.Mode.IDLE);
            currentState.filePath = null;
            currentState.parent = null;
            ((TextView) findViewById(R.id.title)).setText("Files");
            findViewById(R.id.path_bar).setVisibility(View.GONE);
            findViewById(R.id.search_button).setVisibility(View.INVISIBLE);
            final EditText filterBox = findViewById(R.id.filter);
            filterBox.setText("");
            filterBox.setVisibility(View.GONE);
            findViewById(R.id.title).setVisibility(View.VISIBLE);
            buildPathBar(null);
            buildHome();
            findViewById(R.id.list_scroll).setVisibility(View.GONE);
            findViewById(R.id.home_scroll).setVisibility(View.VISIBLE);
        });
    }

    private void buildHome() {
        final LinearLayout content = findViewById(R.id.home_content);
        content.removeAllViews();

        // main storage, SD card (or a greyed out placeholder), recents (not built yet)
        final ArrayList<HomeTile> storageTiles = new ArrayList<>();
        final File[] storages = FileOperation.getAllStorages(this);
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
            if (file.exists()) marks.add(new HomeTile(file.getName(), "", iconFor(file), file, true, true));
        }
        addTileRows(content, marks);

    }

    /** lays tiles out three to a row; unused slots stay empty so tiles keep the same width */
    private void addTileRows(final LinearLayout content, final ArrayList<HomeTile> tiles) {
        final int perRow = 3;
        LinearLayout row = null;
        for (int i = 0; i < tiles.size(); i++) {
            if (i % perRow == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                content.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            }
            final LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            params.setMargins(dp(4), dp(4), dp(4), dp(4));
            row.addView(makeTile(tiles.get(i)), params);
        }
        if (row != null && tiles.size() % perRow != 0) {
            for (int k = tiles.size() % perRow; k < perRow; k++) {
                row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
            }
        }
    }

    private View makeTile(final HomeTile tile) {
        final LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setGravity(Gravity.CENTER);
        view.setMinimumHeight(dp(120));
        view.setPadding(dp(6), dp(14), dp(6), dp(14));
        view.setBackgroundResource(R.drawable.tile_bg);
        view.setClickable(tile.enabled);

        final ImageView icon = pixelImage(tile.icon, 48);
        view.addView(icon, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        final TextView label = new TextView(this);
        label.setText(tile.label);
        label.setTextSize(14);
        label.setGravity(Gravity.CENTER);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        if (!tile.enabled) label.setTextColor(0xFF7A7A7A);
        view.addView(label, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        if (!tile.info.isEmpty()) {
            final TextView info = new TextView(this);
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
                    openListDialog.setTitle(tile.target.getName());
                    openListDialog.show();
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
        final Dialog dialog = new Dialog(this, getCurrentDialogTheme());
        dialog.setTitle(file.getName());
        final Button remove = new Button(this);
        remove.setText("Remove bookmark");
        remove.setOnClickListener(v -> {
            dialog.dismiss();
            toggleBookmark(file);
            buildHome();
        });
        dialog.setContentView(remove);
        dialog.show();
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
        int from = -1;
        int to = -1;
        for (int i = 0; i < mainListView.getChildCount(); i++) {
            final View v = mainListView.getChildAt(i);
            if (v instanceof ItemView item) {
                if (item.file.equals(first)) from = i;
                if (item.file.equals(second)) to = i;
            }
        }
        if (from < 0 || to < 0) return;
        final int low = Math.min(from, to);
        final int high = Math.max(from, to);
        for (int i = low + 1; i < high; i++) {
            final View v = mainListView.getChildAt(i);
            if (v instanceof ItemView item && item.getVisibility() == View.VISIBLE && !currentSelectedFiles.contains(item.file)) {
                selectFiles(item.file, item);
            }
        }
    }

    private int foregroundColor() {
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
    }

    private void buildPathBar(String path) {
        final LinearLayout bar = findViewById(R.id.path_segments);
        bar.removeAllViews();
        final View home = makePathPart("Home");
        home.setOnClickListener(v -> showHome());
        bar.addView(home);
        if (path != null) {
            final String[] parts = path.split("/");
            final StringBuilder prefix = new StringBuilder();
            for (final String part : parts) {
                if (part.isEmpty()) continue;
                prefix.append('/').append(part);
                final String target = prefix.toString();
                final TextView sep = new TextView(this);
                sep.setText(" > ");
                sep.setTextColor(0xFF9E9E9E);
                bar.addView(sep);
                final View seg = makePathPart(part);
                seg.setOnClickListener(v -> listItem(new File(target)));
                bar.addView(seg);
            }
        }
        final View scroll = findViewById(R.id.path_scroll);
        scroll.post(() -> ((HorizontalScrollView) scroll).fullScroll(View.FOCUS_RIGHT));
    }

    private TextView makePathPart(String text) {
        final TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(14);
        tv.setPadding(dp(4), dp(8), dp(4), dp(8));
        tv.setClickable(true);
        return tv;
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
        if (currentSelectedFiles.size() == 1) {
            final File only = currentSelectedFiles.get(0);
            labels.add(bookmarks.contains(only.getPath()) ? "Remove bookmark" : "Bookmark");
            actions.add(() -> {
                toggleBookmark(only);
                currentState.changeTo(AppState.Mode.IDLE);
            });
            labels.add("Copy path");
            actions.add(this::copyFilePath);
        }
        labels.add("Invert selection");
        actions.add(() -> forEachItem(item -> selectFiles(item.file, item)));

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
        findViewById(R.id.sidebar_button).setOnClickListener(v -> setSidebarVisible(!sidebarOpen));
        findViewById(R.id.sidebar_scrim).setOnClickListener(v -> setSidebarVisible(false));

        findViewById(R.id.settings_back).setOnClickListener(v -> setSettingsVisible(false));
        findViewById(R.id.menu_button).setOnClickListener(v -> {
            // on the home page this button opens settings
            if (currentState.filePath == null) {
                setSettingsVisible(true);
                return;
            }
            final View menuList = findViewById(R.id.menu_list);
            menuList.setVisibility(menuList.isShown() ? View.GONE : View.VISIBLE);
        });

        findViewById(R.id.search_button).setOnClickListener(v -> {
            final EditText filterBox = findViewById(R.id.filter);
            if (filterBox.getVisibility() == View.VISIBLE) {
                filterBox.setText("");
                filterBox.setVisibility(View.GONE);
                findViewById(R.id.title).setVisibility(View.VISIBLE);
            } else {
                findViewById(R.id.title).setVisibility(View.GONE);
                filterBox.setVisibility(View.VISIBLE);
                filterBox.requestFocus();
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
        setViewVisibility(R.id.menu_list, View.GONE);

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

        findViewById(R.id.menu_toggle_hidden)
                .setOnClickListener(v -> {
                    allowHiddenFileDisplay = !allowHiddenFileDisplay;
                    listItem(currentState.filePath);
                    setViewVisibility(R.id.menu_list, View.GONE);
                });

        View.OnClickListener onSorterClickedListener = v -> {
            currentState.sorterAscending = !currentState.sorterAscending;
            if (!currentState.sorterAscending) {
                currentState.sorterName = switch (currentState.sorterName) {
                    case AppState.Sorters.DESCENDING_CHARACTER_SORTER_TAG ->
                            AppState.Sorters.DESCENDING_MODIFIED_TIME_SORTER_TAG;
                    case AppState.Sorters.DESCENDING_MODIFIED_TIME_SORTER_TAG ->
                            AppState.Sorters.DESCENDING_FILE_SIZE_TAG;
                    // case AppState.Sorters.DESCENDING_FILE_SIZE_TAG -> AppState.Sorters.DESCENDING_NAME_SORTER_TAG;
                    default -> AppState.Sorters.DESCENDING_CHARACTER_SORTER_TAG;
                };
            }
            ((TextView) findViewById(R.id.menu_sorter)).setText("By " + currentState.sorterName + " " + (currentState.sorterAscending ? "ASC" : "DESC"));
            listItem(currentState.filePath);
        };

        findViewById(R.id.menu_sorter).setOnClickListener(onSorterClickedListener);
        ((TextView) findViewById(R.id.menu_sorter)).setText("By " + currentState.sorterName + " " + (currentState.sorterAscending ? "ASC" : "DESC"));

        findViewById(R.id.menu_create_new_directory)
                .setOnClickListener(v -> {
                    createDirectoryDialog.show();
                    setViewVisibility(R.id.menu_list, View.GONE);
                });

        // ensure drive list is not visible by default
        // visibility state is required
        final LinearLayout storageList = findViewById(R.id.drive_list);
        storageList.setVisibility(View.GONE);

        findViewById(R.id.menu_quick_switch)
                .setOnClickListener(v -> {
                    setViewVisibility(R.id.menu_list, View.GONE);

                    // update storage list

                    storageList.removeAllViews();
                    var storages = FileOperation.getAllStorages(this);
                    for (var storage : storages) {
                        // skip unreadable folders
                        if (!storage.canRead()) continue;

                        var entry = new Button(this);
                        entry.setLayoutParams(
                                new LinearLayout.LayoutParams(
                                        LinearLayout.LayoutParams.MATCH_PARENT,
                                        LinearLayout.LayoutParams.WRAP_CONTENT
                                )
                        );
                        entry.setText(storage.getPath());
                        entry.setOnClickListener(v2 -> {
                            listItem(storage);
                            setViewVisibility(R.id.drive_list, View.GONE);
                        });
                        storageList.addView(entry);
                    }

                    storageList.setVisibility((storageList.isShown()) ? View.GONE : View.VISIBLE);
                });
    }

    private void setupSingleSelectMenu() {
        findViewById(R.id.single_select_rename).setOnClickListener(v -> {
            ((EditText) renameDialog.findViewById(R.id.new_name)).setText(currentSelectedFiles.get(0).getName());
            renameDialog.show();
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
            deleteConfirmationDialogContainer.deleteList.setText(list.toString());
            deleteConfirmationDialog.show();
        });
        findViewById(R.id.select_cancel).setOnClickListener(v -> currentState.changeTo(AppState.Mode.IDLE));

        findViewById(R.id.select_all)
                .setOnClickListener(v -> forEachItem(item -> {
                            if (!currentSelectedFiles.contains(item.file)) {
                                selectFiles(item.file, item);
                            }
                        })
                );

        findViewById(R.id.select_range).setOnClickListener(v -> selectBetweenLastTwo());

        findViewById(R.id.op_more).setOnClickListener(v -> showMoreDialog());
    }

    private void setupPasteMenu() {
        findViewById(R.id.paste_paste)
                .setOnClickListener(v -> executor.execute(() -> {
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
                }));
        findViewById(R.id.paste_cancel).setOnClickListener(v -> currentState.changeTo(AppState.Mode.IDLE));
    }

    private void setViewVisibility(int id, int visibility) {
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

    private void setupOpenListDialogue() {
        openListDialog = new Dialog(this, getCurrentDialogTheme());
        var openListDialogContainer = new OpenListDialogContainer(this);
        openListDialog.setContentView(openListDialogContainer.base);
        openListDialogContainer.open.setOnClickListener(v -> {
            openListDialog.dismiss();
            fopen.open(currentSelectedFiles.get(0));
            currentState.changeTo(AppState.Mode.IDLE);
        });

        detailsDialog = new Dialog(this, getCurrentDialogTheme());
        var detailsDialogContainer = new DetailsDialogContainer(this);
        detailsDialog.setContentView(detailsDialogContainer.base);
        detailsDialog.setOnCancelListener(d -> {
            detailsDialog.dismiss();
            concurrentManager.md5Calculator.cancel(true);
        });

        openListDialogContainer.details.setOnClickListener(v -> {
            openListDialog.dismiss();
            currentState.changeTo(AppState.Mode.IDLE);
            detailsDialog.show();
            var file = currentSelectedFiles.get(0);
            detailsDialog.setTitle("Details: " + file.getName());
            detailsDialogContainer.size.setText("Size: " + FileOperation.getReadableMemorySize(file.length()) + " (" + file.length() + "B)");
            detailsDialogContainer.lastModified.setText("Last modified: " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(file.lastModified()));
            detailsDialogContainer.mime.setText("MIME type: " + FileProvider.getFileType(file));
            detailsDialogContainer.md5.setText("MD5: calculating...");
            concurrentManager.md5Calculator = executor.submit(() -> {
                String md5hash = FileOperation.getMD5(this, file);
                // returns null if some error happened or interruption
                if (md5hash == null) return;
                runOnUiThread(() -> {
                    detailsDialogContainer.md5.setText("MD5: " + md5hash);
                    detailsDialogContainer.copyMd5.setOnClickListener((b2) -> {
                        ClipBoard.copyText(this, md5hash);
                        ToastHelper.showShort(this, "copied");
                    });
                    detailsDialogContainer.checkMd5.setOnClickListener((b2) -> {
                        if (ClipBoard.getClipboardText(this).equalsIgnoreCase(md5hash)) {
                            ToastHelper.showShort(this, "MD5 match");
                        } else {
                            ToastHelper.showShort(this, "MD5 mismatch");
                        }
                    });
                });
            });
        });

        openListDialogContainer.share.setOnClickListener(v -> {
            openListDialog.dismiss();
            fopen.share(getSelectedFiles());
            currentState.changeTo(AppState.Mode.IDLE);
        });

        openListDialogContainer.cancel.setOnClickListener(v -> {
            openListDialog.dismiss();
            currentState.changeTo(AppState.Mode.IDLE);
        });
        openListDialog.setOnCancelListener(d -> currentState.changeTo(AppState.Mode.IDLE));
    }

    File[] getSelectedFiles() {
        return currentSelectedFiles.toArray(new File[0]);
    }

    private void setupRenameDialog() {
        renameDialog = new Dialog(this, getCurrentDialogTheme());
        renameDialog.setTitle("Rename File/Folder");
        renameDialog.setContentView(R.layout.rename_confirmation);
        renameDialog.findViewById(R.id.rename_rename)
                .setOnClickListener(
                        v -> {
                            String name = ((EditText) renameDialog.findViewById(R.id.new_name)).getText().toString();
                            File src = currentSelectedFiles.get(0);
                            File dst = new File(src.getParent(), name);
                            if (!FileOperation.move(src, dst)) {
                                ToastHelper.showShort(this, "invalid name");
                                return;
                            }
                            renameDialog.dismiss();
                            currentState.changeTo(AppState.Mode.IDLE);
                            listItem(currentState.filePath);
                        }
                );
        renameDialog.findViewById(R.id.rename_cancel)
                .setOnClickListener(
                        v -> {
                            renameDialog.dismiss();
                            currentState.changeTo(AppState.Mode.IDLE);
                        }
                );
    }

    private void setupDeleteDialog() {
        deleteConfirmationDialog = new Dialog(this, getCurrentDialogTheme());
        deleteConfirmationDialog.setCancelable(false);
        deleteConfirmationDialog.setTitle("Confirm delete:");
        deleteConfirmationDialogContainer = new DeleteConfirmationDialogContainer(this);
        deleteConfirmationDialog.setContentView(deleteConfirmationDialogContainer.base);
        deleteConfirmationDialogContainer.delete.setOnClickListener(v -> {
            deleteConfirmationDialog.dismiss();
            executor.execute(() -> {
                if (findViewById(ONGOING_OPERATION_ID) != null)
                    setViewVisibility(ONGOING_OPERATION_ID, View.VISIBLE);
                final int currentOperation = hasOperations + 1;
                hasOperations = currentOperation;
                var selectedFiles = getSelectedFiles();
                currentState.changeTo(AppState.Mode.IDLE);
                for (var file : selectedFiles) {
                    if (!FileOperation.delete(file)) {
                        ToastHelper.showShort(this, "Failed to delete " + file.getName());
                    }
                }
                if (hasOperations == currentOperation)
                    hasOperations = 0;
                if (findViewById(ONGOING_OPERATION_ID) != null)
                    setViewVisibility(ONGOING_OPERATION_ID, View.GONE);
                listItem(currentState.filePath);
            });
        });
        deleteConfirmationDialogContainer.cancel.setOnClickListener(v -> {
            deleteConfirmationDialog.dismiss();
            currentState.changeTo(AppState.Mode.IDLE);
        });
    }

    private void setupCreateDirectoryDialog() {
        createDirectoryDialog = new Dialog(this, getCurrentDialogTheme());
        createDirectoryDialog.setTitle("Create new folder");
        createDirectoryDialog.setContentView(R.layout.new_directory);
        createDirectoryDialog.findViewById(R.id.new_directory_cancel).setOnClickListener(v -> createDirectoryDialog.dismiss());
        createDirectoryDialog.findViewById(R.id.new_directory_create).setOnClickListener(v -> {
            EditText namer = createDirectoryDialog.findViewById(R.id.new_directory_name);
            var name = namer.getText().toString();
            namer.setText("");
            var folder = new File(currentState.filePath, name);
            if (!folder.exists()) {
                // no invalid name for folders
                folder.mkdirs();
                listItem(currentState.filePath);
            } else {
                ToastHelper.showShort(this, "Folder already exists");
            }
            createDirectoryDialog.dismiss();
        });
    }

    /**
     * Loop call function for each entry item stored in mainListView.
     * Must be called in uiThread to avoid threading issues.
     *
     * @param forEachItemFunctionalInterface function to be run against each item in mainListView
     */
    private void forEachItem(ForEachItemFunctionalInterface forEachItemFunctionalInterface) {
        View v;
        for (int i = 0; i < mainListView.getChildCount(); i++) {
            v = mainListView.getChildAt(i);
            if (v instanceof ItemView item)
                forEachItemFunctionalInterface.forEachItem(item);
        }
    }

    /**
     * functional interface for forEachItem
     */
    private interface ForEachItemFunctionalInterface {
        void forEachItem(ItemView item);
    }

    private class AppState {

        private String sorterName;
        private boolean sorterAscending;

        private String filePath;
        private File parent;
        private int theme;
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
            setViewVisibility(R.id.paste_operation, View.GONE);
            setViewVisibility(R.id.select_operation, View.GONE);
            setViewVisibility(R.id.select_bar, View.GONE);
            forEachItem(item -> item.setBackgroundColor(Color.TRANSPARENT));
            currentSelectedFiles.clear();
        }

        void enterSelect() {
            setViewVisibility(R.id.paste_operation, View.GONE);
            setViewVisibility(R.id.select_operation, View.VISIBLE);
            setViewVisibility(R.id.select_bar, View.VISIBLE);
            setViewVisibility(R.id.menu_list, View.GONE);
        }

        void enterPaste() {
            setViewVisibility(R.id.select_operation, View.GONE);
            setViewVisibility(R.id.select_bar, View.GONE);
            setViewVisibility(R.id.paste_operation, View.VISIBLE);
        }

        void enterOpenFile() {
            // empty
        }

        AppState() {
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

    private class ShortTabOnButton implements View.OnClickListener {
        @Override
        public void onClick(final View view) {
            final File file = ((ItemView) view).file;
            if (!checkPermission())
                return;

            if (currentState.mode == AppState.Mode.SELECT) {
                selectFiles(file, view);
            } else /*if (currentState.mode == AppState.Mode.IDLE)*/ {
                if (file.isDirectory()) {
                    listItem(file);
                } else /*if (file.isFile())*/ {
                    currentState.changeTo(AppState.Mode.OPEN_FILE);
                    currentSelectedFiles.clear();
                    currentSelectedFiles.add(file);

                    openListDialog.setTitle(file.getName());
                    openListDialog.show();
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
                selectFiles(file, view);
            }
            return true;
        }
    }
}
