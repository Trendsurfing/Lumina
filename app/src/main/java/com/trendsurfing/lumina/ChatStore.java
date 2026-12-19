package com.trendsurfing.lumina;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 대화 기록과 '답변 기다리는 중' 상태를 앱 전체(메인 화면, 오버레이)가 함께 씀. */
final class ChatStore {

    static final class Msg {
        final boolean me;
        final String text;
        final String target;

        Msg(boolean me, String text, String target) {
            this.me = me;
            this.text = text;
            this.target = target;
        }
    }

    interface Listener {
        void onChatChanged();
    }

    private static final int MAX = 200;
    private static ChatStore inst;

    final List<Msg> msgs = new ArrayList<>();
    boolean awaiting;
    String lastQuestion = "";
    String lastAnswer = "";

    private final SharedPreferences sp;
    private final List<Listener> listeners = new ArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());

    static synchronized ChatStore get(Context c) {
        if (inst == null) inst = new ChatStore(c.getApplicationContext());
        return inst;
    }

    private ChatStore(Context c) {
        sp = c.getSharedPreferences("lumina_chat", Context.MODE_PRIVATE);
        load();
    }

    void addListener(Listener l) { if (!listeners.contains(l)) listeners.add(l); }

    void removeListener(Listener l) { listeners.remove(l); }

    private void changed() {
        save();
        main.post(() -> {
            for (Listener l : new ArrayList<>(listeners)) l.onChatChanged();
        });
    }

    void addQuestion(String text, String target) {
        msgs.add(new Msg(true, text, target));
        trim();
        awaiting = true;
        lastQuestion = text;
        changed();
    }

    void clear() {
        msgs.clear();
        awaiting = false;
        lastQuestion = "";
        lastAnswer = "";
        changed();
    }

    String latestAnswer() {
        for (int i = msgs.size() - 1; i >= 0; i--) if (!msgs.get(i).me) return msgs.get(i).text;
        return null;
    }

    /**
     * AI 앱에서 받은 답을 대화에 넣고, 스피커가 켜져 있으면 읽어줌.
     * force=false 이면 '답변 기다리는 중'일 때만 받음.
     */
    static boolean receive(Context c, String text, boolean force) {
        ChatStore s = get(c);
        if (text == null) return false;
        text = text.trim();
        if (text.isEmpty()) return false;
        if (!force && !s.awaiting) return false;
        if (text.equals(s.lastQuestion) || text.equals(s.lastAnswer)) return false;
        s.msgs.add(new Msg(false, text, Prefs.targetName(c)));
        s.trim();
        s.lastAnswer = text;
        s.awaiting = false;
        s.changed();
        if (Prefs.speaker(c)) Speaker.get(c).speak(text);
        return true;
    }

    /** 클립보드 글자 읽기 (앱이 화면 맨 앞에 있을 때만 안드로이드가 허용) */
    static String readClipboard(Context c) {
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return null;
            ClipData cd = cm.getPrimaryClip();
            if (cd == null || cd.getItemCount() == 0) return null;
            CharSequence t = cd.getItemAt(0).coerceToText(c);
            return t == null ? null : t.toString().trim();
        } catch (Exception e) {
            return null;
        }
    }

    static void copyToClipboard(Context c, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("루미나 질문", text));
        } catch (Exception ignored) {
        }
    }

    private void trim() {
        while (msgs.size() > MAX) msgs.remove(0);
    }

    private void save() {
        try {
            JSONArray a = new JSONArray();
            for (Msg m : msgs) {
                JSONObject o = new JSONObject();
                o.put("me", m.me);
                o.put("t", m.text);
                o.put("g", m.target);
                a.put(o);
            }
            sp.edit()
                    .putString("msgs", a.toString())
                    .putBoolean("awaiting", awaiting)
                    .putString("lq", lastQuestion)
                    .putString("la", lastAnswer)
                    .apply();
        } catch (Exception ignored) {
        }
    }

    private void load() {
        try {
            JSONArray a = new JSONArray(sp.getString("msgs", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                msgs.add(new Msg(o.optBoolean("me"), o.optString("t"), o.optString("g", "ChatGPT")));
            }
        } catch (Exception ignored) {
        }
        awaiting = sp.getBoolean("awaiting", false);
        lastQuestion = sp.getString("lq", "");
        lastAnswer = sp.getString("la", "");
        // 업데이트 시 한 번: 예전 자동 읽기로 잘못 들어간 기록(링크 등) 모두 지움
        if (!sp.getBoolean("cleared_v5", false)) {
            msgs.clear();
            awaiting = false;
            lastQuestion = "";
            lastAnswer = "";
            sp.edit().putBoolean("cleared_v5", true).apply();
            save();
        }
    }
}
