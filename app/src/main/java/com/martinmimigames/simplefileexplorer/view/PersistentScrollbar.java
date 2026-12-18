package com.martinmimigames.simplefileexplorer.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.widget.AbsListView;
import android.widget.ListView;

/**
 * A small, always-visible scrollbar independent of Android's themed fast-scroll UI.
 * Uses only View, Canvas, MotionEvent and ListView APIs available since Android 1.0.
 */
public final class PersistentScrollbar extends View
        implements AbsListView.OnScrollListener {

    private final Paint paint = new Paint();
    private ListView list;
    private int thumbTop;
    private int thumbHeight;
    private int thumbWidth;
    private int minimumThumbHeight;
    private boolean dragging;

    public PersistentScrollbar(Context context) {
        super(context);
        initialize(context);
    }

    public PersistentScrollbar(Context context, AttributeSet attrs) {
        super(context, attrs);
        initialize(context);
    }

    public PersistentScrollbar(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        initialize(context);
    }

    private void initialize(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        thumbWidth = Math.max(2, (int) (3.0f * density + 0.5f));
        minimumThumbHeight = Math.max(16, (int) (32.0f * density + 0.5f));
        paint.setColor(0xFF888888);
        paint.setStyle(Paint.Style.FILL);
        setClickable(true);
    }

    public void attachTo(ListView target) {
        if (list != null) list.setOnScrollListener(null);
        list = target;
        if (list != null) {
            list.setOnScrollListener(this);
            updateThumb();
        }
    }

    private void updateThumb() {
        if (list == null) {
            thumbHeight = 0;
            invalidate();
            return;
        }

        int count = list.getCount();
        int visible = list.getChildCount();
        int height = getHeight();

        if (count <= visible || visible == 0 || height <= 0) {
            thumbHeight = 0;
            invalidate();
            return;
        }

        thumbHeight = Math.max(minimumThumbHeight,
                (int) ((long) height * visible / count));
        if (thumbHeight > height) thumbHeight = height;

        int maxTop = height - thumbHeight;
        int maxPosition = count - visible;
        int first = list.getFirstVisiblePosition();
        thumbTop = maxPosition <= 0 ? 0
                : (int) ((long) maxTop * first / maxPosition);

        View firstChild = list.getChildAt(0);
        if (firstChild != null && maxPosition > 0) {
            int rowHeight = firstChild.getHeight();
            if (rowHeight > 0) {
                int offset = -firstChild.getTop();
                thumbTop += (int) ((long) maxTop * offset
                        / ((long) maxPosition * rowHeight));
            }
        }

        if (thumbTop < 0) thumbTop = 0;
        if (thumbTop > maxTop) thumbTop = maxTop;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (thumbHeight <= 0) return;
        int left = getWidth() - thumbWidth;
        canvas.drawRect(left, thumbTop, getWidth(), thumbTop + thumbHeight, paint);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateThumb();
    }

    @Override
    public void onScroll(AbsListView view, int firstVisibleItem,
                         int visibleItemCount, int totalItemCount) {
        updateThumb();
    }

    @Override
    public void onScrollStateChanged(AbsListView view, int scrollState) {
        updateThumb();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (list == null || list.getCount() <= list.getChildCount()) return false;

        int action = event.getAction();
        if (action == MotionEvent.ACTION_DOWN) {
            dragging = true;
            moveTo(event.getY());
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE && dragging) {
            moveTo(event.getY());
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            return true;
        }
        return dragging;
    }

    private void moveTo(float y) {
        int track = getHeight() - thumbHeight;
        if (track <= 0 || list == null) return;

        int top = (int) y - thumbHeight / 2;
        if (top < 0) top = 0;
        if (top > track) top = track;

        int count = list.getCount();
        int visible = list.getChildCount();
        int maxPosition = count - visible;
        int position = (int) ((long) maxPosition * top / track);
        list.setSelection(position);
        thumbTop = top;
        invalidate();
    }
}
