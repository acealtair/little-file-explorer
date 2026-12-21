package com.martinmimigames.simplefileexplorer.view;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/**
 * Simple line icons drawn in code, so they work (and stay sharp) on every Android version
 * without any image files. All icons are original shapes.
 */
public class IconDrawable extends Drawable {
    public static final int CLOSE = 0;
    public static final int SELECT_ALL = 1;
    public static final int RANGE = 2;
    public static final int COPY = 3;
    public static final int MOVE = 4;
    public static final int RENAME = 5;
    public static final int DELETE = 6;
    public static final int MORE = 7;
    public static final int SEARCH = 8;
    public static final int MENU = 9;
    public static final int BOOKMARK = 10;
    public static final int ARROW_BACK = 12;
    public static final int PASTE = 13;
    public static final int BOOKMARK_FILLED = 11;
    public static final int INVERT = 14;
    public static final int TRIANGLE_UP = 15;
    public static final int TRIANGLE_DOWN = 16;
    public static final int SAVE = 17;
    public static final int HOME = 18;

    private final int type;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float x0;
    private float y0;
    private float size;

    public IconDrawable(int type, int color) {
        this.type = type;
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    private float px(float fraction) {
        return x0 + size * fraction;
    }

    private float py(float fraction) {
        return y0 + size * fraction;
    }

    private void line(Canvas c, float x1, float y1, float x2, float y2) {
        c.drawLine(px(x1), py(y1), px(x2), py(y2), paint);
    }

    private void box(Canvas c, float l, float t, float r, float b) {
        c.drawRect(px(l), py(t), px(r), py(b), paint);
    }

    private void dot(Canvas c, float x, float y) {
        paint.setStyle(Paint.Style.FILL);
        c.drawCircle(px(x), py(y), size / 13f, paint);
        paint.setStyle(Paint.Style.STROKE);
    }

    @Override
    public void draw(Canvas canvas) {
        final Rect b = getBounds();
        size = Math.min(b.width(), b.height());
        x0 = b.left + (b.width() - size) / 2f;
        y0 = b.top + (b.height() - size) / 2f;
        paint.setStrokeWidth(Math.max(1.5f, size / 12f));

        switch (type) {
            case CLOSE:
                line(canvas, 0.25f, 0.25f, 0.75f, 0.75f);
                line(canvas, 0.75f, 0.25f, 0.25f, 0.75f);
                break;
            case SELECT_ALL:
                box(canvas, 0.18f, 0.18f, 0.82f, 0.82f);
                box(canvas, 0.36f, 0.36f, 0.64f, 0.64f);
                break;
            case RANGE:
                box(canvas, 0.08f, 0.36f, 0.28f, 0.64f);
                box(canvas, 0.72f, 0.36f, 0.92f, 0.64f);
                line(canvas, 0.34f, 0.5f, 0.66f, 0.5f);
                line(canvas, 0.34f, 0.5f, 0.42f, 0.42f);
                line(canvas, 0.34f, 0.5f, 0.42f, 0.58f);
                line(canvas, 0.66f, 0.5f, 0.58f, 0.42f);
                line(canvas, 0.66f, 0.5f, 0.58f, 0.58f);
                break;
            case INVERT:
                // square with its left half filled
                box(canvas, 0.18f, 0.18f, 0.82f, 0.82f);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawRect(px(0.18f), py(0.18f), px(0.5f), py(0.82f), paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            case TRIANGLE_UP:
            case TRIANGLE_DOWN:
                final Path tri = new Path();
                final boolean up = type == TRIANGLE_UP;
                tri.moveTo(px(0.5f), py(up ? 0.2f : 0.8f));
                tri.lineTo(px(0.85f), py(up ? 0.78f : 0.22f));
                tri.lineTo(px(0.15f), py(up ? 0.78f : 0.22f));
                tri.close();
                paint.setStyle(Paint.Style.FILL);
                canvas.drawPath(tri, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            case PASTE:
                // clipboard: board, clip on top, two lines of text
                box(canvas, 0.22f, 0.2f, 0.78f, 0.88f);
                box(canvas, 0.38f, 0.08f, 0.62f, 0.28f);
                line(canvas, 0.34f, 0.52f, 0.66f, 0.52f);
                line(canvas, 0.34f, 0.7f, 0.66f, 0.7f);
                break;
            case COPY:
                box(canvas, 0.34f, 0.14f, 0.82f, 0.66f);
                box(canvas, 0.18f, 0.32f, 0.66f, 0.86f);
                break;
            case MOVE:
                canvas.drawCircle(px(0.3f), py(0.76f), size * 0.12f, paint);
                canvas.drawCircle(px(0.7f), py(0.76f), size * 0.12f, paint);
                line(canvas, 0.34f, 0.65f, 0.72f, 0.16f);
                line(canvas, 0.66f, 0.65f, 0.28f, 0.16f);
                break;
            case RENAME:
                line(canvas, 0.5f, 0.2f, 0.5f, 0.8f);
                line(canvas, 0.34f, 0.2f, 0.66f, 0.2f);
                line(canvas, 0.34f, 0.8f, 0.66f, 0.8f);
                break;
            case DELETE:
                line(canvas, 0.18f, 0.28f, 0.82f, 0.28f);
                line(canvas, 0.38f, 0.18f, 0.62f, 0.18f);
                line(canvas, 0.38f, 0.18f, 0.38f, 0.28f);
                line(canvas, 0.62f, 0.18f, 0.62f, 0.28f);
                box(canvas, 0.26f, 0.28f, 0.74f, 0.86f);
                line(canvas, 0.43f, 0.42f, 0.43f, 0.72f);
                line(canvas, 0.57f, 0.42f, 0.57f, 0.72f);
                break;
            case SEARCH:
                canvas.drawCircle(px(0.44f), py(0.44f), size * 0.24f, paint);
                line(canvas, 0.62f, 0.62f, 0.84f, 0.84f);
                break;
            case HOME:
                line(canvas, 0.16f, 0.5f, 0.5f, 0.2f);
                line(canvas, 0.5f, 0.2f, 0.84f, 0.5f);
                box(canvas, 0.26f, 0.46f, 0.74f, 0.8f);
                line(canvas, 0.5f, 0.8f, 0.5f, 0.6f);
                break;
            case SAVE:
                box(canvas, 0.2f, 0.2f, 0.8f, 0.8f);
                box(canvas, 0.34f, 0.2f, 0.62f, 0.4f);
                box(canvas, 0.3f, 0.56f, 0.7f, 0.8f);
                break;
            case MORE: // the three-dot icon is gone: both are three bars
            case MENU:
                line(canvas, 0.2f, 0.3f, 0.8f, 0.3f);
                line(canvas, 0.2f, 0.5f, 0.8f, 0.5f);
                line(canvas, 0.2f, 0.7f, 0.8f, 0.7f);
                break;
            case ARROW_BACK:
                line(canvas, 0.8f, 0.5f, 0.22f, 0.5f);
                line(canvas, 0.22f, 0.5f, 0.46f, 0.26f);
                line(canvas, 0.22f, 0.5f, 0.46f, 0.74f);
                break;
            case BOOKMARK:
            case BOOKMARK_FILLED:
                final Path ribbon = new Path();
                ribbon.moveTo(px(0.26f), py(0.1f));
                ribbon.lineTo(px(0.74f), py(0.1f));
                ribbon.lineTo(px(0.74f), py(0.9f));
                ribbon.lineTo(px(0.5f), py(0.68f));
                ribbon.lineTo(px(0.26f), py(0.9f));
                ribbon.close();
                if (type == BOOKMARK_FILLED) paint.setStyle(Paint.Style.FILL);
                canvas.drawPath(ribbon, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            default:
                break;
        }
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
