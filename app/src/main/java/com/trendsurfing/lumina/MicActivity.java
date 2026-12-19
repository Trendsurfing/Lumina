package com.trendsurfing.lumina;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

/**
 * 패널의 마이크 버튼: 위쪽에 작은 카드를 띄워 말을 듣고,
 * 알아들은 문장을 클립보드에 복사해 둠 → AI 앱 입력창에 붙여넣기.
 */
public class MicActivity extends Activity {

    private static final int REQ_MIC = 21;
    static MicActivity active;

    private SpeechRecognizer rec;
    private TextView title, heard;
    private boolean finished;

    static void cancel() {
        if (active != null) active.close();
    }

    private int dp(float v) { return Ui.dp(this, v); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        active = this;
        Speaker.get(this).stop();

        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> close());

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(12), dp(10), dp(12));
        card.setBackground(Ui.stroke(Color.WHITE, dp(20), Math.max(1, dp(1)), Ui.SOFT));
        card.setElevation(dp(10));
        card.setOnClickListener(v -> { });

        FrameLayout micCircle = new FrameLayout(this);
        micCircle.setBackground(Ui.gradOval());
        micCircle.addView(new IconView(this, IconView.MIC, Color.WHITE),
                new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        card.addView(micCircle, new LinearLayout.LayoutParams(dp(46), dp(46)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(12), 0, dp(8), 0);
        title = new TextView(this);
        title.setText("듣는 중… 질문을 말해 주세요");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTextColor(Ui.INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        texts.addView(title);
        heard = new TextView(this);
        heard.setText("말이 끝나면 복사해 둘게요");
        heard.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        heard.setTextColor(Ui.MUTED);
        heard.setMaxLines(3);
        texts.addView(heard);
        card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        FrameLayout x = new FrameLayout(this);
        x.addView(new IconView(this, IconView.CLOSE, Ui.MUTED),
                new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        x.setOnClickListener(v -> close());
        card.addView(x, new LinearLayout.LayoutParams(dp(40), dp(40)));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        lp.setMargins(dp(12), dp(40), dp(12), 0);
        root.addView(card, lp);
        setContentView(root);

        OverlayService.refreshState();

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            start();
        } else {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        if (req != REQ_MIC) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            start();
        } else {
            toast("마이크 권한을 허용해야 음성으로 질문할 수 있어요");
            close();
        }
    }

    private void start() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            toast("이 휴대폰에서 음성 인식을 쓸 수 없어요 (Google 앱이 필요해요)");
            close();
            return;
        }
        try {
            rec = SpeechRecognizer.createSpeechRecognizer(this);
            rec.setRecognitionListener(listener);
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR");
            i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            rec.startListening(i);
        } catch (Exception e) {
            toast("음성 인식을 시작하지 못했어요");
            close();
        }
    }

    private final RecognitionListener listener = new RecognitionListener() {
        @Override public void onReadyForSpeech(Bundle params) {}
        @Override public void onBeginningOfSpeech() {}
        @Override public void onRmsChanged(float rmsdB) {}
        @Override public void onBufferReceived(byte[] buffer) {}
        @Override public void onEvent(int eventType, Bundle params) {}

        @Override
        public void onEndOfSpeech() {
            title.setText("알아듣는 중…");
        }

        @Override
        public void onPartialResults(Bundle partial) {
            ArrayList<String> r = partial.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            if (r != null && !r.isEmpty() && !r.get(0).trim().isEmpty()) {
                heard.setText(r.get(0));
                heard.setTextColor(Ui.INK);
            }
        }

        @Override
        public void onResults(Bundle results) {
            ArrayList<String> r = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            String q = (r == null || r.isEmpty()) ? "" : r.get(0).trim();
            if (q.isEmpty()) {
                toast("말소리를 못 들었어요. 다시 눌러주세요");
            } else {
                ChatStore.copyToClipboard(MicActivity.this, q);
                ChatStore.get(MicActivity.this).addQuestion(q, Prefs.targetName(MicActivity.this));
                Toast.makeText(MicActivity.this,
                        "질문을 복사했어요. 입력창을 길게 눌러 '붙여넣기' 하세요", Toast.LENGTH_LONG).show();
            }
            close();
        }

        @Override
        public void onError(int error) {
            if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                toast("말소리를 못 들었어요. 다시 눌러주세요");
            } else if (error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) {
                toast("인터넷 연결을 확인해 주세요");
            } else if (error != SpeechRecognizer.ERROR_CLIENT) {
                toast("음성 인식 오류가 났어요 (" + error + ")");
            }
            close();
        }
    };

    @SuppressWarnings("deprecation")
    private void close() {
        if (finished) return;
        finished = true;
        if (rec != null) {
            try {
                rec.cancel();
                rec.destroy();
            } catch (Exception ignored) {
            }
            rec = null;
        }
        if (active == this) active = null;
        finish();
        overridePendingTransition(0, 0);
        OverlayService.refreshState();
    }

    @Override
    protected void onDestroy() {
        if (!finished) {
            finished = true;
            if (rec != null) {
                try {
                    rec.destroy();
                } catch (Exception ignored) {
                }
            }
        }
        if (active == this) active = null;
        OverlayService.refreshState();
        super.onDestroy();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
