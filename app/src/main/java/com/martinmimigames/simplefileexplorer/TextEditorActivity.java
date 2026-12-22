package com.martinmimigames.simplefileexplorer;

import android.app.Activity;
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
    private static final int MAX_BYTES = 16 * 1024 * 1024;
    /** the file is held in pages of about this many bytes, cut at line ends, so only one page is ever laid out */
    private static final int PAGE_BYTES = 6 * 1024;

    private File file;
    private Uri uri;
    private boolean editable;
    private boolean modified;
    private boolean loading = true;
    private byte[] bomBytes = new byte[0];
    private String charset = "UTF-8";
    private final java.util.ArrayList<String> pages = new java.util.ArrayList<>();
    /** whether the page was followed by a newline in the file (the newline is not shown in the page) */
    private final java.util.ArrayList<Boolean> newlineAfter = new java.util.ArrayList<>();
    private android.widget.ListView listView;
    private PageAdapter adapter;
    private int textColor;
    private float textSize = 14f;
    private String lineEnd = "\n";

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
        textColor = foreground;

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

        // the file is a list of pages, so scrolling is one continuous list and only visible pages are laid out
        listView = new android.widget.ListView(this) {
            /** a tap or the cursor asks to be shown: scroll only when it is really off screen, and only as far as needed */
            @Override
            public boolean requestChildRectangleOnScreen(View child, android.graphics.Rect rect, boolean immediate) {
                final int top = child.getTop() + rect.top, bottom = child.getTop() + rect.bottom, h = getHeight();
                if (top >= 0 && bottom <= h) return false;
                final int by = top < 0 || bottom - top > h ? top : bottom - h;
                setSelectionFromTop(getPositionForView(child), child.getTop() - by);
                return true;
            }
        };
        listView.setDivider(null);
        listView.setVerticalScrollBarEnabled(false); // the draggable bar below is the only scrollbar
        listView.setFastScrollEnabled(false);
        listView.setCacheColorHint(0);
        listView.setItemsCanFocus(true);
        listView.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        adapter = new PageAdapter();
        listView.setAdapter(adapter);

        final SharedPreferences prefs = getSharedPreferences(getPackageName(), MODE_PRIVATE);
        textSize = prefs.getFloat("editor_text_size", 14f);
        // two fingers pinching change the text size
        final android.view.ScaleGestureDetector pinch = Build.VERSION.SDK_INT < 8 ? null
                : new android.view.ScaleGestureDetector(this, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(android.view.ScaleGestureDetector detector) {
                        final float next = Math.max(8f, Math.min(40f, textSize * detector.getScaleFactor()));
                        if (Math.abs(next - textSize) >= 0.25f) {
                            textSize = next;
                            adapter.notifyDataSetChanged();
                        }
                        return true;
                    }

                    @Override
                    public void onScaleEnd(android.view.ScaleGestureDetector detector) {
                        prefs.edit().putFloat("editor_text_size", textSize).commit();
                    }
                });
        final android.widget.FrameLayout body = new android.widget.FrameLayout(this) {
            @Override
            public boolean dispatchTouchEvent(android.view.MotionEvent event) {
                if (pinch != null) {
                    pinch.onTouchEvent(event);
                    if (pinch.isInProgress() || event.getPointerCount() > 1) return true;
                }
                return super.dispatchTouchEvent(event);
            }
        };
        body.addView(listView, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final com.martinmimigames.simplefileexplorer.view.PersistentScrollbar scrollbar =
                new com.martinmimigames.simplefileexplorer.view.PersistentScrollbar(this);
        body.addView(scrollbar, new android.widget.FrameLayout.LayoutParams(
                dp(20), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.RIGHT));
        scrollbar.attachTo(listView);
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        SystemBars.color(this, color(R.attr.topbarbg, background), background);
        updateTitle();
    }

    private final class PageAdapter extends android.widget.BaseAdapter {
        @Override
        public int getCount() {
            return pages.size();
        }

        @Override
        public Object getItem(int position) {
            return pages.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(final int position, View convert, ViewGroup parent) {
            final TextView view;
            if (convert != null) {
                view = (TextView) convert;
            } else if (editable) {
                final EditText input = new EditText(TextEditorActivity.this);
                input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                input.addTextChangedListener(new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                    }

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                    }

                    @Override
                    public void afterTextChanged(Editable s) {
                        if (input.getTag() == null) return; // being filled in, not edited
                        final int at = (Integer) input.getTag();
                        if (at < pages.size()) pages.set(at, s.toString());
                        if (!modified) {
                            modified = true;
                            updateTitle();
                        }
                    }
                });
                view = input;
            } else {
                view = new TextView(TextEditorActivity.this);
                if (Build.VERSION.SDK_INT >= 11) view.setTextIsSelectable(true);
            }
            view.setBackgroundColor(0);
            view.setTypeface(Typeface.MONOSPACE);
            view.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize);
            view.setTextColor(textColor);
            view.setPadding(dp(12), dp(2), dp(24), dp(2));
            view.setGravity(Gravity.TOP | Gravity.LEFT);
            view.setTag(null); // fill in without counting it as an edit
            // a view that already shows this text keeps it, so the cursor stays where it was tapped
            final String wanted = pages.get(position);
            if (!wanted.contentEquals(view.getText())) view.setText(wanted);
            view.setTag(position);
            return view;
        }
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
            final java.util.ArrayList<String> loadedPages = new java.util.ArrayList<>();
            final java.util.ArrayList<Boolean> loadedNewlines = new java.util.ArrayList<>();
            String problem = null;
            try {
                final InputStream in = open();
                try {
                    final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    final byte[] buf = new byte[65536];
                    int len;
                    while ((len = in.read(buf)) > 0) {
                        bytes.write(buf, 0, len);
                        if (bytes.size() > MAX_BYTES) throw new IOException("File is too large to edit (over 16 MB)");
                    }
                    final byte[] data = bytes.toByteArray();
                    int start = 0;
                    final boolean le = data.length >= 2 && (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xFE;
                    final boolean be = data.length >= 2 && (data[0] & 0xFF) == 0xFE && (data[1] & 0xFF) == 0xFF;
                    if (le || be) {
                        charset = le ? "UTF-16LE" : "UTF-16BE";
                        bomBytes = new byte[]{data[0], data[1]};
                        start = 2;
                    } else {
                        // text has no zero bytes; anything else is not something to edit as text
                        final int probe = Math.min(data.length, 8192);
                        for (int i = 0; i < probe; i++)
                            if (data[i] == 0) throw new IOException("This is a binary file, not text");
                        if (data.length >= 3 && (data[0] & 0xFF) == 0xEF && (data[1] & 0xFF) == 0xBB && (data[2] & 0xFF) == 0xBF) {
                            bomBytes = new byte[]{data[0], data[1], data[2]};
                            start = 3;
                        }
                    }
                    String text;
                    try {
                        text = java.nio.charset.Charset.forName(charset).newDecoder()
                                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                                .decode(java.nio.ByteBuffer.wrap(data, start, data.length - start)).toString();
                    } catch (java.nio.charset.CharacterCodingException e) {
                        // not valid UTF-8: older single-byte text, shown (and saved) as ISO-8859-1
                        charset = "ISO-8859-1";
                        text = new String(data, start, data.length - start, charset);
                    }
                    if (text.contains("\r\n")) {
                        lineEnd = "\r\n";
                        text = text.replace("\r\n", "\n");
                    }
                    // cut into pages at line ends
                    int from = 0;
                    while (from < text.length()) {
                        int to = Math.min(text.length(), from + PAGE_BYTES);
                        if (to < text.length()) {
                            final int cut = text.lastIndexOf('\n', to - 1) + 1;
                            if (cut > from) to = cut;
                        }
                        final String part = text.substring(from, to);
                        final boolean newline = part.endsWith("\n");
                        loadedPages.add(newline ? part.substring(0, part.length() - 1) : part);
                        loadedNewlines.add(newline);
                        from = to;
                    }
                    if (loadedPages.isEmpty()) {
                        loadedPages.add("");
                        loadedNewlines.add(false);
                    }
                } finally {
                    in.close();
                }
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                problem = e instanceof OutOfMemoryError ? "Not enough memory for this file"
                        : (e.getMessage() == null ? "Could not read the file" : e.getMessage());
            }
            final String error = problem;
            runOnUiThread(() -> {
                if (error != null) {
                    Toast.makeText(this, error, Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                pages.clear();
                pages.addAll(loadedPages);
                newlineAfter.clear();
                newlineAfter.addAll(loadedNewlines);
                loading = false;
                adapter.notifyDataSetChanged();
            });
        }).start();
    }

    /** writes the whole file back; then runs after (on the screen thread) when it worked */
    private void save(final Runnable after) {
        if (!editable || loading) return;
        final java.util.ArrayList<String> snapshot = new java.util.ArrayList<>(pages);
        final java.util.ArrayList<Boolean> newlines = new java.util.ArrayList<>(newlineAfter);
        new Thread(() -> {
            String problem = null;
            try {
                final OutputStream out = file != null
                        ? new java.io.BufferedOutputStream(new FileOutputStream(file), 65536)
                        : getContentResolver().openOutputStream(uri, "wt");
                if (out == null) throw new IOException("Could not open the file for writing");
                try {
                    out.write(bomBytes);
                    for (int i = 0; i < snapshot.size(); i++) {
                        String part = snapshot.get(i) + (newlines.get(i) ? "\n" : "");
                        if (!"\n".equals(lineEnd)) part = part.replace("\n", lineEnd);
                        out.write(part.getBytes(charset));
                    }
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
        PopupDialog.choose(this, textColor, "Unsaved changes",
                new String[]{"Save", "Discard", "Keep editing"},
                new Runnable[]{() -> save(this::finish), this::finish, null});
    }
}
