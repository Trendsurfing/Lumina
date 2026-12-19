package com.trendsurfing.lumina;

import android.content.Context;
import android.content.SharedPreferences;

/** 설정값 저장소. */
final class Prefs {
    static final String[] NAMES = {"ChatGPT", "Gemini", "Claude"};
    static final String[] PACKAGES = {
            "com.openai.chatgpt",
            "com.google.android.apps.bard",
            "com.anthropic.claude"
    };

    /** 오버레이 크기: 큰 패널, 작은 패널, 동그라미 */
    static final int OV_LARGE = 0, OV_SMALL = 1, OV_BUBBLE = 2;

    private Prefs() {}

    static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("lumina", Context.MODE_PRIVATE);
    }

    static int target(Context c) {
        int t = sp(c).getInt("target", 0);
        return (t < 0 || t >= NAMES.length) ? 0 : t;
    }

    static void setTarget(Context c, int t) { sp(c).edit().putInt("target", t).apply(); }

    static String targetName(Context c) { return NAMES[target(c)]; }

    static boolean mic(Context c) { return sp(c).getBoolean("mic", false); }

    static void setMic(Context c, boolean v) { sp(c).edit().putBoolean("mic", v).apply(); }

    static boolean speaker(Context c) { return sp(c).getBoolean("speaker", true); }

    static void setSpeaker(Context c, boolean v) { sp(c).edit().putBoolean("speaker", v).apply(); }

    static boolean photo(Context c) { return sp(c).getBoolean("photo", false); }

    static void setPhoto(Context c, boolean v) { sp(c).edit().putBoolean("photo", v).apply(); }

    /** true: 공유하기로 질문을 입력창에 넣기, false: 복사만 하고 앱 열기 */
    static boolean shareMode(Context c, int target) {
        return sp(c).getBoolean("share_" + target, true);
    }

    static void setShareMode(Context c, int target, boolean v) {
        sp(c).edit().putBoolean("share_" + target, v).apply();
    }

    static int overlayMode(Context c) { return sp(c).getInt("ov_mode", OV_LARGE); }

    static void setOverlayMode(Context c, int m) { sp(c).edit().putInt("ov_mode", m).apply(); }

    static int bubbleX(Context c) { return sp(c).getInt("bx", 0); }

    static int bubbleY(Context c) { return sp(c).getInt("by", 300); }

    static void setBubblePos(Context c, int x, int y) {
        sp(c).edit().putInt("bx", x).putInt("by", y).apply();
    }
}
