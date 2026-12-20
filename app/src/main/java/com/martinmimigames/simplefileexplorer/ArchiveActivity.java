package com.martinmimigames.simplefileexplorer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.martinmimigames.simplefileexplorer.view.IconDrawable;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;

/**
 * Archive manager. The archive is unpacked into a working folder; changes are made there and only
 * written into the archive when Save is pressed. Other apps can open it with VIEW.
 */
public class ArchiveActivity extends Activity {
    private File source;          // the archive that gets opened and saved to
    private Archives.Format format;
    private boolean editable;
    private boolean modified;
    private boolean loading = true;
    private File work;            // unpacked copy
    private File current;         // folder being shown
    private final ArrayList<File> entries = new ArrayList<>();
    private ListView listView;
    private TextView title, path, status;
    private BaseAdapter adapter;
    private int foreground, background;
    private File openedText;
    private long openedStamp;

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        applySavedTheme();
        super.onCreate(savedInstanceState);
        final Intent intent = getIntent();
        final Uri uri = intent == null ? null : intent.getData();
        if (uri == null) {
            finish();
            return;
        }
        try {
            if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
                source = new File(uri.getPath());
            } else {
                source = copyIncoming(uri);
            }
        } catch (IOException | RuntimeException e) {
            Toast.makeText(this, "Could not open the archive", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        format = Archives.detect(source);
        if (format == null) {
            Toast.makeText(this, "Not a supported archive", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        editable = format.writable && "file".equals(uri.getScheme()) && source.canWrite();
        work = new File(getCacheDir(), "manager/" + Long.toHexString(System.nanoTime()));
        current = work;
        buildUi();
        unpack();
    }

    private File copyIncoming(final Uri uri) throws IOException {
        String name = uri.getLastPathSegment() == null ? "archive" : uri.getLastPathSegment();
        final int slash = name.lastIndexOf('/');
        if (slash >= 0) name = name.substring(slash + 1);
        try {
            final android.database.Cursor c = getContentResolver().query(uri, new String[]{"_display_name"}, null, null, null);
            if (c != null) {
                try {
                    if (c.moveToFirst() && c.getString(0) != null) name = c.getString(0);
                } finally {
                    c.close();
                }
            }
        } catch (RuntimeException ignored) {
        }
        final File dir = new File(getCacheDir(), "incoming");
        dir.mkdirs();
        final File out = new File(dir, name);
        final InputStream in = getContentResolver().openInputStream(uri);
        if (in == null) throw new IOException("no data");
        try {
            final OutputStream os = new FileOutputStream(out);
            try {
                final byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            } finally {
                os.close();
            }
        } finally {
            in.close();
        }
        return out;
    }

    private void applySavedTheme() {
        final SharedPreferences prefs = getSharedPreferences(getPackageName(), MODE_PRIVATE);
        switch (prefs.getInt(Preferences.THEME_KEY, AppState.Theme.BASIC_DARK)) {
            case AppState.Theme.BASIC_LIGHT: setTheme(R.style.app_theme_light); break;
            case AppState.Theme.AMOLED: setTheme(R.style.app_theme_amoled); break;
            case AppState.Theme.NATIVE: setTheme(R.style.app_theme_system); break;
            default: setTheme(R.style.app_theme_default);
        }
    }

    private int color(int attr, int fallback) {
        final TypedValue value = new TypedValue();
        if (getTheme().resolveAttribute(attr, value, true)
                && value.type >= TypedValue.TYPE_FIRST_COLOR_INT && value.type <= TypedValue.TYPE_LAST_COLOR_INT)
            return value.data;
        return fallback;
    }

    private ImageView icon(final int kind, final View.OnClickListener click) {
        final ImageView v = new ImageView(this);
        v.setImageDrawable(new IconDrawable(kind, foreground));
        v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        v.setPadding(dp(14), dp(14), dp(14), dp(14));
        v.setOnClickListener(click);
        return v;
    }

    private void buildUi() {
        foreground = color(R.attr.foreground, color(android.R.attr.textColorPrimary, 0xFFEEEEEE));
        background = color(R.attr.background, color(android.R.attr.colorBackground, 0xFF202020));

        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background | 0xFF000000);

        final LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(0, 0, dp(4), 0);
        bar.setBackgroundColor((foreground & 0x00FFFFFF) | 0x18000000);
        bar.addView(icon(IconDrawable.CLOSE, v -> onBackPressed()), new LinearLayout.LayoutParams(dp(52), dp(52)));

        title = new TextView(this);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        title.setTextColor(foreground);
        title.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(title, new LinearLayout.LayoutParams(0, dp(52), 1f));
        if (editable) {
            bar.addView(icon(IconDrawable.SAVE, v -> save(null)), new LinearLayout.LayoutParams(dp(52), dp(52)));
        } else {
            final TextView ro = new TextView(this);
            ro.setText("RO");
            ro.setTextColor(0xFFE04040);
            ro.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            ro.setGravity(Gravity.CENTER);
            bar.addView(ro, new LinearLayout.LayoutParams(dp(40), dp(52)));
        }
        bar.addView(icon(IconDrawable.MENU, v -> showMenu()), new LinearLayout.LayoutParams(dp(52), dp(52)));
        root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        path = new TextView(this);
        path.setSingleLine(true);
        path.setEllipsize(TextUtils.TruncateAt.START);
        path.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        path.setTextColor((foreground & 0x00FFFFFF) | 0xB0000000);
        path.setPadding(dp(14), dp(8), dp(14), dp(8));
        root.addView(path);

        if (!editable) {
            final TextView banner = new TextView(this);
            banner.setText("Read Only!");
            banner.setTextColor(0xFFE53935);
            banner.setTypeface(null, android.graphics.Typeface.BOLD);
            banner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            banner.setPadding(dp(14), 0, dp(14), dp(6));
            root.addView(banner);
        }

        status = new TextView(this);
        status.setTextColor(foreground);
        status.setPadding(dp(14), dp(10), dp(14), dp(10));
        status.setText("Opening…");
        root.addView(status);

        listView = new ListView(this);
        listView.setDivider(null);
        listView.setVerticalScrollBarEnabled(false);
        listView.setCacheColorHint(0);
        adapter = new BaseAdapter() {
            @Override public int getCount() { return entries.size(); }
            @Override public Object getItem(int i) { return entries.get(i); }
            @Override public long getItemId(int i) { return i; }

            @Override
            public View getView(int i, View old, ViewGroup parent) {
                final File f = entries.get(i);
                final LinearLayout row = new LinearLayout(ArchiveActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(14), dp(12), dp(24), dp(12));
                final TextView name = new TextView(ArchiveActivity.this);
                name.setSingleLine(true);
                name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                name.setTextColor(foreground);
                name.setText(f.isDirectory() ? f.getName() + "/" : f.getName());
                if (f.isDirectory()) name.setTypeface(null, android.graphics.Typeface.BOLD);
                row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                if (f.isFile()) {
                    final TextView size = new TextView(ArchiveActivity.this);
                    size.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    size.setTextColor((foreground & 0x00FFFFFF) | 0xA0000000);
                    size.setText(FileOperation.getReadableMemorySize(f.length()));
                    row.addView(size);
                }
                return row;
            }
        };
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((p, v, i, id) -> {
            final File f = entries.get(i);
            if (f.isDirectory()) show(f);
            else itemMenu(f);
        });
        listView.setOnItemLongClickListener((p, v, i, id) -> {
            itemMenu(entries.get(i));
            return true;
        });
        final android.widget.FrameLayout body = new android.widget.FrameLayout(this);
        body.addView(listView, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final com.martinmimigames.simplefileexplorer.view.PersistentScrollbar bar2 =
                new com.martinmimigames.simplefileexplorer.view.PersistentScrollbar(this);
        body.addView(bar2, new android.widget.FrameLayout.LayoutParams(dp(20), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.RIGHT));
        bar2.attachTo(listView);
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        updateTitle();
    }

    private void updateTitle() {
        title.setText((modified ? "*" : "") + source.getName());
        final String rel = current == null || work == null ? "" : current.getPath().substring(work.getPath().length());
        path.setText(rel.isEmpty() ? "/" : rel);
    }

    private void unpack() {
        new Thread(() -> {
            String problem = null;
            try {
                Archives.extract(source, work, null);
            } catch (IOException | RuntimeException e) {
                problem = e.getMessage() == null ? "Could not open the archive" : e.getMessage();
            }
            final String error = problem;
            runOnUiThread(() -> {
                if (error != null) {
                    Toast.makeText(this, error, Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                loading = false;
                show(work);
            });
        }).start();
    }

    private void show(final File folder) {
        current = folder;
        final File[] list = folder.listFiles();
        entries.clear();
        if (list != null) {
            Arrays.sort(list, new Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
                    return a.getName().toLowerCase(Locale.ROOT).compareTo(b.getName().toLowerCase(Locale.ROOT));
                }
            });
            entries.addAll(Arrays.asList(list));
        }
        status.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
        status.setText(loading ? "Opening…" : "Empty");
        adapter.notifyDataSetChanged();
        updateTitle();
    }

    // ------------------------------------------------------------ actions

    private void markModified() {
        modified = true;
        show(current);
    }

    private void itemMenu(final File item) {
        final ArrayList<String> names = new ArrayList<>();
        final ArrayList<Runnable> acts = new ArrayList<>();
        if (item.isFile() && MainActivity.isTextFile(item)) {
            names.add("Open");
            acts.add(() -> {
                openedText = item;
                openedStamp = item.lastModified();
                startActivity(new Intent(this, TextEditorActivity.class).setData(Uri.fromFile(item)));
            });
        }
        names.add("Extract");
        acts.add(() -> extractItem(item));
        if (editable) {
            names.add("Rename");
            acts.add(() -> ask("Rename", item.getName(), name -> {
                if (!FileOperation.rename(item, new File(item.getParentFile(), name)))
                    toast("Could not rename");
                else markModified();
            }));
            names.add("Delete");
            acts.add(() -> {
                FileOperation.delete(item);
                markModified();
            });
        }
        new AlertDialog.Builder(this).setTitle(item.getName())
                .setItems(names.toArray(new CharSequence[0]), (d, which) -> acts.get(which).run()).show();
    }

    private void showMenu() {
        if (loading) return;
        final ArrayList<String> names = new ArrayList<>();
        final ArrayList<Runnable> acts = new ArrayList<>();
        names.add("Extract all");
        acts.add(this::extractAll);
        if (editable) {
            names.add("New folder");
            acts.add(() -> ask("New folder", "", name -> {
                final File f = new File(current, name);
                if (f.exists() || !f.mkdirs()) toast("Could not create folder");
                else markModified();
            }));
            names.add("Add files");
            acts.add(() -> {
                final Intent pick = new Intent(Intent.ACTION_GET_CONTENT).setType("*/*");
                pick.addCategory(Intent.CATEGORY_OPENABLE);
                if (android.os.Build.VERSION.SDK_INT >= 18) pick.putExtra("android.intent.extra.ALLOW_MULTIPLE", true);
                try {
                    startActivityForResult(Intent.createChooser(pick, "Add files"), 7);
                } catch (RuntimeException e) {
                    toast("No app to pick files");
                }
            });
        }
        new AlertDialog.Builder(this)
                .setItems(names.toArray(new CharSequence[0]), (d, which) -> acts.get(which).run()).show();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request != 7 || result != RESULT_OK || data == null) return;
        final ArrayList<Uri> uris = new ArrayList<>();
        if (data.getData() != null) uris.add(data.getData());
        if (android.os.Build.VERSION.SDK_INT >= 16 && data.getClipData() != null)
            for (int i = 0; i < data.getClipData().getItemCount(); i++) uris.add(data.getClipData().getItemAt(i).getUri());
        final File target = current;
        new Thread(() -> {
            int added = 0;
            for (Uri uri : uris) {
                try {
                    final File copy = "file".equals(uri.getScheme()) ? new File(uri.getPath()) : copyIncoming(uri);
                    if (FileOperation.copy(copy, new File(target, copy.getName()))) added++;
                } catch (IOException | RuntimeException ignored) {
                }
            }
            final int count = added;
            runOnUiThread(() -> {
                toast(count + " added");
                if (count > 0) markModified();
            });
        }).start();
    }

    private interface Named {
        void run(String name);
    }

    private void ask(final String heading, final String initial, final Named done) {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(initial);
        new AlertDialog.Builder(this).setTitle(heading).setView(input)
                .setPositiveButton("OK", (d, w) -> {
                    final String name = input.getText().toString().trim();
                    if (name.length() == 0 || name.contains("/")) toast("Invalid name");
                    else done.run(name);
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void toast(final String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    private File outputParent() {
        final File parent = source.getParentFile();
        if (parent != null && parent.canWrite() && !source.getPath().startsWith(getCacheDir().getPath()))
            return parent;
        final File download = new File(android.os.Environment.getExternalStorageDirectory(), "Download");
        download.mkdirs();
        return download;
    }

    private void extractAll() {
        final File dest = Archives.freeFolder(outputParent(), Archives.baseName(source));
        new Thread(() -> {
            String problem = null;
            try {
                Archives.extract(source, dest, null);
            } catch (IOException | RuntimeException e) {
                problem = e.getMessage() == null ? "Extract failed" : e.getMessage();
            }
            final String error = problem;
            runOnUiThread(() -> toast(error != null ? error : "Extracted to " + dest.getName()));
        }).start();
    }

    private void extractItem(final File item) {
        final File dest = outputParent();
        new Thread(() -> {
            final boolean ok = FileOperation.copy(item, new File(dest, item.getName()));
            runOnUiThread(() -> toast(ok ? "Extracted to " + dest.getName() : "Extract failed"));
        }).start();
    }

    // ------------------------------------------------------------ saving

    private void save(final Runnable after) {
        if (!editable || loading) return;
        final File[] items = work.listFiles();
        final ArrayList<File> list = new ArrayList<>();
        if (items != null) list.addAll(Arrays.asList(items));
        if (format == Archives.Format.GZ && (list.size() != 1 || !list.get(0).isFile())) {
            toast("A .gz can hold one file only");
            return;
        }
        new Thread(() -> {
            String problem = null;
            final File temp = new File(source.getParentFile(), source.getName() + ".tmp");
            try {
                Archives.compress(list, temp, format, null);
                if (!temp.renameTo(source)) throw new IOException("Could not replace the archive");
            } catch (IOException | RuntimeException e) {
                temp.delete();
                problem = e.getMessage() == null ? "Could not save" : e.getMessage();
            }
            final String error = problem;
            runOnUiThread(() -> {
                if (error != null) {
                    toast("Not saved: " + error);
                    return;
                }
                modified = false;
                updateTitle();
                toast("Saved");
                if (after != null) after.run();
            });
        }).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // a file edited in the text editor changes the working copy
        if (openedText != null) {
            if (openedText.lastModified() != openedStamp) {
                modified = true;
                updateTitle();
            }
            openedText = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (!loading && current != null && !current.equals(work)) {
            show(current.getParentFile());
            return;
        }
        if (!modified) {
            super.onBackPressed();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Unsaved changes")
                .setItems(new CharSequence[]{"Save", "Discard", "Keep editing"}, (d, which) -> {
                    if (which == 0) save(this::finish);
                    else if (which == 1) finish();
                }).show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (isFinishing() && work != null) new Thread(() -> FileOperation.delete(work)).start();
    }
}
