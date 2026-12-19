package com.trendsurfing.lumina;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** 마이크, 스피커, 화살표 같은 아이콘을 선으로 그림 (24x24 기준). */
final class IconView extends View {
    static final int MIC = 0, SPEAKER = 1, ARROW = 2, CLOSE = 3, PASTE = 4, RESIZE = 5;

    private final int type;
    private boolean off;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF();

    IconView(Context c, int type, int color) {
        super(c);
        this.type = type;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(color);
    }

    void setColor(int color) {
        p.setColor(color);
        invalidate();
    }

    void setOff(boolean o) {
        off = o;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight()) / 24f;
        if (s <= 0) return;
        c.save();
        c.translate((getWidth() - 24 * s) / 2f, (getHeight() - 24 * s) / 2f);
        c.scale(s, s);
        p.setStrokeWidth(2f);
        switch (type) {
            case MIC:
                r.set(9, 2.5f, 15, 14.5f);
                c.drawRoundRect(r, 3, 3, p);
                path.reset();
                path.moveTo(5.5f, 11);
                path.cubicTo(5.5f, 15, 8.5f, 18, 12, 18);
                path.cubicTo(15.5f, 18, 18.5f, 15, 18.5f, 11);
                c.drawPath(path, p);
                c.drawLine(12, 18, 12, 21.5f, p);
                c.drawLine(9, 21.5f, 15, 21.5f, p);
                if (off) c.drawLine(4, 3, 20, 21, p);
                break;
            case SPEAKER:
                path.reset();
                path.moveTo(3.5f, 9);
                path.lineTo(7.5f, 9);
                path.lineTo(12.5f, 4.5f);
                path.lineTo(12.5f, 19.5f);
                path.lineTo(7.5f, 15);
                path.lineTo(3.5f, 15);
                path.close();
                c.drawPath(path, p);
                if (off) {
                    c.drawLine(16.5f, 9.5f, 21.5f, 14.5f, p);
                    c.drawLine(21.5f, 9.5f, 16.5f, 14.5f, p);
                } else {
                    r.set(9.5f, 8.5f, 16.5f, 15.5f);
                    c.drawArc(r, -50, 100, false, p);
                    r.set(7, 5, 21, 19);
                    c.drawArc(r, -50, 100, false, p);
                }
                break;
            case ARROW:
                p.setStrokeWidth(2.6f);
                c.drawLine(12, 19.5f, 12, 5, p);
                path.reset();
                path.moveTo(6, 11);
                path.lineTo(12, 5);
                path.lineTo(18, 11);
                c.drawPath(path, p);
                break;
            case CLOSE:
                c.drawLine(6, 6, 18, 18, p);
                c.drawLine(18, 6, 6, 18, p);
                break;
            case PASTE:
                r.set(5.5f, 4.5f, 18.5f, 21);
                c.drawRoundRect(r, 2.5f, 2.5f, p);
                r.set(9, 2.5f, 15, 6.5f);
                c.drawRoundRect(r, 1.5f, 1.5f, p);
                c.drawLine(9, 12, 15, 12, p);
                c.drawLine(9, 16, 13, 16, p);
                break;
            case RESIZE:
                path.reset();
                path.moveTo(14, 4);
                path.lineTo(20, 4);
                path.lineTo(20, 10);
                path.moveTo(20, 4);
                path.lineTo(13.5f, 10.5f);
                path.moveTo(10, 20);
                path.lineTo(4, 20);
                path.lineTo(4, 14);
                path.moveTo(4, 20);
                path.lineTo(10.5f, 13.5f);
                c.drawPath(path, p);
                break;
            default:
                break;
        }
        c.restore();
    }
}
