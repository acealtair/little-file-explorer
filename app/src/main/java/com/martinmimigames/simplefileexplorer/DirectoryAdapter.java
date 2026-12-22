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
    private final ArrayList<File> visibleEntries = new ArrayList<>();
    private final HashMap<String,Integer> childCounts = new HashMap<>();
    private final Set<String> bookmarks = new HashSet<>();
    private final Set<String> selected = new HashSet<>();
    private final HashMap<String,String> permissions = new HashMap<>();
    private String filter = "";
    /** folder a running search started in; its results show where they are relative to it */
    private String searchBase;
    public void setSearchBase(String base) { searchBase = base; notifyDataSetChanged(); }
    private boolean dimHidden = true;
    public DirectoryAdapter(Context c, View.OnClickListener click, View.OnLongClickListener longClick, IconProvider icons) {
        context=c; this.click=click; this.longClick=longClick; this.icons=icons;
    }
    public void setEntries(java.util.List<File> files) { searchBase = null; entries.clear(); entries.addAll(files); childCounts.clear(); selected.clear(); rebuildVisible(); notifyDataSetChanged(); }
    /** swap the entries without touching selection or folder counts (used while a search streams in) */
    public void replaceEntries(java.util.List<File> files) { entries.clear(); entries.addAll(files); rebuildVisible(); notifyDataSetChanged(); }
    /** permission strings (rwxr-xr-x) shown on the right of each row; only filled while root is on */
    public void setPermissions(java.util.Map<String,String> values) { permissions.clear(); if(values!=null) permissions.putAll(values); }
    public String getPermissions(String path) { return permissions.get(path); }
    public void setFilter(String value) { filter=value==null?"":value.toLowerCase(Locale.getDefault()); rebuildVisible(); notifyDataSetChanged(); }
    private void rebuildVisible() { visibleEntries.clear(); for(File f:entries) if(f.getName().toLowerCase(Locale.getDefault()).contains(filter)) visibleEntries.add(f); }
    public void putChildCount(String path, int count) { childCounts.put(path,count); notifyDataSetChanged(); }
    public void setSelectedPath(String path, boolean value) { if(value) selected.add(path); else selected.remove(path); notifyDataSetChanged(); }
    /** hidden files get a half transparent icon, except where hidden files are always shown (Recents) */
    public void setDimHidden(boolean value) { dimHidden=value; notifyDataSetChanged(); }
    public void clearSelection() { selected.clear(); notifyDataSetChanged(); }
    public int getEntryCount() { return entries.size(); }
    public java.util.List<File> getEntries() { return new ArrayList<>(entries); }
    public void setChildCounts(java.util.Map<String,Integer> counts) { childCounts.clear(); childCounts.putAll(counts); notifyDataSetChanged(); }
    public void setBookmarks(java.util.List<String> paths) { bookmarks.clear(); bookmarks.addAll(paths); notifyDataSetChanged(); }
    public void setSelected(java.util.List<File> files) { selected.clear(); for(File f:files) selected.add(f.getPath()); notifyDataSetChanged(); }
    public File getFile(int position) { return visibleEntries.get(position); }
    @Override public int getCount() { return visibleEntries.size(); }
    @Override public Object getItem(int position) { return getFile(position); }
    @Override public long getItemId(int position) { return position; }
    @Override public boolean hasStableIds() { return false; }
    @Override public View getView(int position, View convertView, ViewGroup parent) {
        File file=getFile(position);
        ItemView row=convertView instanceof ItemView ? (ItemView)convertView : new ItemView(context,click,longClick);
        Integer count=file.isDirectory()?childCounts.get(file.getPath()):null;
        boolean isSelected = selected.contains(file.getPath());
        row.bind(file,icons.iconFor(file,count),bookmarks.contains(file.getPath()),count,isSelected);
        if (searchBase != null) {
            final String parent = file.getParent() == null ? "" : file.getParent();
            row.setLocation(parent.startsWith(searchBase) ? "." + parent.substring(searchBase.length()) : parent);
        }
        row.setPermissions(permissions.get(file.getPath()), isSelected);
        row.setIconAlpha(dimHidden && file.isHidden() ? 128 : 255);
        row.setBackgroundColor(isSelected?0xFF00A4C9:Color.TRANSPARENT);
        return row;
    }
}