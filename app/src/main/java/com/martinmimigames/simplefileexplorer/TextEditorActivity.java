package com.martinmimigames.simplefileexplorer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** A plain text editor. Other apps can open it with VIEW or EDIT; read-only files cannot be changed. */
public class TextEditorActivity extends Activity {
    private static final int MAX_BYTES = 2 * 1024 * 1024;

    private File file;
    private Uri uri;
    private boolean editable;
    private boolean modified;
    private boolean loading = true;
    private boolean bom;
    private String lineEnd = "\n";

    private EditText edit;
    private TextView title;
    private String name = "Untitled";

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        applySavedTheme();
        super.onCreate(savedInstanceState);

        final Intent intent = getIntent();
        uri = intent == null ? null : intent.getData();
        if (uri == null) {
            finish();
            return;
        }
        if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
            file = new File(uri.getPath());
            name = file.getName();
            editable = file.isFile() && file.canWrite();
        } else {
            name = uri.getLastPathSegment() == null ? name : uri.getLastPathSegment();
            editable = intent != null && (Intent.ACTION_EDIT.equals(intent.getAction())
                    || (intent.getFlags() & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0);
        }

        buildUi();
        load();
    }

    /** the same theme choice the file list uses (wallpaper mode is left out here) */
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

    private void buildUi() {
        final int foreground = color(R.attr.foreground, color(android.R.attr.textColorPrimary, 0xFFEEEEEE));
        final int background = color(R.attr.background, color(android.R.attr.colorBackground, 0xFF202020));

        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background | 0xFF000000);

        final LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(0, 0, dp(4), 0);
        bar.setBackgroundColor((foreground & 0x00FFFFFF) | 0x18000000);

        final android.widget.ImageView close = new android.widget.ImageView(this);
        close.setImageDrawable(new com.martinmimigames.simplefileexplorer.view.IconDrawable(
                com.martinmimigames.simplefileexplorer.view.IconDrawable.CLOSE, foreground));
        close.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        close.setPadding(dp(14), dp(14), dp(14), dp(14));
        close.setOnClickListener(v -> onBackPressed());
        bar.addView(close, new LinearLayout.LayoutParams(dp(52), dp(52)));

        title = new TextView(this);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        title.setTextColor(foreground);
        title.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(title, new LinearLayout.LayoutParams(0, dp(52), 1f));
        if (editable) {
            final android.widget.ImageView saveIcon = new android.widget.ImageView(this);
            saveIcon.setImageDrawable(new com.martinmimigames.simplefileexplorer.view.IconDrawable(
                    com.martinmimigames.simplefileexplorer.view.IconDrawable.SAVE, foreground));
            saveIcon.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
            saveIcon.setPadding(dp(14), dp(14), dp(14), dp(14));
            saveIcon.setOnClickListener(v -> save(null));
            bar.addView(saveIcon, new LinearLayout.LayoutParams(dp(52), dp(52)));
        } else {
            final TextView readOnly = new TextView(this);
            readOnly.setText("RO");
            readOnly.setTextColor(0xFFE04040);
            readOnly.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            readOnly.setGravity(Gravity.CENTER);
            bar.addView(readOnly, new LinearLayout.LayoutParams(dp(52), dp(52)));
        }
        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        edit = new EditText(this);
        edit.setBackgroundColor(0);
        edit.setGravity(Gravity.TOP | Gravity.LEFT);
        edit.setTypeface(Typeface.MONOSPACE);
        edit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        edit.setTextColor(foreground);
        edit.setHintTextColor((foreground & 0x00FFFFFF) | 0x66000000);
        edit.setPadding(dp(12), dp(8), dp(12), dp(8));
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        edit.setHorizontallyScrolling(false);
        if (!editable) {
            edit.setKeyListener(null); // read-only files cannot be changed
            edit.setCursorVisible(false);
            if (Build.VERSION.SDK_INT >= 11) edit.setTextIsSelectable(true);
        }
        edit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (!loading && !modified) {
                    modified = true;
                    updateTitle();
                }
            }
        });
        final android.widget.FrameLayout body = new android.widget.FrameLayout(this);
        body.addView(edit, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final com.martinmimigames.simplefileexplorer.view.TextScrollbar scrollbar =
                new com.martinmimigames.simplefileexplorer.view.TextScrollbar(this);
        body.addView(scrollbar, new android.widget.FrameLayout.LayoutParams(
                dp(20), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.RIGHT));
        scrollbar.attachTo(edit);
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        updateTitle();
    }

    private void updateTitle() {
        title.setText((modified ? "* " : "") + name);
    }

    private InputStream open() throws IOException {
        if (file != null) return new FileInputStream(file);
        final InputStream in = getContentResolver().openInputStream(uri);
        if (in == null) throw new IOException("Could not open the file");
        return in;
    }

    private void load() {
        new Thread(() -> {
            String text = null;
            String problem = null;
            try {
                final InputStream in = open();
                try {
                    final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    final byte[] buf = new byte[16384];
                    int len;
                    while ((len = in.read(buf)) > 0) {
                        bytes.write(buf, 0, len);
                        if (bytes.size() > MAX_BYTES) throw new IOException("File is too large to edit (over 2 MB)");
                    }
                    final byte[] data = bytes.toByteArray();
                    int start = 0;
                    if (data.length >= 3 && (data[0] & 0xFF) == 0xEF && (data[1] & 0xFF) == 0xBB && (data[2] & 0xFF) == 0xBF) {
                        bom = true;
                        start = 3;
                    }
                    text = new String(data, start, data.length - start, "UTF-8");
                } finally {
                    in.close();
                }
            } catch (IOException | RuntimeException e) {
                problem = e.getMessage() == null ? "Could not read the file" : e.getMessage();
            }
            final String loaded = text;
            final String error = problem;
            runOnUiThread(() -> {
                if (error != null) {
                    Toast.makeText(this, error, Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                String shown = loaded;
                if (shown.contains("\r\n")) {
                    lineEnd = "\r\n";
                    shown = shown.replace("\r\n", "\n");
                }
                edit.setText(shown);
                loading = false;
            });
        }).start();
    }

    /** writes the text back; then runs after (on the screen thread) when it worked */
    private void save(final Runnable after) {
        if (!editable) return;
        String text = edit.getText().toString();
        if (!"\n".equals(lineEnd)) text = text.replace("\n", lineEnd);
        final String content = text;
        new Thread(() -> {
            String problem = null;
            try {
                final OutputStream out = file != null
                        ? new FileOutputStream(file)
                        : getContentResolver().openOutputStream(uri, "wt");
                if (out == null) throw new IOException("Could not open the file for writing");
                try {
                    if (bom) out.write(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
                    out.write(content.getBytes("UTF-8"));
                } finally {
                    out.close();
                }
            } catch (IOException | RuntimeException e) {
                problem = e.getMessage() == null ? "Could not save" : e.getMessage();
            }
            final String error = problem;
            runOnUiThread(() -> {
                if (error != null) {
                    Toast.makeText(this, "Not saved: " + error, Toast.LENGTH_LONG).show();
                    return;
                }
                modified = false;
                updateTitle();
                Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show();
                if (after != null) after.run();
            });
        }).start();
    }

    @Override
    public void onBackPressed() {
        if (!modified) {
            super.onBackPressed();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Unsaved changes")
                .setItems(new CharSequence[]{"Save", "Discard", "Keep editing"}, (dialog, which) -> {
                    if (which == 0) save(this::finish);
                    else if (which == 1) finish();
                })
                .show();
    }
}
