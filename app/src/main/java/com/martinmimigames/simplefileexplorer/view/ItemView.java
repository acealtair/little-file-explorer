package com.martinmimigames.simplefileexplorer.view;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.martinmimigames.simplefileexplorer.FileOperation;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

@SuppressLint("ViewConstructor")
public class ItemView extends LinearLayout {
    public File file;
    private final Paint dividerPaint = new Paint();
    private final ImageView iconView;
    private final TextView nameView;
    private final TextView infoView;
    private final TextView permView;
    private String modifiedDate;

    public ItemView(Context context, OnClickListener click, OnLongClickListener longClick) {
        super(context);
        dividerPaint.setColor(0x33888888);
        setClickable(true);
        setOnClickListener(click);
        setOnLongClickListener(longClick);
        float density = context.getResources().getDisplayMetrics().density;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding((int)(12*density),(int)(8*density),(int)(12*density),(int)(8*density));
        iconView = new ImageView(context);
        iconView.setScaleType(ImageView.ScaleType.CENTER);
        nameView = new TextView(context);
        nameView.setBackgroundColor(Color.TRANSPARENT);
        nameView.setTextSize(TypedValue.COMPLEX_UNIT_SP,16);
        nameView.setSingleLine(true);
        nameView.setEllipsize(TextUtils.TruncateAt.END);
        infoView = new TextView(context);
        infoView.setBackgroundColor(Color.TRANSPARENT);
        infoView.setTextSize(TypedValue.COMPLEX_UNIT_SP,12);
        infoView.setTextColor(0xFF9E9E9E);
        infoView.setSingleLine(true);
        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(VERTICAL);
        texts.addView(nameView);
        texts.addView(infoView);
        LayoutParams textParams = new LayoutParams(0,LayoutParams.WRAP_CONTENT,1f);
        textParams.leftMargin=(int)(12*density);
        permView = new TextView(context);
        permView.setBackgroundColor(Color.TRANSPARENT);
        permView.setTextSize(TypedValue.COMPLEX_UNIT_SP,11);
        permView.setTypeface(android.graphics.Typeface.MONOSPACE);
        permView.setTextColor(0xFF9E9E9E);
        permView.setSingleLine(true);
        permView.setVisibility(GONE);
        addView(iconView);
        addView(texts,textParams);
        LayoutParams permParams = new LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.WRAP_CONTENT);
        permParams.leftMargin=(int)(8*density);
        addView(permView,permParams);
        setLayoutParams(new android.widget.AbsListView.LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT));
    }

    public ItemView(Context context, ViewGroup parent, ImageView image, File file, int itemWidth,
                    OnClickListener click, OnLongClickListener longClick, boolean bookmarked) {
        this(context, click, longClick);
        bind(file, image.getDrawable(), bookmarked, null, false);
        if (parent != null) parent.addView(this);
    }

    /** the text color at reduced strength, so it stays readable on light and dark themes alike */
    private int secondaryColor() {
        return (nameView.getTextColors().getDefaultColor() & 0x00FFFFFF) | 0xB0000000;
    }

    public void bind(File nextFile, Drawable icon, boolean bookmarked, Integer folderCount) {
        bind(nextFile, icon, bookmarked, folderCount, false);
    }

    public void bind(File nextFile, Drawable icon, boolean bookmarked, Integer folderCount, boolean selected) {
        file = nextFile;
        // selected rows have a cyan background, so grey text and the divider turn dark there
        infoView.setTextColor(selected ? 0xFF303030 : secondaryColor());
        dividerPaint.setColor(selected ? 0x99303030 : 0x33888888);
        iconView.setImageDrawable(icon);
        nameView.setText(nextFile.getName());
        if (bookmarked) {
            float density=getResources().getDisplayMetrics().density;
            IconDrawable mark=new IconDrawable(IconDrawable.BOOKMARK_FILLED,selected ? 0xFF303030 : 0xFF00A4C9);
            int size=(int)(16*density);
            mark.setBounds(0,0,size,size);
            nameView.setCompoundDrawables(null,null,mark,null);
            nameView.setCompoundDrawablePadding((int)(6*density));
        } else nameView.setCompoundDrawables(null,null,null,null);
        modifiedDate=new SimpleDateFormat("dd/MM/yyyy",Locale.getDefault()).format(new Date(nextFile.lastModified()));
        if(nextFile.isDirectory()) {
            infoView.setText(folderCount == null ? "Folder   "+modifiedDate :
                    folderCount+(folderCount==1 ? " item, " : " items, ")+modifiedDate);
        } else {
            infoView.setText(FileOperation.getReadableMemorySize(nextFile.length())+"   "+modifiedDate);
        }
        setBackgroundColor(Color.TRANSPARENT);
    }

    /** search results: where the item is, after the size and date */
    public void setLocation(String where) {
        infoView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        infoView.setText(infoView.getText() + "   " + where);
    }

    /** shown only when root is on (nothing else can read them accurately) */
    public void setPermissions(String permissions, boolean selected) {
        if (permissions == null) {
            permView.setVisibility(GONE);
            return;
        }
        permView.setText(permissions);
        permView.setTextColor(selected ? 0xFF303030 : secondaryColor());
        permView.setVisibility(VISIBLE);
    }

    /** 255 is fully opaque; hidden files are drawn at about half */
    @SuppressWarnings("deprecation")
    public void setIconAlpha(int alpha) {
        iconView.setAlpha(alpha);
    }

    public void setFolderCount(int count, Drawable icon) {
        if(file!=null && file.isDirectory()) {
            infoView.setText(count+(count==1 ? " item, " : " items, ")+modifiedDate);
            if(icon!=null) iconView.setImageDrawable(icon);
        }
    }

    public void setBookmarked(boolean bookmarked) {
        if(file==null)return;
        float density=getResources().getDisplayMetrics().density;
        if(bookmarked) {
            IconDrawable mark=new IconDrawable(IconDrawable.BOOKMARK_FILLED,0xFF00A4C9);
            int size=(int)(16*density);
            mark.setBounds(0,0,size,size);
            nameView.setCompoundDrawables(null,null,mark,null);
            nameView.setCompoundDrawablePadding((int)(6*density));
        } else nameView.setCompoundDrawables(null,null,null,null);
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        canvas.drawLine(getPaddingLeft(),getHeight()-1,getWidth(),getHeight()-1,dividerPaint);
    }
}
