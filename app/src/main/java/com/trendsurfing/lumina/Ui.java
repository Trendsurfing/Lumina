package com.trendsurfing.lumina;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;

/** 색상과 자주 쓰는 모양 도우미. */
final class Ui {
    static final int PRIMARY = 0xFF5B6CF0;
    static final int PRIMARY2 = 0xFF8B5CF6;
    static final int BG = 0xFFF3F4F9;
    static final int CARD = 0xFFFFFFFF;
    static final int INK = 0xFF1F2333;
    static final int SUB = 0xFF4B5563;
    static final int MUTED = 0xFF6B7280;
    static final int LINE = 0xFFE3E6EF;
    static final int SEG = 0xFFEEF0F6;
    static final int SOFT = 0xFFC7CCF6;
    static final int GREEN = 0xFF16A34A;
    static final int AMBER = 0xFFF59E0B;
    static final int RED = 0xFFEF4444;

    private Ui() {}

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    static GradientDrawable stroke(int color, float radiusPx, int strokePx, int strokeColor) {
        GradientDrawable g = round(color, radiusPx);
        g.setStroke(strokePx, strokeColor);
        return g;
    }

    static GradientDrawable grad(float radiusPx) {
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, new int[]{PRIMARY, PRIMARY2});
        g.setCornerRadius(radiusPx);
        return g;
    }

    static GradientDrawable oval(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    static GradientDrawable gradOval() {
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{PRIMARY, PRIMARY2});
        g.setShape(GradientDrawable.OVAL);
        return g;
    }
}
