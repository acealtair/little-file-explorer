package com.martinmimigames.simplefileexplorer;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.net.Uri;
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
import android.widget.CheckBox;
import android.widget.*;
import com.martinmimigames.simplefileexplorer.layout.DeleteConfirmationDialogContainer;
import com.martinmimigames.simplefileexplorer.layout.DetailsDialogContainer;
import com.martinmimigames.simplefileexplorer.view.IconDrawable;
import com.martinmimigames.simplefileexplorer.view.ItemView;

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
    /** set only in the archive viewer (ArchiveActivity), which is this same screen over an unpacked archive */
    ArchiveMode archive;

    static final int ONGOING_OPERATION_ID = Integer.MAX_VALUE;
    private static final int HIGHLIGHT_COLOR = 0xFF00A4C9;
    private final FileItemClickController itemClickController;
    final ArrayList<File> currentSelectedFiles;
    ArrayList<String> history = new ArrayList<>();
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
    private PermissionManager permissionManager;
    final Preferences preferences;
    /** root access was granted and is switched on in Settings */
    volatile boolean rootEnabled;
    boolean wallpaperEnabled;
    boolean roundedCorners = true;
    volatile boolean hapticsEnabled = true;
    volatile boolean thumbnailsEnabled = true;
    volatile int galleryTransition = 1;
    Thumbnails thumbnails;
    final FileIconProvider iconProvider;
    final DialogManager dialogs;
    final SelectionManager selectionManager;
    final HomePageController homePage;
    final TabController tabController;
    private ConcurrentManager concurrentManager;
    final AtomicInteger directoryRequestId = new AtomicInteger();
    final DirectoryController directoryController;
    final BookmarkManager bookmarkManager;
    final PathBarController pathBarController;
    final MenuController menuController;
    final ArchiveController archives;
    final PasteController pasteController;
    final RecentsController recentsController;
    final NavigationController navigationController;

    public MainActivity() {
        concurrentManager = new ConcurrentManager();
        itemClickController = new FileItemClickController(this);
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
        bookmarkManager = new BookmarkManager(this);
        bookmarks = bookmarkManager.getPaths();
        pathBarController = new PathBarController(this);
        menuController = new MenuController(this);
        archives = new ArchiveController(this);
        pasteController = new PasteController(this);
        recentsController = new RecentsController(this);
        navigationController = new NavigationController(this);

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
        menuController.setupTopBar();
        menuController.setupThemeMenu();
        menuController.setupSelectionMenus();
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
        currentState.theme = save.getInt(Preferences.THEME_KEY, AppState.Theme.BASIC_DARK);
        if (!AppState.Theme.available(currentState.theme)) currentState.theme = AppState.Theme.BASIC_DARK;
        rootEnabled = save.getBoolean(Preferences.ROOT_KEY, false);
        wallpaperEnabled = save.getBoolean(Preferences.WALLPAPER_KEY, false);
        roundedCorners = save.getBoolean(Preferences.ROUNDED_KEY, true);
        hapticsEnabled = save.getBoolean(Preferences.HAPTICS_KEY, true);
        thumbnailsEnabled = save.getBoolean(Preferences.THUMBNAILS_KEY, true);
        galleryTransition = save.getInt(Preferences.GALLERY_ANIM_KEY, 1);
        thumbnails = new Thumbnails(this);
        RootShell.enabled = rootEnabled;
        archives.cleanCache();

        loadTabs(save);
        loadBookmarks(save);
        final String startPath = tabController.currentPath();
        currentState.filePath = startPath.isEmpty() ? null : startPath;
        if (this instanceof ArchiveActivity) {
            final ArchiveMode mode = new ArchiveMode(this);
            if (!mode.prepare(getIntent())) {
                Utils.showShort(this, "Not a supported archive");
                finish();
                return;
            }
            archive = mode;
            currentState.filePath = mode.work.getPath();
        }

        setTheme(getCurrentTheme());

        setContentView(R.layout.activity_main);
        applySystemBars();
        if (currentState.theme == AppState.Theme.NATIVE && !wallpaperEnabled) applyNativeLook();

        permissionManager = new PermissionManager(this);

        Intent intent = getIntent();
        switch (intent.getAction() == null ? "" : intent.getAction()) {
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
        directoryAdapter = new DirectoryAdapter(this, itemClickController, itemClickController,
                (file, count) -> {
                    final android.graphics.drawable.Drawable preview =
                            thumbnailsEnabled && !file.isDirectory() ? thumbnails.get(file) : null;
                    if (preview != null) return preview;
                    return iconProvider.pixelImage(file.isDirectory() ?
                            (count != null && count > 0 ? R.drawable.folder_full : R.drawable.folder_empty) : iconProvider.iconFor(file), 40).getDrawable();
                });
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

        // another app asked to view an archive
        if (archive != null) {
            archive.applyChrome();
            archive.unpack();
        } else if (savedInstanceState == null) archives.openFromIntent(intent);
    }

    private int getCurrentTheme() {
        switch (currentState.theme) {
            case AppState.Theme.BASIC_LIGHT:
                return wallpaperEnabled ? R.style.app_theme_light_wallpaper : R.style.app_theme_light;
            case AppState.Theme.AMOLED:
                return wallpaperEnabled ? R.style.app_theme_amoled_wallpaper : R.style.app_theme_amoled;
            case AppState.Theme.NATIVE:
                return wallpaperEnabled ? R.style.app_theme_system_wallpaper : R.style.app_theme_system;
            default:
                return wallpaperEnabled ? R.style.app_theme_default_wallpaper : R.style.app_theme_default;
        }
    }

    int getCurrentDialogTheme() {
        switch (currentState.theme) {
            case AppState.Theme.BASIC_LIGHT: return R.style.app_theme_dialog_light;
            case AppState.Theme.AMOLED: return R.style.app_theme_dialog_amoled;
            case AppState.Theme.NATIVE:
                if (Build.VERSION.SDK_INT >= 14) {
                    // before Android 10 the device default theme is dark; from 10 it follows dark mode
                    final boolean night = (getResources().getConfiguration().uiMode
                            & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
                    return (Build.VERSION.SDK_INT < 29 || night)
                            ? android.R.style.Theme_DeviceDefault_Dialog
                            : android.R.style.Theme_DeviceDefault_Light_Dialog;
                }
                return android.R.style.Theme_Dialog;
            default: return R.style.app_theme_dialog;
        }
    }

    // ------------------------------------------------------------ root

    /** Settings button: asks for root when switching on, switches off straight away. */
    void toggleRoot() {
        if (rootEnabled) {
            rootEnabled = false;
            afterRootChange();
            return;
        }
        Utils.showShort(this, "Asking for root...");
        executor.execute(() -> {
            final boolean granted = RootShell.check();
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (!granted) {
                    Utils.showShort(this, "Root was not granted");
                    return;
                }
                rootEnabled = true;
                afterRootChange();
            });
        });
    }

    private void afterRootChange() {
        RootShell.enabled = rootEnabled;
        if (!rootEnabled) RootShell.close();
        menuController.updateRootRow();
        preferences.getSharedPreferences().edit().putBoolean(Preferences.ROOT_KEY, rootEnabled).commit();
        if (currentState.filePath == null) homePage.build();
        else if (!RECENTS_PATH.equals(currentState.filePath)) listItem(new File(currentState.filePath), false);
        updateRootMode();
    }

    /** RO / RW label next to the search button: shows whether the open folder's partition is writable */
    void updateRootMode() {
        final TextView button = findViewById(R.id.root_mode_button);
        final TextView title = findViewById(R.id.title);
        final String path = currentState.filePath;
        if (!rootEnabled || path == null || RECENTS_PATH.equals(path)) {
            button.setVisibility(View.GONE);
            title.setPadding(dp(6), 0, dp(6), 0);
            return;
        }
        executor.execute(() -> {
            final RootShell.Mount mount = RootShell.mountFor(path);
            runOnUiThread(() -> {
                if (isFinishing() || !path.equals(currentState.filePath)) return;
                if (mount == null) {
                    button.setVisibility(View.GONE);
                    return;
                }
                button.setText(mount.writable ? "RW" : "RO");
                button.setVisibility(View.VISIBLE);
                title.setPadding(dp(6), 0, dp(50), 0);
                button.setOnClickListener(v -> executor.execute(() -> {
                    final boolean ok = RootShell.remount(mount.point, !mount.writable);
                    runOnUiThread(() -> {
                        if (!ok) Utils.showShort(this, "Could not remount " + mount.point);
                        else Haptics.one(this);
                        updateRootMode();
                    });
                }));
            });
        });
    }

    /**
     * Native theme: bars and panels take the colors of the platform's own popup (title strip + body).
     * A real dialog window is drawn off screen and sampled, so no frame or padding comes along.
     */
    private void applyNativeLook() {
        try {
            final android.app.Dialog sample = new android.app.Dialog(this, getCurrentDialogTheme());
            sample.setTitle(" ");
            sample.setContentView(new View(this), new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(120)));
            final View decor = sample.getWindow().getDecorView();
            final View label = sample.findViewById(android.R.id.title);
            if (label == null) return;
            final int width = dp(320);
            decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(dp(600), View.MeasureSpec.AT_MOST));
            final int height = decor.getMeasuredHeight();
            decor.layout(0, 0, width, height);
            final android.graphics.Bitmap shot = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888);
            decor.draw(new android.graphics.Canvas(shot));

            // where the title strip sits inside the window
            View strip = label.getParent() instanceof View && label.getParent() != decor ? (View) label.getParent() : label;
            int top = 0, left = 0;
            for (View v = strip; v != null && v != decor; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
                top += v.getTop();
                left += v.getLeft();
            }
            final int bottom = top + strip.getHeight();
            final int x = Math.min(width - 1, left + strip.getWidth() / 2);
            if (strip.getHeight() < 4 || bottom >= height - 2) return;
            final int stripTop = shot.getPixel(x, top + 2);
            final int stripBottom = shot.getPixel(x, bottom - 3);
            final int body = shot.getPixel(x, bottom + (height - bottom) / 2);
            if ((stripTop >>> 24) < 0xF0 || (body >>> 24) < 0xF0) return;

            final android.graphics.drawable.GradientDrawable bar = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{stripTop, stripBottom});
            for (int id : new int[]{R.id.header, R.id.select_bar, R.id.path_bar, R.id.select_operation,
                    R.id.paste_operation, R.id.settings_header})
                giveLook(id, bar);

            // the window's own background color (the dark blue), drawn alone so no frame is sampled
            int solid = body | 0xFF000000;
            final android.graphics.drawable.Drawable windowBack = decor.getBackground();
            if (windowBack != null && windowBack.getConstantState() != null) {
                final android.graphics.Bitmap probe = android.graphics.Bitmap.createBitmap(40, 40, android.graphics.Bitmap.Config.ARGB_8888);
                final android.graphics.drawable.Drawable copy = windowBack.getConstantState().newDrawable();
                copy.setBounds(0, 0, 40, 40);
                copy.draw(new android.graphics.Canvas(probe));
                if ((probe.getPixel(20, 20) >>> 24) == 0xFF) solid = probe.getPixel(20, 20);
            }
            for (int id : new int[]{R.id.settings_screen, R.id.sidebar}) {
                final View panel = findViewById(id);
                if (panel != null) panel.setBackgroundColor(solid);
            }
            final View root = ((ViewGroup) findViewById(android.R.id.content)).getChildAt(0);
            if (root != null) root.setBackgroundColor(solid);
        } catch (RuntimeException ignored) {
            // the plain native colors stay
        }
    }

    private void giveLook(int id, android.graphics.drawable.Drawable look) {
        final View view = findViewById(id);
        if (view == null || look.getConstantState() == null) return;
        final int left = view.getPaddingLeft(), top = view.getPaddingTop(),
                right = view.getPaddingRight(), bottom = view.getPaddingBottom();
        view.setBackgroundDrawable(look.getConstantState().newDrawable());
        view.setPadding(left, top, right, bottom); // nine-patch padding must not squeeze the bar
    }

    /** Applies the theme chosen in Settings: back to the home page, then rebuild with the new theme. */
    void applyThemeChange() {
        tabController.resetCurrentToHome();
        preferences.getSharedPreferences().edit()
                .putInt(Preferences.THEME_KEY, currentState.theme)
                .putBoolean(Preferences.WALLPAPER_KEY, wallpaperEnabled)
                .commit();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.HONEYCOMB) {
            recreate();
        } else {
            Utils.showShort(this, "relaunch app to apply");
        }
    }

    @Override
    public void onSaveInstanceState(Bundle savedInstanceState) {
        super.onSaveInstanceState(savedInstanceState);
        savedInstanceState.putString(Preferences.FILE_PATH_KEY, currentState.filePath);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (archive != null) archive.checkModified();
        else archives.syncOpenArchives();
    }

    @Override
    protected void onStart() {
        super.onStart();
        galleryTransition = getSharedPreferences(getPackageName(), MODE_PRIVATE).getInt(Preferences.GALLERY_ANIM_KEY, galleryTransition);
        // something copied in another screen (an archive, say) waits here
        if (!PasteController.clipboard.isEmpty()) currentState.changeTo(AppState.Mode.IDLE);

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
        if (currentState.filePath != null && mainListView != null && mainListView.getChildCount() > 0) {
            savedScrollPath = currentState.filePath;
            savedScrollPos = mainListView.getFirstVisiblePosition();
            savedScrollTop = mainListView.getChildAt(0).getTop();
        }
        currentState.changeTo(AppState.Mode.IDLE);
        if (archive != null) return; // the archive viewer keeps no settings, tabs or paths

        var saveEditor = preferences.getSharedPreferences().edit();
        saveEditor.putBoolean(Preferences.TOGGLE_HIDDEN_KEY, allowHiddenFileDisplay);
        saveEditor.putString(Preferences.FILE_PATH_KEY, currentState.filePath);

        saveEditor.putInt(Preferences.SORT_MODE_KEY, currentState.sortMode);
        saveEditor.putBoolean(Preferences.FOLDERS_FIRST_KEY, currentState.foldersFirst);
        saveEditor.putInt(Preferences.RECENTS_DAYS_KEY, recentsDays);
        saveEditor.putInt(Preferences.THEME_KEY, currentState.theme);
        saveEditor.putBoolean(Preferences.ROOT_KEY, rootEnabled);
        saveEditor.putBoolean(Preferences.WALLPAPER_KEY, wallpaperEnabled);
        saveEditor.putBoolean(Preferences.ROUNDED_KEY, roundedCorners);
        saveEditor.putBoolean(Preferences.HAPTICS_KEY, hapticsEnabled);
        saveEditor.putBoolean(Preferences.THUMBNAILS_KEY, thumbnailsEnabled);
        saveEditor.putInt(Preferences.GALLERY_ANIM_KEY, galleryTransition);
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
        navigationController.listItem(path);
    }

    void listItem(final File folder) {
        navigationController.listItem(folder);
    }

    void listItem(final File folder, final boolean record) {
        navigationController.listItem(folder, record);
    }

    void pushHistory(String newPath) {
        navigationController.pushHistory(newPath);
    }

    private boolean goBack() {
        return navigationController.goBack();
    }

    // Directory access and filtering are owned by DirectoryController.
    void updateDirectoryView(final File folder, final int requestId) {
        directoryController.updateDirectoryView(folder, requestId);
    }

    boolean folderAccessible(final File folder) {
        return directoryController.folderAccessible(folder);
    }

    void filter() {
        directoryController.filter();
    }

    // ------------------------------------------------------------ recents

    /** pseudo path used for the Recents list, so tabs, history and refresh treat it like a location */
    static final String RECENTS_PATH = "@recents";
    static final int DEFAULT_RECENTS_DAYS = 7;
    /** files added within this many days show in Recents (will become a setting) */
    int recentsDays = DEFAULT_RECENTS_DAYS;

    private void showRecents(final boolean record) {
        recentsController.show(record);
    }

    // ------------------------------------------------------------ bookmarks

    final ArrayList<String> bookmarks;

    private void loadBookmarks(android.content.SharedPreferences save) {
        bookmarkManager.load(save);
    }

    private void putBookmarks(android.content.SharedPreferences.Editor editor) {
        bookmarkManager.put(editor);
    }

    void toggleBookmark(final File file) {
        bookmarkManager.toggle(file);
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
        if (archive != null && archive.back()) return;
        if (!goBack())
            super.onBackPressed();
    }

    /** Basic themes paint their own flat buttons; Holo and Native keep the platform's raised buttons. */
    public android.content.Context buttonContext() {
        final int theme = currentState.theme;
        if (theme != AppState.Theme.NATIVE)
            return new android.view.ContextThemeWrapper(this, R.style.buttonStyle);
        return this;
    }

    /** Bordered, filled button in the current theme (same look as the old dialog buttons). */
    Button newButton(String text) {
        Button button = new Button(buttonContext());
        button.setText(text);
        button.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18);
        return button;
    }

    /** Highlight for popup list rows: faint while pressed, a little stronger when picked. */
    android.graphics.drawable.Drawable listRowBackground() {
        final int rgb = foregroundColor() & 0x00FFFFFF;
        final android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, new android.graphics.drawable.ColorDrawable(rgb | 0x33000000));
        states.addState(new int[]{android.R.attr.state_selected}, new android.graphics.drawable.ColorDrawable(rgb | 0x26000000));
        states.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(0));
        return states;
    }

    /** Plain text row for popup lists: no box, just a line between rows. */
    public TextView newListRow(CharSequence text) {
        final TextView row = new TextView(this);
        row.setText(text);
        row.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 17);
        styleAsRow(row);
        return row;
    }

    /** gives a TextView the look of a popup list row: text in the middle, highlight when pressed */
    public void styleAsRow(TextView row) {
        row.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 17);
        row.setGravity(android.view.Gravity.CENTER);
        row.setPadding(dp(12), 0, dp(12), 0);
        row.setMinHeight(dp(48));
        row.setClickable(true);
        row.setBackgroundDrawable(listRowBackground());
    }

    /** row style for the two side-by-side choices at the bottom of a popup */
    public void styleAsPairRow(TextView row) {
        styleAsRow(row);
        row.setPadding(dp(6), 0, dp(6), 0);
    }

    /** two choices side by side with a thin line between: cancel on the left, the action on the right */
    public LinearLayout newRowPair(TextView left, TextView right) {
        styleAsPairRow(left);
        styleAsPairRow(right);
        final LinearLayout pair = new LinearLayout(this);
        pair.setOrientation(LinearLayout.HORIZONTAL);
        pair.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        final View line = new View(this);
        line.setBackgroundColor((foregroundColor() & 0x00FFFFFF) | 0x22000000);
        pair.addView(line, new LinearLayout.LayoutParams(1, LinearLayout.LayoutParams.MATCH_PARENT));
        pair.addView(right, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return pair;
    }

    /** a row with centered text and one extra view (checkbox, arrow) at the right edge */
    FrameLayout newTrailingRow(CharSequence text, View trailing) {
        final FrameLayout row = new FrameLayout(this);
        row.setMinimumHeight(dp(48));
        row.setClickable(true);
        row.setBackgroundDrawable(listRowBackground());
        final TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 17);
        label.setGravity(android.view.Gravity.CENTER);
        label.setPadding(dp(40), dp(13), dp(40), dp(13));
        row.addView(label, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.CENTER_VERTICAL));
        final FrameLayout.LayoutParams place = trailing.getLayoutParams() instanceof FrameLayout.LayoutParams
                ? (FrameLayout.LayoutParams) trailing.getLayoutParams()
                : new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        place.gravity = android.view.Gravity.RIGHT | android.view.Gravity.CENTER_VERTICAL;
        place.rightMargin = dp(12);
        row.addView(trailing, place);
        return row;
    }

    /** a thin line, for stacking rows inside popups built elsewhere */
    public View newDivider() {
        final View line = new View(this);
        line.setBackgroundColor((foregroundColor() & 0x00FFFFFF) | 0x22000000);
        line.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
        return line;
    }

    private static final String[] TEXT_ENDINGS = {"txt", "md", "log", "json", "xml", "ini", "cfg", "conf",
            "properties", "yml", "yaml", "csv", "html", "htm", "css", "js", "java", "kt", "py", "sh", "c", "cpp",
            "h", "hpp", "lua", "toml", "gradle", "bat", "smali", "rc", "prop", "tsv", "srt", "lrc"};

    static boolean isTextFile(final File file) {
        final String n = file.getName();
        final int dot = n.lastIndexOf('.');
        if (dot < 0) return false;
        final String ending = n.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
        for (String known : TEXT_ENDINGS) if (known.equals(ending)) return true;
        return false;
    }

    /** a check box: the platform's in the system theme, a flat one everywhere else */
    CheckBox newCheck() {
        return currentState.theme == AppState.Theme.NATIVE ? new CheckBox(this)
                : new com.martinmimigames.simplefileexplorer.view.FlatCheck(this, foregroundColor());
    }

    /** the status bar and the navigation bar take the top bar's and the page's colors */
    void applySystemBars() {
        final android.util.TypedValue v = new android.util.TypedValue();
        int top = 0xFF202020, bottom = 0xFF202020;
        if (getTheme().resolveAttribute(R.attr.background, v, true) && v.type >= android.util.TypedValue.TYPE_FIRST_COLOR_INT
                && v.type <= android.util.TypedValue.TYPE_LAST_COLOR_INT) bottom = top = v.data;
        if (getTheme().resolveAttribute(R.attr.topbarbg, v, true) && v.type >= android.util.TypedValue.TYPE_FIRST_COLOR_INT
                && v.type <= android.util.TypedValue.TYPE_LAST_COLOR_INT) top = v.data;
        SystemBars.color(this, top, bottom);
    }

    /** the viewer shows the pictures of the folder; from Recents it shows the pictures of Recents instead */
    private Intent imageIntent(final File file) {
        final Intent intent = new Intent(this, ImageViewerActivity.class).setData(Uri.fromFile(file));
        if (RECENTS_PATH.equals(currentState.filePath)) {
            final ArrayList<String> paths = new ArrayList<>();
            for (final File f : directoryAdapter.getEntries()) if (ImageViewerActivity.isImage(f)) paths.add(f.getPath());
            intent.putExtra("files", paths.toArray(new String[0]));
        }
        // the order the folder shows right now, not what was last saved
        intent.putExtra("sort", currentState.sortMode);
        intent.putExtra("transition", galleryTransition);
        intent.putExtra("haptics", hapticsEnabled);
        return intent;
    }

    private String savedScrollPath;
    private int savedScrollPos, savedScrollTop;

    /** puts the list back where it was when the screen was left, once its entries are in */
    void restoreScroll(final String path) {
        if (path == null || !path.equals(savedScrollPath)) return;
        savedScrollPath = null;
        mainListView.post(() -> mainListView.setSelectionFromTop(savedScrollPos, savedScrollTop));
    }

    /** opens a file: archives are shown like folders, everything else goes to an app */
    void openFile(final File file) {
        if (!fopen.isRequestDocument && Archives.detect(file) != null)
            startActivity(new Intent(this, ArchiveActivity.class).setData(Uri.fromFile(file)));
        else if (!fopen.isRequestDocument && ImageViewerActivity.isImage(file)) {
            startActivity(imageIntent(file));
        } else if (!fopen.isRequestDocument && isTextFile(file)) {
            startActivity(new Intent(this, TextEditorActivity.class).setData(Uri.fromFile(file)));
        } else if (!fopen.isRequestDocument && Sniff.vagueName(file)) {
            // no usable name: go by what is inside
            switch (Sniff.kind(file)) {
                case Sniff.IMAGE:
                    startActivity(imageIntent(file));
                    break;
                case Sniff.ARCHIVE:
                    startActivity(new Intent(this, ArchiveActivity.class).setData(Uri.fromFile(file)));
                    break;
                case Sniff.TEXT:
                    startActivity(new Intent(this, TextEditorActivity.class).setData(Uri.fromFile(file)));
                    break;
                default:
                    fopen.open(file);
            }
        } else fopen.open(file);
    }

    /** gives a text field made in code the same underline look the layouts get on Basic themes */
    public void styleInput(final android.widget.EditText input) {
        if (currentState.theme == AppState.Theme.NATIVE) return;
        final android.util.TypedValue value = new android.util.TypedValue();
        if (getTheme().resolveAttribute(R.attr.inputbg, value, true) && value.resourceId != 0)
            input.setBackgroundResource(value.resourceId);
        if (getTheme().resolveAttribute(R.attr.inputtext, value, true)) input.setTextColor(value.data);
        if (getTheme().resolveAttribute(R.attr.inputhint, value, true)) input.setHintTextColor(value.data);
        input.setPadding(dp(7), dp(7), dp(7), dp(9));
    }

    public void hapticTick() {
        Haptics.tick(this);
    }

    /** adds a row to a vertical list, with a thin line above it when it is not the first */
    void addListRow(LinearLayout list, View row) {
        if (list.getChildCount() > 0) {
            final View line = new View(this);
            line.setBackgroundColor((foregroundColor() & 0x00FFFFFF) | 0x22000000);
            list.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
        }
        list.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    /** Menu button: label on the left, with a gap around it (set via menuParams). */
    Button newMenuButton(String text) {
        Button button = newButton(text);
        button.setGravity(android.view.Gravity.LEFT | android.view.Gravity.CENTER_VERTICAL);
        button.setPadding(dp(16), 0, dp(16), 0);
        return button;
    }

    LinearLayout.LayoutParams menuParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(46));
        lp.setMargins(dp(8), dp(1), dp(8), dp(1));
        return lp;
    }

    public int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    // Tab state and sidebar UI are owned by TabController.
    private void loadTabs(android.content.SharedPreferences save) {
        tabController.loadTabs(save);
    }

    private void putTabs(android.content.SharedPreferences.Editor editor) {
        tabController.putTabs(editor);
    }

    void setSettingsVisible(final boolean visible) {
        tabController.setSettingsVisible(visible);
    }

    String titleFor(final String shown) {
        if (archive == null) return shown;
        archive.checkModified();
        return archive.title();
    }

    void setSidebarVisible(final boolean visible) {
        if (archive != null) return;
        tabController.setSidebarVisible(visible);
    }

    @Override
    public boolean dispatchTouchEvent(final MotionEvent ev) {
        final int touch = archive != null ? TabController.TOUCH_NORMAL : tabController.handleTouchEvent(ev);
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

    void showHome() {
        showHome(true);
    }

    void showHome(boolean record) {
        navigationController.showHome(record);
    }

    public int foregroundColor() {
        final TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(R.attr.foreground, tv, true)
                && tv.type >= TypedValue.TYPE_FIRST_COLOR_INT && tv.type <= TypedValue.TYPE_LAST_COLOR_INT)
            return tv.data;
        if (tv.resourceId != 0) {
            try {
                return getResources().getColorStateList(tv.resourceId).getDefaultColor();
            } catch (Resources.NotFoundException ignored) {
            }
        }
        return 0xFFEDEDED;
    }

    void setIcon(int id, int type, int color) {
        ((ImageView) findViewById(id)).setImageDrawable(new IconDrawable(type, color));
    }

    private void setupIcons() {
        final int c = foregroundColor();
        setIcon(R.id.sidebar_button, IconDrawable.HOME, c);
        setIcon(R.id.search_button, IconDrawable.SEARCH, c);
        setIcon(R.id.menu_button, IconDrawable.MORE, c);
        setIcon(R.id.settings_back, IconDrawable.ARROW_BACK, c);
        setIcon(R.id.select_cancel, IconDrawable.CLOSE, c);
        setIcon(R.id.select_all, IconDrawable.SELECT_ALL, c);
        setIcon(R.id.select_range, IconDrawable.RANGE, c);
        setIcon(R.id.select_invert, IconDrawable.INVERT, c);
        setIcon(R.id.icon_copy, IconDrawable.COPY, c);
        setIcon(R.id.icon_move, IconDrawable.MOVE, c);
        setIcon(R.id.icon_rename, IconDrawable.RENAME, c);
        setIcon(R.id.icon_delete, IconDrawable.DELETE, c);
        setIcon(R.id.icon_more, IconDrawable.MORE, c);
        setIcon(R.id.path_edit_button, IconDrawable.RENAME, c);
        setIcon(R.id.icon_paste, IconDrawable.PASTE, c);
        setIcon(R.id.icon_cancel, IconDrawable.CLOSE, c);
    }

    void buildPathBar(String path) {
        pathBarController.build(archives.toVirtual(path));
    }

    /** header state for a real folder: menu button back in place, path editing available, hidden icons dimmed */
    void applyFolderChrome() {
        setMenuSlot(true);
        findViewById(R.id.menu_button).setVisibility(View.VISIBLE);
        findViewById(R.id.path_edit_button).setVisibility(View.VISIBLE);
        directoryAdapter.setDimHidden(true);
    }

    /** Recents has no menu, so the search button slides into the menu button's place */
    void setMenuSlot(final boolean present) {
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
        bookmarkManager.set(files, on);
    }

    void fadeIn(final View view) {
        final AlphaAnimation fade = new AlphaAnimation(0f, 1f);
        fade.setDuration(140);
        view.startAnimation(fade);
    }

    /** search box goes back to the title; the button becomes a magnifier again */
    void closeSearch() {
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

    void showListMenu() {
        menuController.showListMenu();
    }

    void showMoreDialog() {
        menuController.showMoreDialog();
    }

    private void setupPasteMenu() {
        pasteController.setup();
    }

    void setViewVisibility(int id, int visibility) {
        runOnUiThread(() -> {
            findViewById(id).setVisibility(visibility);
            if (id == R.id.select_operation || id == R.id.paste_operation) updateBottomSpace();
        });
    }

    /** The selection / paste bar sits over the bottom of the screen, so the list and home page end above it. */
    private void updateBottomSpace() {
        final View select = findViewById(R.id.select_operation);
        final View paste = findViewById(R.id.paste_operation);
        final View bar = select.getVisibility() == View.VISIBLE ? select
                : paste.getVisibility() == View.VISIBLE ? paste : null;
        int height = 0;
        if (bar != null) {
            bar.measure(View.MeasureSpec.makeMeasureSpec(getResources().getDisplayMetrics().widthPixels, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            height = bar.getMeasuredHeight();
        }
        for (int id : new int[]{R.id.list_scroll, R.id.home_scroll}) {
            final View view = findViewById(id);
            final android.widget.RelativeLayout.LayoutParams params =
                    (android.widget.RelativeLayout.LayoutParams) view.getLayoutParams();
            params.bottomMargin = height;
            view.setLayoutParams(params);
        }
    }

    /**
     * Copies the selected file's file path and place in clipboard.
     */
    void copyFilePath() {
        Utils.copyText(this, currentSelectedFiles.get(0).getAbsolutePath());
        Utils.showShort(this, "copied");
        currentState.changeTo(AppState.Mode.IDLE);
    }

    File[] getSelectedFiles() {
        return currentSelectedFiles.toArray(new File[0]);
    }


}
