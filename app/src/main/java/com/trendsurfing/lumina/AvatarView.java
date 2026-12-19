package com.trendsurfing.lumina;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.io.File;

/** 기본 캐릭터를 직접 그리거나, 내 사진을 동그랗게 보여줌. 말하는 동안 움직임. */
final class AvatarView extends View {

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF();
    private Bitmap photo;
    private BitmapShader shader;
    private final Matrix m = new Matrix();
    private boolean speaking;
    private long start;
    private boolean halo = true;

    AvatarView(Context c) {
        super(c);
    }

    void setHalo(boolean h) {
        halo = h;
        invalidate();
    }

    void setPhoto(Bitmap b) {
        photo = b;
        shader = b == null ? null : new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        invalidate();
    }

    void setSpeaking(boolean s) {
        if (speaking == s) return;
        speaking = s;
        start = SystemClock.uptimeMillis();
        invalidate();
    }

    static File photoFile(Context c) {
        return new File(c.getFilesDir(), "avatar.jpg");
    }

    /** 저장된 설정에 맞춰 사진 또는 기본 캐릭터를 불러옴 */
    void loadFromPrefs() {
        Context c = getContext();
        File f = photoFile(c);
        if (Prefs.photo(c) && f.exists()) {
            setPhoto(BitmapFactory.decodeFile(f.getAbsolutePath()));
        } else {
            setPhoto(null);
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float size = Math.min(w, h);
        if (size <= 0) return;
        float cx = w / 2f, cy = h / 2f;
        float t = speaking ? (SystemClock.uptimeMillis() - start) / 1000f : 0f;

        if (halo) {
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x40A9AEF7);
            c.drawCircle(cx, cy, size * 0.5f, p);
        }

        if (photo != null && shader != null) {
            float pulse = speaking ? 1f + 0.035f * (float) Math.abs(Math.sin(t * 7)) : 1f;
            float rad = size * (halo ? 0.42f : 0.48f) * pulse;
            float scale = (rad * 2) / Math.min(photo.getWidth(), photo.getHeight());
            m.reset();
            m.setScale(scale, scale);
            m.postTranslate(cx - photo.getWidth() * scale / 2f, cy - photo.getHeight() * scale / 2f);
            shader.setLocalMatrix(m);
            p.setColor(0xFFFFFFFF); // 사진이 흐려지지 않도록 완전 불투명으로
            p.setShader(shader);
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(cx, cy, rad, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(size * 0.025f);
            p.setColor(Ui.PRIMARY);
            c.drawCircle(cx, cy, rad, p);
        } else {
            drawCharacter(c, cx, cy, size, t);
        }

        if (speaking) postInvalidateOnAnimation();
    }

    /** 260 x 260 단위 좌표로 그린 기본 캐릭터 */
    private void drawCharacter(Canvas c, float cx, float cy, float size, float t) {
        float u = size / 260f * (halo ? 1f : 1.12f);
        float bob = speaking ? (float) Math.sin(t * 8) * 3f : 0f;
        c.save();
        c.translate(cx, cy + bob * u);
        c.scale(u, u);

        float sw = 5f;

        // 옷깃
        path.reset();
        path.moveTo(-58, 90);
        path.lineTo(58, 90);
        path.lineTo(70, 122);
        path.quadTo(0, 132, -70, 122);
        path.close();
        fill(Ui.CARD);
        c.drawPath(path, p);
        stroke(Ui.PRIMARY, sw);
        c.drawPath(path, p);

        // 뒷머리
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(-100, -100, 100, 100, Ui.PRIMARY, Ui.PRIMARY2, Shader.TileMode.CLAMP));
        r.set(-98, -98, 98, 98);
        c.drawOval(r, p);
        r.set(-98, -10, 98, 96);
        c.drawRoundRect(r, 40, 40, p);
        p.setShader(null);

        // 헤드폰
        for (int s = -1; s <= 1; s += 2) {
            r.set(s < 0 ? -122 : 100, -34, s < 0 ? -100 : 122, 34);
            fill(Ui.CARD);
            c.drawRoundRect(r, 11, 11, p);
            stroke(Ui.PRIMARY, sw);
            c.drawRoundRect(r, 11, 11, p);
        }

        // 얼굴
        fill(0xFFFDEBD3);
        c.drawCircle(0, 8, 74, p);

        // 앞머리 (얼굴 안쪽으로만)
        c.save();
        path.reset();
        path.addCircle(0, 8, 74, Path.Direction.CW);
        c.clipPath(path);
        path.reset();
        path.moveTo(-90, -90);
        path.lineTo(90, -90);
        path.lineTo(90, -14);
        path.quadTo(62, -30, 42, -26);
        path.quadTo(30, -58, 4, -38);
        path.quadTo(-30, -18, -52, -44);
        path.quadTo(-70, -24, -90, -10);
        path.close();
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(-90, -90, 90, 0, Ui.PRIMARY, Ui.PRIMARY2, Shader.TileMode.CLAMP));
        c.drawPath(path, p);
        p.setShader(null);
        c.restore();

        stroke(Ui.PRIMARY, sw);
        c.drawCircle(0, 8, 74, p);

        // 눈 (가끔 깜빡임)
        long now = SystemClock.uptimeMillis();
        boolean blink = (now / 100) % 40 == 0;
        fill(Ui.INK);
        if (blink) {
            r.set(-36, 12, -18, 16);
            c.drawRoundRect(r, 2, 2, p);
            r.set(18, 12, 36, 16);
            c.drawRoundRect(r, 2, 2, p);
        } else {
            r.set(-38, 0, -16, 26);
            c.drawOval(r, p);
            r.set(16, 0, 38, 26);
            c.drawOval(r, p);
            fill(Ui.CARD);
            c.drawCircle(-31, 7, 4, p);
            c.drawCircle(23, 7, 4, p);
        }

        // 볼
        fill(0x99F7A9A9);
        r.set(-62, 30, -36, 44);
        c.drawOval(r, p);
        r.set(36, 30, 62, 44);
        c.drawOval(r, p);

        // 입
        if (speaking) {
            float open = 4f + 12f * (float) Math.abs(Math.sin(t * 11));
            fill(0xFF9F2D4F);
            r.set(-12, 40, 12, 40 + open);
            c.drawOval(r, p);
        } else {
            path.reset();
            path.moveTo(-16, 42);
            path.quadTo(0, 56, 16, 42);
            stroke(Ui.INK, 4.5f);
            p.setStrokeCap(Paint.Cap.ROUND);
            c.drawPath(path, p);
        }

        // 별
        drawStar(c, 52, -62, 20, 9);

        c.restore();
        if (!speaking) postInvalidateDelayed(100); // 깜빡임용
    }

    private void drawStar(Canvas c, float x, float y, float outer, float inner) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double a = Math.PI / 5 * i - Math.PI / 2;
            float rr = (i % 2 == 0) ? outer : inner;
            float px = x + (float) (Math.cos(a) * rr), py = y + (float) (Math.sin(a) * rr);
            if (i == 0) path.moveTo(px, py);
            else path.lineTo(px, py);
        }
        path.close();
        fill(0xFFFACC15);
        c.drawPath(path, p);
        stroke(0xFFCA8A04, 3);
        c.drawPath(path, p);
    }

    private void fill(int color) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
    }

    private void stroke(int color, float width) {
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(color);
    }
}
