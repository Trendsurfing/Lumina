package com.trendsurfing.lumina;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 안드로이드 기본 음성(TTS)으로 답변을 읽어줌. 무료, 인터넷 없이 동작. */
final class Speaker implements TextToSpeech.OnInitListener {

    interface Listener {
        void onSpeaking(boolean speaking);
    }

    private static Speaker inst;

    private final Context app;
    private final TextToSpeech tts;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new ArrayList<>();
    private boolean ready;
    private boolean koreanMissing;
    private String pending;
    private boolean speaking;
    private volatile String lastId = "";
    private int counter;

    static synchronized Speaker get(Context c) {
        if (inst == null) inst = new Speaker(c.getApplicationContext());
        return inst;
    }

    private Speaker(Context c) {
        app = c;
        tts = new TextToSpeech(c, this);
    }

    @Override
    public void onInit(int status) {
        main.post(() -> {
            ready = status == TextToSpeech.SUCCESS;
            if (!ready) return;
            int r = tts.setLanguage(Locale.KOREAN);
            koreanMissing = r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED;
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override
                public void onStart(String id) {
                    main.post(() -> setSpeaking(true));
                }

                @Override
                public void onDone(String id) {
                    if (id.equals(lastId)) main.post(() -> setSpeaking(false));
                }

                @Override
                @SuppressWarnings("deprecation")
                public void onError(String id) {
                    main.post(() -> setSpeaking(false));
                }

                @Override
                public void onStop(String id, boolean interrupted) {
                    main.post(() -> setSpeaking(false));
                }
            });
            if (pending != null) {
                String p = pending;
                pending = null;
                speak(p);
            }
        });
    }

    void addListener(Listener l) { if (!listeners.contains(l)) listeners.add(l); }

    void removeListener(Listener l) { listeners.remove(l); }

    boolean isSpeaking() { return speaking; }

    private void setSpeaking(boolean s) {
        if (speaking == s) return;
        speaking = s;
        for (Listener l : new ArrayList<>(listeners)) l.onSpeaking(s);
    }

    void speak(String text) {
        String t = clean(text);
        if (t.isEmpty()) return;
        if (!ready) {
            pending = t;
            return;
        }
        if (koreanMissing) {
            Toast.makeText(app, "한국어 음성 데이터가 없어요. 설정 > 텍스트 음성 변환에서 설치해 주세요.",
                    Toast.LENGTH_LONG).show();
        }
        tts.stop();
        List<String> parts = split(t, Math.min(TextToSpeech.getMaxSpeechInputLength() - 20, 900));
        String[] ids = new String[parts.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = "lumina-" + (counter++);
        lastId = ids[ids.length - 1];
        for (int i = 0; i < parts.size(); i++) {
            tts.speak(parts.get(i), i == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, ids[i]);
        }
    }

    void stop() {
        pending = null;
        if (ready) tts.stop();
        setSpeaking(false);
    }

    /** 마크다운 기호, 링크 주소, 이모지처럼 읽으면 어색한 것을 정리 */
    static String clean(String s) {
        if (s == null) return "";
        s = s.replaceAll("```[a-zA-Z0-9]*", " ");
        s = s.replaceAll("\\[([^\\]]+)\\]\\([^)]+\\)", "$1");
        s = s.replaceAll("https?://\\S+", " 링크 ");
        s = s.replaceAll("[*#`>|~]", " ");
        s = s.replaceAll("(?m)^\\s*[-•]\\s+", "");
        s = s.replaceAll("[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{FE0F}]", "");
        s = s.replaceAll("[ \\t]+", " ");
        s = s.replaceAll("\\n{2,}", "\n");
        return s.trim();
    }

    private static List<String> split(String s, int max) {
        List<String> out = new ArrayList<>();
        if (max < 100) max = 100;
        while (s.length() > max) {
            int cut = -1;
            for (String sep : new String[]{"\n", ". ", "? ", "! ", "다. ", "요. ", ", ", " "}) {
                int i = s.lastIndexOf(sep, max);
                if (i > max / 3) {
                    cut = i + sep.length();
                    break;
                }
            }
            if (cut <= 0) cut = max;
            out.add(s.substring(0, cut));
            s = s.substring(cut);
        }
        if (!s.trim().isEmpty()) out.add(s);
        return out;
    }
}
