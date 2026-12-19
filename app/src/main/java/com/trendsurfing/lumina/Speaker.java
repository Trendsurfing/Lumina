package com.trendsurfing.lumina;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 휴대폰에 들어 있는 음성 엔진으로 답변을 읽어줌 (무료).
 * Google 음성 엔진이 있으면 그것을 쓰고, 한국어 목소리 중 가장 품질 좋은 것을 자동 선택.
 */
final class Speaker implements TextToSpeech.OnInitListener {

    interface Listener {
        void onSpeaking(boolean speaking);
    }

    static final String GOOGLE_TTS = "com.google.android.tts";
    private static Speaker inst;

    private final Context app;
    private TextToSpeech tts;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new ArrayList<>();
    private boolean ready;
    private boolean failed;
    private boolean triedFallback;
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
        String engine = hasGoogleTts(c) ? GOOGLE_TTS : null;
        tts = engine == null ? new TextToSpeech(c, this) : new TextToSpeech(c, this, engine);
    }

    private static boolean hasGoogleTts(Context c) {
        try {
            c.getPackageManager().getPackageInfo(GOOGLE_TTS, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public void onInit(int status) {
        main.post(() -> {
            if (status != TextToSpeech.SUCCESS) {
                // Google 엔진이 안 되면 휴대폰 기본 엔진(삼성 등)으로 한 번 더 시도
                if (!triedFallback) {
                    triedFallback = true;
                    try { tts.shutdown(); } catch (Exception ignored) { }
                    tts = new TextToSpeech(app, this);
                    return;
                }
                failed = true;
                toast("이 휴대폰의 음성 엔진을 쓸 수 없어요. 설정 > 텍스트 음성 변환을 확인해 주세요.");
                return;
            }
            ready = true;
            tts.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            int r = tts.setLanguage(Locale.KOREAN);
            koreanMissing = r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED;
            applyVoice();
            tts.setSpeechRate(1.0f);
            tts.setPitch(1.0f);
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
                public void onError(String id, int code) {
                    main.post(() -> {
                        setSpeaking(false);
                        if (code == TextToSpeech.ERROR_NETWORK || code == TextToSpeech.ERROR_NETWORK_TIMEOUT) {
                            toast("인터넷이 필요한 목소리예요. 연결을 확인하거나 설정에서 다른 목소리를 골라주세요.");
                        }
                    });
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

    // ───────────── 목소리 고르기 ─────────────

    /** 설치된 한국어 목소리 목록 (좋은 순) */
    List<Voice> koreanVoices() {
        List<Voice> out = new ArrayList<>();
        if (!ready) return out;
        try {
            Set<Voice> vs = tts.getVoices();
            if (vs == null) return out;
            for (Voice v : vs) {
                Locale l = v.getLocale();
                if (l == null || !"ko".equals(l.getLanguage())) continue;
                Set<String> f = v.getFeatures();
                if (f != null && f.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
                out.add(v);
            }
        } catch (Exception ignored) {
        }
        Collections.sort(out, (a, b) -> score(b) - score(a));
        return out;
    }

    private static int score(Voice v) {
        int s = v.getQuality();
        if (v.isNetworkConnectionRequired()) s += 60; // 인터넷 목소리가 보통 더 자연스러움
        if (v.getLatency() >= Voice.LATENCY_VERY_HIGH) s -= 100;
        return s;
    }

    private void applyVoice() {
        String saved = Prefs.sp(app).getString("voice", null);
        List<Voice> list = koreanVoices();
        if (list.isEmpty()) return;
        Voice pick = list.get(0);
        if (saved != null) {
            for (Voice v : list) if (v.getName().equals(saved)) pick = v;
        }
        try {
            tts.setVoice(pick);
        } catch (Exception ignored) {
        }
    }

    void chooseVoice(String name, String preview) {
        Prefs.sp(app).edit().putString("voice", name).apply();
        if (!ready) return;
        applyVoice();
        speakNow(preview);
    }

    static String describe(Voice v, int index) {
        String q;
        int quality = v.getQuality();
        if (quality >= Voice.QUALITY_VERY_HIGH) q = "최고 음질";
        else if (quality >= Voice.QUALITY_HIGH) q = "고음질";
        else q = "보통 음질";
        return "목소리 " + (index + 1) + " · " + q + (v.isNetworkConnectionRequired() ? " · 인터넷 필요" : " · 인터넷 없이");
    }

    // ───────────── 말하기 ─────────────

    void addListener(Listener l) { if (!listeners.contains(l)) listeners.add(l); }

    void removeListener(Listener l) { listeners.remove(l); }

    boolean isSpeaking() { return speaking; }

    private void setSpeaking(boolean s) {
        if (speaking == s) return;
        speaking = s;
        for (Listener l : new ArrayList<>(listeners)) l.onSpeaking(s);
    }

    /** 스피커 설정과 관계없이 바로 읽기 (미리 듣기용) */
    void speakNow(String text) {
        speak(text);
    }

    void speak(String text) {
        String t = clean(text);
        if (t.isEmpty()) return;
        if (failed) {
            toast("음성 엔진을 쓸 수 없어요. 설정 > 텍스트 음성 변환을 확인해 주세요.");
            return;
        }
        if (!ready) {
            pending = t;
            return;
        }
        if (koreanMissing) {
            toast("한국어 음성 데이터가 없어요. 설정 > 텍스트 음성 변환에서 한국어를 설치해 주세요.");
        }
        warnIfMuted();
        tts.stop();
        List<String> parts = split(t, Math.min(TextToSpeech.getMaxSpeechInputLength() - 20, 900));
        String[] ids = new String[parts.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = "lumina-" + (counter++);
        lastId = ids[ids.length - 1];
        Bundle params = new Bundle();
        params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f);
        for (int i = 0; i < parts.size(); i++) {
            tts.speak(parts.get(i), i == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, params, ids[i]);
        }
    }

    private void warnIfMuted() {
        try {
            AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            if (am != null && am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
                toast("미디어 음량이 0이에요. 음량 버튼으로 미디어 소리를 올려주세요.");
            }
        } catch (Exception ignored) {
        }
    }

    void stop() {
        pending = null;
        if (ready) tts.stop();
        setSpeaking(false);
    }

    private void toast(String s) {
        Toast.makeText(app, s, Toast.LENGTH_LONG).show();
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
