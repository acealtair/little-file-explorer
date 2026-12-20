package com.martinmimigames.simplefileexplorer.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.Layout;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.EditText;

/** The list's draggable scrollbar, for a text field. */
public final class TextScrollbar extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF thumbRect = new RectF();
    private final int normalWidth;
    private final int pickedWidth;
    private final int minimumThumb;
    private final int edgeGap;
    private EditText text;
    private int thumbTop;
    private int thumbHeight;
    private int grabOffset;
    private boolean dragging;

    public TextScrollbar(Context context) {
        super(context);
        final float density = context.getResources().getDisplayMetrics().density;
        normalWidth = Math.max(3, (int) (4.0f * density + 0.5f));
        pickedWidth = Math.max(normalWidth + 2, (int) (7.0f * density + 0.5f));
        minimumThumb = Math.max(24, (int) (36.0f * density + 0.5f));
        edgeGap = Math.max(1, (int) (2.0f * density + 0.5f));
        setClickable(true);
    }

    public void attachTo(EditText target) {
        text = target;
        final ViewTreeObserver observer = target.getViewTreeObserver();
        observer.addOnScrollChangedListener(() -> {
            if (!dragging) update();
        });
        observer.addOnGlobalLayoutListener(this::update);
    }

    private int total() {
        final Layout layout = text.getLayout();
        return layout == null ? 0 : layout.getHeight() + text.getCompoundPaddingTop() + text.getCompoundPaddingBottom();
    }

    private void update() {
        thumbHeight = 0;
        if (text != null) {
            final int height = getHeight();
            final int total = total();
            final int viewport = text.getHeight();
            if (height > 0 && viewport > 0 && total > viewport) {
                thumbHeight = Math.max(minimumThumb, Math.min(height, height * viewport / total));
                final int max = total - viewport;
                final int offset = Math.max(0, Math.min(max, text.getScrollY()));
                thumbTop = (int) ((long) (height - thumbHeight) * offset / max);
            }
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        update();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (thumbHeight <= 0) return;
        final int width = dragging ? pickedWidth : normalWidth;
        final int right = getWidth() - edgeGap;
        thumbRect.set(right - width, thumbTop, right, thumbTop + thumbHeight);
        paint.setColor(dragging ? 0xFFBDBDBD : 0x99A0A0A0);
        canvas.drawRect(thumbRect, paint);
    }

    private void moveTo(int touchY) {
        final int travel = getHeight() - thumbHeight;
        final int max = total() - text.getHeight();
        if (travel <= 0 || max <= 0) return;
        final int top = Math.max(0, Math.min(travel, touchY - grabOffset));
        thumbTop = top;
        text.scrollTo(0, (int) ((long) max * top / travel));
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (thumbHeight <= 0) return false;
        final int action = event.getAction();
        final int y = (int) event.getY();
        if (action == MotionEvent.ACTION_DOWN) {
            grabOffset = (y >= thumbTop && y <= thumbTop + thumbHeight) ? y - thumbTop : thumbHeight / 2;
            dragging = true;
            moveTo(y);
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE && dragging) {
            moveTo(y);
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            update();
            return true;
        }
        return dragging;
    }
}
