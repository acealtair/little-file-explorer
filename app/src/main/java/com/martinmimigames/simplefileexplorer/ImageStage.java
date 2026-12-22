package com.martinmimigames.simplefileexplorer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Build;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.VelocityTracker;
import android.view.View;

/**
 * Shows one image at a time on black with the neighbours next to it: swipe to change, pinch or double
 * tap to zoom. A page holds a reduced copy sized for the screen; when zoomed in, a sharp copy of just
 * the visible part is fetched from the host (level of detail).
 */
final class ImageStage extends View {
    static final class Page {
        Bitmap bmp;
        int fullW, fullH;
        boolean detailOk;
        /** the picture could not be read: shown as a message */
        boolean failed;
        /** set for animated pictures: the bitmap is redrawn frame by frame */
        Anim anim;
    }

    /** an animation that draws its next frame into the page's bitmap */
    interface Anim {
        /** draws the next frame; false when the animation is over */
        boolean step();

        /** how long the frame just drawn stays, in milliseconds */
        int delay();

        void close();
    }

    interface Host {
        Page page(int index);

        void tapped();

        void indexChanged(int index);

        void wantDetail(int index, Rect region, int sample);

        /** comic mode: these pages are on screen, so they have to be loaded (the host loads a little around them too) */
        void wantRange(int first, int last);
    }

    private final Host host;
    private int count;
    private int index;
    private float scale, tx, ty, dragX;
    private boolean fitted;
    private boolean pinching;
    private boolean animating;
    private Bitmap detail;
    private Rect detailRect;
    private int detailIndex = -1;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Matrix matrix = new Matrix();
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final GestureDetector taps;
    private ScaleGestureDetector pinch;
    private VelocityTracker velocity;
    private float lastX, lastY;

    ImageStage(final Context context, final Host host) {
        super(context);
        this.host = host;
        setBackgroundColor(0xFF000000);
        taps = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(final MotionEvent e) {
                host.tapped();
                return true;
            }

            @Override
            public boolean onDoubleTap(final MotionEvent e) {
                if (comic) {
                    final float z0 = cZoom, x0 = cScrollX, y0 = cScrollY;
                    zoomComic(cZoom > 1.05f ? 1f : 2.5f, e.getX(), e.getY());
                    glideComic(z0, x0, y0, cZoom, cScrollX, cScrollY);
                    return true;
                }
                final Page p = cur();
                if (p == null) return true;
                final float fit = fit(p);
                final float s0 = scale, x0 = tx, y0 = ty;
                if (scale > fit * 1.05f) {
                    reset();
                } else {
                    zoomAround(e.getX(), e.getY(), Math.min(Math.max(fit * 2.5f, 1f), maxScale(p)));
                }
                glide(s0, x0, y0, scale, tx, ty);
                return true;
            }
        });
        if (Build.VERSION.SDK_INT >= 8) {
            pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(final ScaleGestureDetector d) {
                    final Page p = cur();
                    if (p == null) return true;
                    zoomAround(d.getFocusX(), d.getFocusY(), scale * d.getScaleFactor());
                    invalidate();
                    return true;
                }
            });
            if (Build.VERSION.SDK_INT >= 19) pinch.setQuickScaleEnabled(false);
        }
    }

    /** 0 none, 1 slide, 2 fade, 3 zoom, 4 depth, 5 cube, 6 flip, 7 fan, 8 parallax, 9 shrink, 10 accordion, 11 zoom through, 12 tilt, 13 bounce */
    int transition = 1;
    private final android.graphics.Camera camera = new android.graphics.Camera();
    private final Matrix fxMatrix = new Matrix();
    private int glideId;

    /** moves from one zoom state to another over a short moment (a touch cancels it) */
    private void glide(final float s0, final float x0, final float y0, final float s1, final float x1, final float y1) {
        final int id = ++glideId;
        final long start = System.currentTimeMillis();
        scale = s0;
        tx = x0;
        ty = y0;
        post(new Runnable() {
            @Override
            public void run() {
                if (id != glideId) return;
                final float t = Math.min(1f, (System.currentTimeMillis() - start) / 220f);
                final float k = 1f - (1f - t) * (1f - t) * (1f - t);
                scale = s0 + (s1 - s0) * k;
                tx = x0 + (x1 - x0) * k;
                ty = y0 + (y1 - y0) * k;
                invalidate();
                if (t < 1f) postDelayed(this, 12);
            }
        });
    }

    void setCount(final int count) {
        this.count = count;
    }

    int index() {
        return index;
    }

    void show(final int i) {
        if (comic) {
            index = i;
            if (getWidth() == 0) {
                pendingShow = i; // placed once the size is known
                return;
            }
            cScrollY = pageTop(i);
            clampComic();
            host.indexChanged(i);
            updateWindow();
            invalidate();
            return;
        }
        index = i;
        dragX = 0;
        clearDetail();
        fitted = false;
        reset();
        host.indexChanged(i);
        invalidate();
    }

    /** a page finished loading; the current one starts at fit size */
    void pageLoaded(final int i) {
        if (comic) {
            final Page p = host.page(i);
            if (p != null && p.bmp != null && !p.failed) {
                // whatever changes size, the reader stays on the same spot of the same page
                final int anchor = pageAt(cScrollY);
                final float within = (cScrollY - pageTop(anchor)) / Math.max(1f, pageHeight(anchor));
                learn(i, (float) p.fullH / p.fullW);
                cScrollY = pageTop(anchor) + within * pageHeight(anchor);
                clampComic();
                updateWindow();
            }
            invalidate();
            return;
        }
        if (i == index && !fitted) reset();
        invalidate();
    }

    void setDetail(final int i, final Bitmap bitmap, final Rect rect) {
        if (i != index) return;
        detail = bitmap;
        detailRect = rect;
        detailIndex = i;
        invalidate();
    }

    private void clearDetail() {
        detail = null;
        detailRect = null;
        detailIndex = -1;
    }

    /** the current page when it holds a picture */
    private Page cur() {
        final Page p = host.page(index);
        return p == null || p.failed || p.bmp == null ? null : p;
    }

    private float fit(final Page p) {
        return Math.min((float) getWidth() / p.fullW, (float) getHeight() / p.fullH);
    }

    private float maxScale(final Page p) {
        return Math.max(fit(p) * 4f, 3f);
    }

    private void reset() {
        final Page p = cur();
        if (p == null || getWidth() == 0) return;
        scale = fit(p);
        tx = (getWidth() - p.fullW * scale) / 2f;
        ty = (getHeight() - p.fullH * scale) / 2f;
        fitted = true;
        clearDetail();
    }

    @Override
    protected void onSizeChanged(final int w, final int h, final int oldw, final int oldh) {
        if (comic) {
            // the strip is as wide as the screen: when the side bar comes or goes, what is read stays in place
            if (oldw > 0) {
                cScrollX = cScrollX * w / oldw;
                cScrollY = cScrollY * w / oldw;
            }
            if (pendingShow >= 0 && w > 0) {
                final int at = pendingShow;
                pendingShow = -1;
                post(() -> show(at));
                return;
            }
            clampComic();
            post(this::checkComicIndex);
            return;
        }
        fitted = false;
        reset();
    }

    private void zoomAround(final float fx, final float fy, final float wanted) {
        final Page p = cur();
        if (p == null) return;
        final float next = Math.max(fit(p), Math.min(maxScale(p), wanted));
        final float f = next / scale;
        tx = fx - (fx - tx) * f;
        ty = fy - (fy - ty) * f;
        scale = next;
        tx = clampX(tx);
        ty = clampY(ty);
        scheduleDetail();
    }

    private float clampX(final float t) {
        final Page p = cur();
        if (p == null) return t;
        final float w = p.fullW * scale;
        if (w <= getWidth()) return (getWidth() - w) / 2f;
        return Math.max(getWidth() - w, Math.min(0f, t));
    }

    private float clampY(final float t) {
        final Page p = cur();
        if (p == null) return t;
        final float h = p.fullH * scale;
        if (h <= getHeight()) return (getHeight() - h) / 2f;
        return Math.max(getHeight() - h, Math.min(0f, t));
    }

    private final Runnable detailRunnable = new Runnable() {
        @Override
        public void run() {
            final Page p = cur();
            if (p == null || p.failed || !p.detailOk || getWidth() == 0) return;
            final float base = (float) p.bmp.getWidth() / p.fullW;
            if (scale <= base * 1.15f) return;
            final Rect region = new Rect(
                    Math.max(0, (int) (-tx / scale)), Math.max(0, (int) (-ty / scale)),
                    Math.min(p.fullW, (int) Math.ceil((getWidth() - tx) / scale)),
                    Math.min(p.fullH, (int) Math.ceil((getHeight() - ty) / scale)));
            if (region.width() < 2 || region.height() < 2) return;
            int sample = 1;
            while (sample * 2 <= 1f / scale) sample *= 2;
            host.wantDetail(index, region, sample);
        }
    };

    private void scheduleDetail() {
        removeCallbacks(detailRunnable);
        postDelayed(detailRunnable, 220);
    }

    @Override
    protected void onDraw(final Canvas canvas) {
        if (comic) {
            drawComic(canvas);
            return;
        }
        final int w = getWidth(), h = getHeight();
        final int[] order = {-1, 1, 0}; // the page in the middle goes on top
        for (int d : order) {
            final int i = index + d;
            if (i < 0 || i >= count) continue;
            final Page p = host.page(i);
            if (p == null) continue;
            final float f = d + dragX / w; // 0: centered, +-1: one screen away
            if (Math.abs(f) >= 1f) continue;
            final float a = Math.abs(f);
            // how this page is moved, scaled, faded and turned for the chosen transition
            float off = f * w, sc = 1f, scX = 1f, alpha = 1f, rotY = 0f, rotZ = 0f, pivotY = h / 2f;
            switch (transition) {
                case 3: sc = 1 - 0.25f * a; alpha = 1 - 0.5f * a; break; // zoom
                case 4: // depth: the one leaving slides, the next waits underneath
                    if (d == 0) { off = dragX; } else { off = 0; sc = 0.85f + 0.15f * (1 - a); alpha = 1 - a; }
                    break;
                case 6: off = 0; rotY = f * 180f; if (a > 0.5f) continue; break; // flip
                default: break; // none, slide
            }
            final float cx = w / 2f + off;
            canvas.save();
            if (sc != 1f || scX != 1f) canvas.scale(sc * scX, sc, cx, h / 2f);
            if (rotZ != 0f) canvas.rotate(rotZ, cx, pivotY);
            if (rotY != 0f) {
                camera.save();
                camera.rotateY(rotY);
                camera.getMatrix(fxMatrix);
                camera.restore();
                fxMatrix.preTranslate(-cx, -h / 2f);
                fxMatrix.postTranslate(cx, h / 2f);
                canvas.concat(fxMatrix);
            }
            paint.setAlpha((int) (255 * alpha));
            if (p.failed) {
                textPaint.setColor(0xFFBBBBBB);
                textPaint.setAlpha((int) (255 * alpha));
                textPaint.setTextAlign(Paint.Align.CENTER);
                textPaint.setTextSize(getResources().getDisplayMetrics().density * 16);
                canvas.drawText("Cannot show this file as an image", cx, h / 2f, textPaint);
            } else if (p.bmp != null) {
                final float s, x, y;
                if (d == 0) {
                    s = scale;
                    x = tx;
                    y = ty;
                } else {
                    s = fit(p);
                    x = (w - p.fullW * s) / 2f;
                    y = (h - p.fullH * s) / 2f;
                }
                matrix.reset();
                matrix.postScale((float) p.fullW / p.bmp.getWidth() * s, (float) p.fullH / p.bmp.getHeight() * s);
                matrix.postTranslate(x + off, y);
                canvas.drawBitmap(p.bmp, matrix, paint);
                if (d == 0 && detail != null && detailIndex == index && detailRect != null) {
                    matrix.reset();
                    matrix.postScale(detailRect.width() / (float) detail.getWidth() * s,
                            detailRect.height() / (float) detail.getHeight() * s);
                    matrix.postTranslate(x + detailRect.left * s + off, y + detailRect.top * s);
                    canvas.drawBitmap(detail, matrix, paint);
                }
            }
            canvas.restore();
            paint.setAlpha(255);
        }
    }

    @Override
    public boolean onTouchEvent(final MotionEvent e) {
        if (comic) return comicTouch(e);
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) glideId++; // before the detector, whose double tap starts a glide
        taps.onTouchEvent(e);
        if (animating) return true;
        if (pinch != null) pinch.onTouchEvent(e);
        if (velocity == null) velocity = VelocityTracker.obtain();
        velocity.addMovement(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = e.getX();
                lastY = e.getY();
                pinching = false;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                pinching = true;
                break;
            case MotionEvent.ACTION_POINTER_UP: {
                // carry on with the finger that stays
                final int keep = e.getActionIndex() == 0 ? 1 : 0;
                lastX = e.getX(keep);
                lastY = e.getY(keep);
                break;
            }
            case MotionEvent.ACTION_MOVE:
                if (pinching || e.getPointerCount() > 1) {
                    lastX = e.getX(0);
                    lastY = e.getY(0);
                    break;
                }
                drag(e.getX() - lastX, e.getY() - lastY);
                lastX = e.getX();
                lastY = e.getY();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                velocity.computeCurrentVelocity(1000);
                final float vx = velocity.getXVelocity();
                velocity.recycle();
                velocity = null;
                if (!pinching) release(vx);
                pinching = false;
                scheduleDetail();
                break;
            }
            default:
        }
        return true;
    }

    private void drag(final float dx, final float dy) {
        final Page p = cur();
        float rest = dx;
        if (dragX != 0) {
            final float next = dragX + rest;
            if (dragX * next < 0) {
                rest = next;
                dragX = 0;
            } else {
                dragX = next;
                rest = 0;
            }
        }
        if (rest != 0 && p != null) {
            final float wanted = tx + rest;
            tx = clampX(wanted);
            dragX += wanted - tx;
        } else if (rest != 0) {
            dragX += rest;
        }
        ty = clampY(ty + dy);
        // no neighbour on that side: let the image resist
        if ((dragX > 0 && index == 0) || (dragX < 0 && index == count - 1)) dragX = Math.signum(dragX) * Math.min(Math.abs(dragX), getWidth() / 6f);
        invalidate();
    }

    private void release(final float velocityX) {
        int target = 0;
        if ((dragX < -getWidth() / 12f || velocityX < -300f && dragX < 0) && index < count - 1) target = 1;
        else if ((dragX > getWidth() / 12f || velocityX > 300f && dragX > 0) && index > 0) target = -1;
        if (target == 0 && dragX == 0) return;
        final float from = dragX;
        final float to = -target * (float) getWidth();
        final long start = System.currentTimeMillis();
        final int step = target;
        animating = true;
        post(new Runnable() {
            @Override
            public void run() {
                final float t = Math.min(1f, (System.currentTimeMillis() - start) / (transition == 0 ? 1f : 180f));
                final float eased = 1f - (1f - t) * (1f - t);
                dragX = from + (to - from) * eased;
                invalidate();
                if (t < 1f) {
                    postDelayed(this, 12);
                } else {
                    animating = false;
                    dragX = 0;
                    if (step != 0) show(index + step);
                    else invalidate();
                }
            }
        });
    }

    // ------------------------------------------------------------ comic mode: one long strip of pages, scrolled vertically

    private boolean comic;
    private float cScrollX, cScrollY, cZoom = 1f;
    private android.widget.Scroller scroller;
    private ScaleGestureDetector comicPinch;
    private final Paint blank = new Paint();

    void setComic(final boolean on) {
        comic = on;
        if (!on) return;
        scroller = new android.widget.Scroller(getContext());
        blank.setColor(0xFF161616);
        shade.setColor(0x40000000);
        comicPinch = new ScaleGestureDetector(getContext(), new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(final ScaleGestureDetector d) {
                zoomComic(cZoom * d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
    }

    /** the same short glide as the normal viewer's double tap */
    private void glideComic(final float z0, final float x0, final float y0, final float z1, final float x1, final float y1) {
        final int id = ++glideId;
        final long start = System.currentTimeMillis();
        cZoom = z0;
        cScrollX = x0;
        cScrollY = y0;
        post(new Runnable() {
            @Override
            public void run() {
                if (id != glideId) return;
                final float t = Math.min(1f, (System.currentTimeMillis() - start) / 220f);
                final float k = 1f - (1f - t) * (1f - t) * (1f - t);
                cZoom = z0 + (z1 - z0) * k;
                // scroll positions scale with the zoom, so they are blended as positions on the page
                cScrollX = x0 + (x1 - x0) * k;
                cScrollY = y0 + (y1 - y0) * k;
                clampComic();
                invalidate();
                if (t < 1f) postDelayed(this, 12);
                else checkComicIndex();
            }
        });
    }

    View strip;

    float comicPosition() {
        final float total = totalHeight();
        return total <= 0 ? 0 : cScrollY / total;
    }

    float comicSpan() {
        final float total = totalHeight();
        return total <= 0 ? 1 : getHeight() / total;
    }

    void comicSeek(final float position) {
        cScrollY = position * totalHeight();
        clampComic();
        invalidate();
        checkComicIndex();
    }

    // heights are kept as page aspect ratios in plain arrays: positions are then a lookup, not a walk over every page
    private float[] aspectOf = new float[0];
    private float[] topsOf = new float[1]; // topsOf[i]: height of everything above page i, in widths
    private boolean topsDirty = true;
    private float guess = 1.4f;
    private boolean guessed;
    private int pendingShow = -1;
    private int lastFirst = -1, lastLast = -1;
    boolean shading = true;

    /** sizes read from the files' headers: heights become exact without anything being decoded */
    void sizesKnown(final int[] at, final float[] aspect) {
        if (!comic || count == 0) return;
        ensureTops();
        final boolean placed = getWidth() > 0;
        final int anchor = placed ? pageAt(cScrollY) : 0;
        final float within = placed ? (cScrollY - pageTop(anchor)) / Math.max(1f, pageHeight(anchor)) : 0;
        for (int k = 0; k < at.length; k++) learn(at[k], aspect[k]);
        if (placed) {
            cScrollY = pageTop(anchor) + within * pageHeight(anchor);
            clampComic();
            updateWindow();
        }
        invalidate();
    }

    private void ensureTops() {
        if (aspectOf.length != count) {
            final float[] next = new float[count];
            java.util.Arrays.fill(next, 0f);
            System.arraycopy(aspectOf, 0, next, 0, Math.min(aspectOf.length, count));
            aspectOf = next;
            topsDirty = true;
        }
        if (!topsDirty && topsOf.length == count + 1) return;
        topsOf = new float[count + 1];
        for (int i = 0; i < count; i++) topsOf[i + 1] = topsOf[i] + (aspectOf[i] > 0 ? aspectOf[i] : guess);
        topsDirty = false;
    }

    /** a page's real shape became known; pages not seen yet all share one fixed guess (the first shape seen) */
    private void learn(final int i, final float aspect) {
        ensureTops();
        if (i < 0 || i >= count || aspectOf[i] == aspect) return;
        if (!guessed) {
            guessed = true;
            guess = aspect;
            topsDirty = true;
            ensureTops();
        }
        aspectOf[i] = aspect;
        topsDirty = true;
    }

    private float pageHeight(final int i) {
        ensureTops();
        return (topsOf[i + 1] - topsOf[i]) * getWidth() * cZoom;
    }

    private float pageTop(final int i) {
        ensureTops();
        return topsOf[Math.max(0, Math.min(count, i))] * getWidth() * cZoom;
    }

    private float totalHeight() {
        return pageTop(count);
    }

    /** the page that holds this height (binary search) */
    private int pageAt(final float y) {
        ensureTops();
        final float units = y / Math.max(1f, getWidth() * cZoom);
        int lo = 0, hi = Math.max(0, count - 1);
        while (lo < hi) {
            final int mid = (lo + hi + 1) >>> 1;
            if (topsOf[mid] <= units) lo = mid; else hi = mid - 1;
        }
        return lo;
    }

    private void clampComic() {
        // zoomed out a little: the strip is centered; zoomed in: it can be panned
        cScrollX = cZoom < 1f ? -getWidth() * (1f - cZoom) / 2f : Math.max(0, Math.min(cScrollX, getWidth() * (cZoom - 1f)));
        cScrollY = Math.max(0, Math.min(cScrollY, Math.max(0, totalHeight() - getHeight())));
    }

    private void zoomComic(final float wanted, final float fx, final float fy) {
        final float z = Math.max(0.7f, Math.min(5f, wanted));
        final float ratio = z / cZoom;
        cScrollX = (cScrollX + fx) * ratio - fx;
        cScrollY = (cScrollY + fy) * ratio - fy;
        cZoom = z;
        clampComic();
        invalidate();
        checkComicIndex();
    }

    private void updateWindow() {
        if (count == 0) return;
        final int first = pageAt(cScrollY), last = pageAt(cScrollY + getHeight());
        if (first == lastFirst && last == lastLast) return; // only when the pages on screen change
        lastFirst = first;
        lastLast = last;
        host.wantRange(first, last);
    }

    /** the page in the middle of the screen is the current one */
    private void checkComicIndex() {
        if (count == 0 || getWidth() == 0) return;
        updateWindow();
        final int found = pageAt(cScrollY + getHeight() / 2f);
        if (found != index) {
            index = found;
            host.indexChanged(found);
        }
    }

    private void drawComic(final Canvas canvas) {
        if (count == 0) return;
        final int w = getWidth(), h = getHeight();
        final int first = pageAt(cScrollY);
        float top = pageTop(first) - cScrollY;
        for (int i = first; i < count && top < h; i++) {
            final float ph = pageHeight(i);
            final Page p = host.page(i);
            if (p != null && p.bmp != null && !p.failed) {
                matrix.reset();
                matrix.postScale(w * cZoom / p.bmp.getWidth(), ph / p.bmp.getHeight());
                matrix.postTranslate(-cScrollX, top);
                canvas.drawBitmap(p.bmp, matrix, paint);
            } else {
                // not loaded (or not readable): an empty page of the guessed size
                canvas.drawRect(-cScrollX, top, w * cZoom - cScrollX, top + ph, blank);
                textPaint.setColor(0xFF777777);
                textPaint.setAlpha(255);
                textPaint.setTextAlign(Paint.Align.CENTER);
                textPaint.setTextSize(getResources().getDisplayMetrics().density * 16);
                canvas.drawText(p != null && p.failed ? "Cannot show this file as an image" : String.valueOf(i + 1),
                        w / 2f - cScrollX, top + Math.min(ph, h) / 2f, textPaint);
            }
            // while the side column is shown the other pages sit a little darker, marking the one it talks about
            if (shading && i != index) canvas.drawRect(-cScrollX, top, w * cZoom - cScrollX, top + ph, shade);
            top += ph;
        }
        if (strip != null) strip.postInvalidate();
    }

    private final Paint shade = new Paint();

    private boolean comicTouch(final MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) glideId++; // before the detector, whose double tap starts a glide
        taps.onTouchEvent(e);
        comicPinch.onTouchEvent(e);
        if (velocity == null) velocity = VelocityTracker.obtain();
        velocity.addMovement(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                scroller.forceFinished(true);
                lastX = e.getX();
                lastY = e.getY();
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_POINTER_UP: {
                final int keep = e.getActionMasked() == MotionEvent.ACTION_POINTER_UP && e.getActionIndex() == 0 ? 1 : 0;
                lastX = e.getX(keep);
                lastY = e.getY(keep);
                break;
            }
            case MotionEvent.ACTION_MOVE:
                if (!comicPinch.isInProgress() && e.getPointerCount() == 1) {
                    cScrollX += lastX - e.getX();
                    cScrollY += lastY - e.getY();
                    clampComic();
                    invalidate();
                    checkComicIndex();
                }
                lastX = e.getX();
                lastY = e.getY();
                break;
            case MotionEvent.ACTION_UP:
                velocity.computeCurrentVelocity(1000);
                scroller.fling((int) cScrollX, (int) cScrollY, (int) -velocity.getXVelocity(), (int) -velocity.getYVelocity(),
                        (int) Math.min(0, cScrollX), (int) Math.max(0, getWidth() * (cZoom - 1f)), 0, (int) Math.max(0, totalHeight() - getHeight()));
                velocity.recycle();
                velocity = null;
                invalidate();
                break;
            default:
                break;
        }
        return true;
    }

    @Override
    public void computeScroll() {
        if (comic && scroller != null && scroller.computeScrollOffset()) {
            cScrollX = scroller.getCurrX();
            cScrollY = scroller.getCurrY();
            clampComic();
            invalidate();
            checkComicIndex();
        }
    }
}
