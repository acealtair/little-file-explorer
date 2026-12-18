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
import java.util.Locale;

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
    private String filter = "";
    public DirectoryAdapter(Context c, View.OnClickListener click, View.OnLongClickListener longClick, IconProvider icons) {
        context=c; this.click=click; this.longClick=longClick; this.icons=icons;
    }
    public void setEntries(java.util.List<File> files) { entries.clear(); entries.addAll(files); notifyDataSetChanged(); }
    public void setFilter(String value) { filter=value==null?"":value.toLowerCase(Locale.ROOT); notifyDataSetChanged(); }
    public void putChildCount(String path, int count) { childCounts.put(path,count); notifyDataSetChanged(); }
    public void setSelectedPath(String path, boolean value) { if(value) selected.add(path); else selected.remove(path); notifyDataSetChanged(); }
    public void clearSelection() { selected.clear(); notifyDataSetChanged(); }
    public int getEntryCount() { return entries.size(); }
    public java.util.List<File> getEntries() { return new ArrayList<>(entries); }
    public void setChildCounts(java.util.Map<String,Integer> counts) { childCounts.clear(); childCounts.putAll(counts); notifyDataSetChanged(); }
    public void setBookmarks(java.util.List<String> paths) { bookmarks.clear(); bookmarks.addAll(paths); notifyDataSetChanged(); }
    public void setSelected(java.util.List<File> files) { selected.clear(); for(File f:files) selected.add(f.getPath()); notifyDataSetChanged(); }
    public File getFile(int position) { int i=sourcePosition(position); return i<0?null:entries.get(i); }
    @Override public int getCount() { int n=0; for(File f:entries) if(f.getName().toLowerCase(Locale.ROOT).contains(filter)) n++; return n; }
    @Override public Object getItem(int position) { return getFile(position); }
    private int sourcePosition(int position) { for(int i=0,n=0;i<entries.size();i++) if(entries.get(i).getName().toLowerCase(Locale.ROOT).contains(filter)) { if(n++==position)return i; } return -1; }
    @Override public long getItemId(int position) { return position; }
    @Override public boolean hasStableIds() { return false; }
    @Override public View getView(int position, View convertView, ViewGroup parent) {
        File file=getFile(position);
        ItemView row=convertView instanceof ItemView ? (ItemView)convertView : new ItemView(context,click,longClick);
        Integer count=file.isDirectory()?childCounts.get(file.getPath()):null;
        row.bind(file,icons.iconFor(file,count),bookmarks.contains(file.getPath()),count);
        row.setBackgroundColor(selected.contains(file.getPath())?0xFF00A4C9:Color.TRANSPARENT);
        return row;
    }
}