package com.martinmimigames.simplefileexplorer;

import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import com.martinmimigames.simplefileexplorer.view.ItemView;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;

/** Recycled adapter for directory entries. */
public final class DirectoryAdapter extends BaseAdapter {
    public interface IconProvider { android.graphics.drawable.Drawable iconFor(File file, Integer childCount); }
    private final Context context;
    private final View.OnClickListener click;
    private final View.OnLongClickListener longClick;
    private final IconProvider icons;
    private final ArrayList<File> entries = new ArrayList<>();
    private final HashMap<String,Integer> childCounts = new HashMap<>();
    private final Set<String> bookmarks = new HashSet<>();
    private final Set<String> selected = new HashSet<>();
    public DirectoryAdapter(Context c, View.OnClickListener click, View.OnLongClickListener longClick, IconProvider icons) {
        context=c; this.click=click; this.longClick=longClick; this.icons=icons;
    }
    public void setEntries(java.util.List<File> files) { entries.clear(); entries.addAll(files); notifyDataSetChanged(); }
    public void setChildCounts(java.util.Map<String,Integer> counts) { childCounts.clear(); childCounts.putAll(counts); notifyDataSetChanged(); }
    public void setBookmarks(java.util.List<String> paths) { bookmarks.clear(); bookmarks.addAll(paths); notifyDataSetChanged(); }
    public void setSelected(java.util.List<File> files) { selected.clear(); for(File f:files) selected.add(f.getPath()); notifyDataSetChanged(); }
    public File getFile(int position) { return entries.get(position); }
    @Override public int getCount() { return entries.size(); }
    @Override public Object getItem(int position) { return entries.get(position); }
    @Override public long getItemId(int position) { return position; }
    @Override public boolean hasStableIds() { return false; }
    @Override public View getView(int position, View convertView, ViewGroup parent) {
        File file=entries.get(position);
        ItemView row=convertView instanceof ItemView ? (ItemView)convertView : new ItemView(context,click,longClick);
        Integer count=file.isDirectory()?childCounts.get(file.getPath()):null;
        row.bind(file,icons.iconFor(file,count),bookmarks.contains(file.getPath()),count);
        row.setBackgroundColor(selected.contains(file.getPath())?0xFF00A4C9:Color.TRANSPARENT);
        return row;
    }
}