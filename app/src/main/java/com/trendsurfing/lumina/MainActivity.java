package com.trendsurfing.lumina;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

public class MainActivity extends Activity implements ChatStore.Listener, Speaker.Listener {

    static final String EXTRA_SETTINGS = "settings";
    private static final int REQ_PICK = 11, REQ_MIC = 12, REQ_NOTI = 13;

    /** true: 설정·대화기록 화면으로 열림 / false: 켜자마자 AI 앱 + 위쪽 패널로 전환 */
    private boolean settingsMode;
    private boolean launching;
    private View permBanner;

    private final Handler h = new Handler(Looper.getMainLooper());
    private ChatStore store;
    private Speaker speaker;

    private final TextView[] tabs = new TextView[3];
    private TextView statusText;
    private View statusDot;
    private FrameLayout micBtn, spkBtn, sendBtn;
    private IconView micIcon, spkIcon;
    private AvatarView avatar;
    private LinearLayout chat;
    private ScrollView chatScroll;
    private EditText input;

    private SpeechRecognizer rec;
    private boolean listening;
    private boolean resumed;
    private int silentRounds;
    private final Runnable listenRunnable = this::startListening;

    // ───────────────────────── 생명주기 ─────────────────────────

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Color.WHITE);
        getWindow().setNavigationBarColor(Ui.BG);
        store = ChatStore.get(this);
        speaker = Speaker.get(this);
        settingsMode = getIntent().getBooleanExtra(EXTRA_SETTINGS, false);
        if (Intent.ACTION_SEND.equals(getIntent().getAction()) && OverlayService.isRunning()) {
            // AI 앱에서 '공유 → 루미나' 로 답을 보낸 경우: 받고 바로 AI 앱으로 돌아감
            handleShare(getIntent());
            finish();
            return;
        }
        setContentView(build());
        avatar.loadFromPrefs();
        store.addListener(this);
        speaker.addListener(this);
        renderAll();
        handleShare(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        settingsMode = intent.getBooleanExtra(EXTRA_SETTINGS, false);
        handleShare(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        boolean canOverlay = Settings.canDrawOverlays(this);
        if (!settingsMode && canOverlay) {
            launchPanel();
            return;
        }
        OverlayService.setHidden(true);
        if (permBanner != null) permBanner.setVisibility(canOverlay ? View.GONE : View.VISIBLE);
        renderAll();
        if (Prefs.mic(this)) startListening();
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        stopListening();
        OverlayService.setHidden(false);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        // 설정 화면에서 뒤로가기 → AI 앱 + 패널로 돌아감
        if (Settings.canDrawOverlays(this)) launchPanel();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        store.removeListener(this);
        speaker.removeListener(this);
        if (rec != null) {
            rec.destroy();
            rec = null;
        }
        super.onDestroy();
    }

    /** 예전에는 여기서 클립보드를 자동으로 읽었으나, 지금은 아바타를 눌렀을 때만 읽음 */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        // 클립보드는 자동으로 읽지 않음: 아바타를 눌렀을 때만 가져옴
    }

    @Override
    public void onChatChanged() {
        renderChat();
        renderStatus();
    }

    @Override
    public void onSpeaking(boolean s) {
        avatar.setSpeaking(s);
        renderStatus();
        if (s) {
            stopListening(); // 내 목소리를 다시 듣지 않도록
        } else if (resumed && Prefs.mic(this)) {
            h.postDelayed(listenRunnable, 500);
        }
    }

    // ───────────────────────── 화면 만들기 ─────────────────────────

    private int dp(float v) { return Ui.dp(this, v); }

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        root.addView(buildHeader());
        root.addView(line());
        permBanner = buildPermBanner();
        root.addView(permBanner);
        root.addView(buildStatusRow());
        root.addView(buildAvatarArea());
        root.addView(line());

        chatScroll = new ScrollView(this);
        chatScroll.setFillViewport(true);
        chatScroll.setVerticalScrollBarEnabled(false);
        chat = new LinearLayout(this);
        chat.setOrientation(LinearLayout.VERTICAL);
        chat.setPadding(dp(16), dp(16), dp(16), dp(8));
        chatScroll.addView(chat, new ViewGroup.LayoutParams(-1, -2));
        root.addView(chatScroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        root.addView(buildInput());
        return root;
    }

    private View buildPermBanner() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(14), dp(16), dp(14));
        box.setBackground(Ui.stroke(0xFFEEF0FF, dp(18), Math.max(1, dp(1)), Ui.SOFT));
        TextView t = text("처음 한 번만 설정해 주세요", 16, Ui.INK, true);
        box.addView(t);
        TextView d = text("'다른 앱 위에 표시'를 허용하면, 루미나를 켤 때 ChatGPT가 아래에 뜨고 루미나는 위쪽만 덮어요.",
                14, Ui.SUB, false);
        d.setLineSpacing(0, 1.25f);
        box.addView(d, margin(-1, -2, 0, 6, 0, 10));
        TextView go = text("허용하러 가기", 15, Color.WHITE, true);
        go.setGravity(Gravity.CENTER);
        go.setPadding(dp(16), dp(12), dp(16), dp(12));
        go.setBackground(Ui.grad(dp(999)));
        go.setOnClickListener(v -> startActivity(new Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));
        box.addView(go, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dp(12), dp(10), dp(12), 0);
        box.setLayoutParams(lp);
        box.setVisibility(View.GONE);
        return box;
    }

    private View line() {
        View v = new View(this);
        v.setBackgroundColor(Ui.LINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(-1, Math.max(1, dp(1))));
        return v;
    }

    private View buildHeader() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(Color.WHITE);
        row.setPadding(dp(14), dp(10), dp(12), dp(10));

        TextView title = text("루미나", 20, Ui.INK, true);
        row.addView(title);

        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setPadding(dp(3), dp(3), dp(3), dp(3));
        seg.setBackground(Ui.stroke(Ui.SEG, dp(999), Math.max(1, dp(1)), Ui.LINE));
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView t = text(Prefs.NAMES[i], 14, Ui.MUTED, false);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(4), dp(9), dp(4), dp(9));
            t.setSingleLine(true);
            t.setOnClickListener(v -> onTab(idx));
            tabs[i] = t;
            seg.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(0, -2, 1f);
        segLp.setMargins(dp(10), 0, dp(10), 0);
        row.addView(seg, segLp);

        TextView me = text("루", 17, Color.WHITE, true);
        me.setGravity(Gravity.CENTER);
        me.setBackground(Ui.gradOval());
        me.setOnClickListener(v -> showMenu());
        row.addView(me, new LinearLayout.LayoutParams(dp(42), dp(42)));
        return row;
    }

    private View buildStatusRow() {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(10), dp(16), dp(4));

        row.addView(text("루미나", 15, Ui.SUB, true), margin(-2, -2, 0, 0, 12, 0));

        statusDot = new View(this);
        statusDot.setBackground(Ui.oval(Ui.GREEN));
        row.addView(statusDot, margin(dp(9), dp(9), 0, 0, 6, 0));
        statusText = text("대기 중", 14, Ui.MUTED, false);
        row.addView(statusText, margin(-2, -2, 0, 0, 12, 0));

        micIcon = new IconView(this, IconView.MIC, Ui.PRIMARY);
        micBtn = circleButton(micIcon);
        micBtn.setOnClickListener(v -> toggleMic());
        micBtn.setContentDescription("마이크 켜기/끄기");
        row.addView(micBtn, margin(dp(44), dp(44), 0, 0, 8, 0));

        spkIcon = new IconView(this, IconView.SPEAKER, Ui.PRIMARY);
        spkBtn = circleButton(spkIcon);
        spkBtn.setOnClickListener(v -> toggleSpeaker());
        spkBtn.setContentDescription("스피커 켜기/끄기");
        row.addView(spkBtn, margin(dp(44), dp(44), 0, 0, 10, 0));

        TextView resize = pill("AI 앱 위에 띄우기");
        resize.setOnClickListener(v -> startOverlay());
        row.addView(resize, margin(-2, -2, 0, 0, 8, 0));

        TextView av = pill("아바타 설정");
        av.setOnClickListener(v -> avatarMenu());
        row.addView(av, margin(-2, -2, 0, 0, 0, 0));

        hs.addView(row);
        return hs;
    }

    private View buildAvatarArea() {
        FrameLayout f = new FrameLayout(this);
        GradientDrawable glow = new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setColors(new int[]{0xFFDCDDFB, 0x00F3F4F9});
        glow.setGradientRadius(dp(170));
        f.setBackground(glow);
        avatar = new AvatarView(this);
        avatar.setOnClickListener(v -> onAvatarTap());
        avatar.setOnLongClickListener(v -> {
            avatarMenu();
            return true;
        });
        f.addView(avatar, new FrameLayout.LayoutParams(dp(160), dp(160), Gravity.CENTER));
        f.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(184)));
        return f;
    }

    private View buildInput() {
        FrameLayout box = new FrameLayout(this);
        box.setBackground(Ui.stroke(Color.WHITE, dp(26), Math.max(1, dp(1)), Ui.LINE));

        input = new EditText(this);
        input.setBackground(null);
        input.setHint("무엇이든 물어보세요");
        input.setHintTextColor(0xFF9CA3AF);
        input.setTextColor(Ui.INK);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setMinHeight(dp(96));
        input.setMaxLines(6);
        input.setPadding(dp(20), dp(16), dp(72), dp(16));
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable e) { renderSend(); }
        });
        box.addView(input, new FrameLayout.LayoutParams(-1, -2));

        IconView arrow = new IconView(this, IconView.ARROW, Color.WHITE);
        sendBtn = new FrameLayout(this);
        sendBtn.setBackground(Ui.gradOval());
        sendBtn.addView(arrow, new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER));
        sendBtn.setOnClickListener(v -> send());
        sendBtn.setContentDescription("보내기");
        FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(dp(52), dp(52), Gravity.BOTTOM | Gravity.END);
        sl.setMargins(0, 0, dp(10), dp(10));
        box.addView(sendBtn, sl);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dp(12), dp(6), dp(12), dp(12));
        box.setLayoutParams(lp);
        return box;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView pill(String s) {
        TextView t = text(s, 14, Ui.SUB, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(10), dp(16), dp(10));
        t.setBackground(Ui.stroke(Color.WHITE, dp(999), Math.max(1, dp(1)), Ui.LINE));
        return t;
    }

    private FrameLayout circleButton(IconView icon) {
        FrameLayout f = new FrameLayout(this);
        f.addView(icon, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        return f;
    }

    private LinearLayout.LayoutParams margin(int w, int hgt, int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, hgt);
        lp.setMargins(dp(l), dp(t), dp(r), dp(b));
        return lp;
    }

    // ───────────────────────── 화면 갱신 ─────────────────────────

    private void renderAll() {
        renderTabs();
        renderToggles();
        renderStatus();
        renderChat();
        renderSend();
    }

    private void renderTabs() {
        int sel = Prefs.target(this);
        for (int i = 0; i < 3; i++) {
            TextView t = tabs[i];
            if (i == sel) {
                t.setText(Prefs.NAMES[i] + " ▾");
                t.setTextColor(Color.WHITE);
                t.setTypeface(Typeface.DEFAULT_BOLD);
                t.setBackground(Ui.grad(dp(999)));
            } else {
                t.setText(Prefs.NAMES[i]);
                t.setTextColor(Ui.MUTED);
                t.setTypeface(Typeface.DEFAULT);
                t.setBackground(null);
            }
        }
    }

    private void renderToggles() {
        styleToggle(micBtn, micIcon, Prefs.mic(this));
        styleToggle(spkBtn, spkIcon, Prefs.speaker(this));
    }

    private void styleToggle(FrameLayout btn, IconView icon, boolean on) {
        if (on) {
            btn.setBackground(Ui.gradOval());
            icon.setColor(Color.WHITE);
            icon.setOff(false);
        } else {
            GradientDrawable g = Ui.oval(Color.WHITE);
            g.setStroke(Math.max(1, dp(1)), Ui.SOFT);
            btn.setBackground(g);
            icon.setColor(0xFF9CA3AF);
            icon.setOff(true);
        }
    }

    private void renderStatus() {
        String s;
        int color;
        if (speaker.isSpeaking()) {
            s = "말하는 중";
            color = Ui.PRIMARY2;
        } else if (listening) {
            s = "듣는 중";
            color = Ui.RED;
        } else if (store.awaiting) {
            s = Prefs.targetName(this) + " 답변 기다리는 중";
            color = Ui.AMBER;
        } else {
            s = "대기 중";
            color = Ui.GREEN;
        }
        statusText.setText(s);
        statusDot.setBackground(Ui.oval(color));
    }

    private void renderSend() {
        boolean has = input.getText().toString().trim().length() > 0;
        sendBtn.setAlpha(has ? 1f : 0.45f);
    }

    private void renderChat() {
        chat.removeAllViews();
        if (store.msgs.isEmpty()) {
            TextView hint = text("질문을 보내면 선택한 AI 앱이 열려요.\n그 앱에서 답을 복사한 뒤\n아바타를 누르면 루미나가 읽어드려요.",
                    14, Ui.MUTED, false);
            hint.setGravity(Gravity.CENTER);
            hint.setLineSpacing(0, 1.3f);
            chat.addView(hint, margin(-1, -2, 0, 24, 0, 0));
            return;
        }
        int maxW = (int) (getResources().getDisplayMetrics().widthPixels * 0.78f);
        for (ChatStore.Msg m : store.msgs) {
            LinearLayout wrap = new LinearLayout(this);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setGravity(m.me ? Gravity.END : Gravity.START);

            TextView b = text(m.text, 16, m.me ? Color.WHITE : Ui.INK, false);
            b.setMaxWidth(maxW);
            b.setLineSpacing(0, 1.25f);
            b.setPadding(dp(18), dp(12), dp(18), dp(12));
            if (m.me) {
                b.setBackground(Ui.grad(dp(22)));
            } else {
                b.setBackground(Ui.stroke(Color.WHITE, dp(22), Math.max(1, dp(1)), Ui.LINE));
                final String txt = m.text;
                b.setOnClickListener(v -> speaker.speak(txt));
                b.setOnLongClickListener(v -> {
                    ChatStore.copyToClipboard(this, txt);
                    toast("답변을 복사했어요");
                    return true;
                });
            }
            wrap.addView(b);

            TextView cap = text(m.me ? m.target + "에 붙여넣을 질문" : m.target + " 답변 · 누르면 다시 읽기",
                    12, Ui.MUTED, false);
            wrap.addView(cap, margin(-2, -2, 6, 6, 6, 0));

            chat.addView(wrap, margin(-1, -2, 0, 0, 0, 14));
        }
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
    }

    // ───────────────────────── 동작 ─────────────────────────

    private void onTab(int idx) {
        if (idx != Prefs.target(this)) {
            Prefs.setTarget(this, idx);
            renderTabs();
            renderStatus();
            return;
        }
        // 이미 선택된 탭을 누르면 ▾ 메뉴
        boolean share = Prefs.shareMode(this, idx);
        String name = Prefs.NAMES[idx];
        String[] items = {
                (share ? "✓ " : "   ") + "공유하기로 입력창에 넣기",
                (!share ? "✓ " : "   ") + "복사만 하고 앱 열기 (직접 붙여넣기)",
                "   " + name + " 앱 바로 열기"
        };
        dialog().setTitle(name + " 질문 전달 방식")
                .setItems(items, (d, which) -> {
                    if (which == 0) Prefs.setShareMode(this, idx, true);
                    else if (which == 1) Prefs.setShareMode(this, idx, false);
                    else openTargetApp(idx);
                })
                .show();
    }

    private void send() {
        String q = input.getText().toString().trim();
        if (q.isEmpty()) {
            toast("질문을 입력해 주세요");
            return;
        }
        int t = Prefs.target(this);
        if (!isInstalled(Prefs.PACKAGES[t])) {
            askInstall(t);
            return;
        }
        speaker.stop();
        store.addQuestion(q, Prefs.NAMES[t]);
        input.setText("");
        ChatStore.copyToClipboard(this, q);

        if (Prefs.shareMode(this, t)) {
            Intent share = new Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, q)
                    .setPackage(Prefs.PACKAGES[t])
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                if (share.resolveActivity(getPackageManager()) != null) {
                    startActivity(share);
                    toast("전송을 누르고, 답을 복사한 뒤 아바타를 누르세요");
                    return;
                }
            } catch (Exception ignored) {
            }
        }
        if (openTargetApp(t)) {
            toast("질문을 복사했어요. 입력창을 길게 눌러 붙여넣으세요");
        }
    }

    private boolean isInstalled(String pkg) {
        return getPackageManager().getLaunchIntentForPackage(pkg) != null;
    }

    private boolean openTargetApp(int t) {
        Intent launch = getPackageManager().getLaunchIntentForPackage(Prefs.PACKAGES[t]);
        if (launch == null) {
            askInstall(t);
            return false;
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(launch);
        return true;
    }

    private void askInstall(int t) {
        String pkg = Prefs.PACKAGES[t];
        dialog().setTitle(Prefs.NAMES[t] + " 앱이 없어요")
                .setMessage("Play 스토어에서 " + Prefs.NAMES[t] + " 앱을 설치하고 로그인한 뒤 다시 시도해 주세요.")
                .setPositiveButton("설치하러 가기", (d, w) -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pkg)));
                    } catch (Exception e) {
                        startActivity(new Intent(Intent.ACTION_VIEW,
                                Uri.parse("https://play.google.com/store/apps/details?id=" + pkg)));
                    }
                })
                .setNegativeButton("닫기", null)
                .show();
    }

    private void onAvatarTap() {
        if (speaker.isSpeaking()) {
            speaker.stop();
            return;
        }
        String clip = ChatStore.readClipboard(this);
        if (ChatStore.receive(this, clip, true)) return;
        String last = store.latestAnswer();
        if (last != null) speaker.speak(last);
        else toast("AI 앱에서 답을 복사한 뒤 아바타를 눌러보세요");
    }

    private void toggleSpeaker() {
        boolean on = !Prefs.speaker(this);
        Prefs.setSpeaker(this, on);
        if (on) speaker.speakNow("스피커를 켰어요");
        else speaker.stop();
        renderToggles();
    }

    private void toggleMic() {
        boolean on = !Prefs.mic(this);
        if (on) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
                return;
            }
            enableMic();
        } else {
            Prefs.setMic(this, false);
            stopListening();
            renderToggles();
            renderStatus();
            toast("마이크 끔");
        }
    }

    private void enableMic() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            toast("이 휴대폰에서 음성 인식을 쓸 수 없어요 (Google 앱이 필요해요)");
            return;
        }
        Prefs.setMic(this, true);
        silentRounds = 0;
        renderToggles();
        toast("마이크 켬: 말하면 입력창에 적어드려요");
        startListening();
    }

    private void startListening() {
        if (!Prefs.mic(this) || !resumed || listening || speaker.isSpeaking()) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
        try {
            if (rec == null) {
                rec = SpeechRecognizer.createSpeechRecognizer(this);
                rec.setRecognitionListener(recListener);
            }
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR");
            i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
            rec.startListening(i);
            listening = true;
        } catch (Exception e) {
            listening = false;
        }
        renderStatus();
    }

    private void stopListening() {
        h.removeCallbacks(listenRunnable);
        if (rec != null && listening) {
            try {
                rec.cancel();
            } catch (Exception ignored) {
            }
        }
        listening = false;
        if (statusText != null) renderStatus();
    }

    private final RecognitionListener recListener = new RecognitionListener() {
        @Override public void onReadyForSpeech(Bundle params) {}
        @Override public void onBeginningOfSpeech() {}
        @Override public void onRmsChanged(float rmsdB) {}
        @Override public void onBufferReceived(byte[] buffer) {}
        @Override public void onEndOfSpeech() {}
        @Override public void onPartialResults(Bundle partialResults) {}
        @Override public void onEvent(int eventType, Bundle params) {}

        @Override
        public void onResults(Bundle results) {
            listening = false;
            ArrayList<String> r = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            if (r != null && !r.isEmpty() && r.get(0).trim().length() > 0) {
                silentRounds = 0;
                String cur = input.getText().toString().trim();
                input.setText(cur.isEmpty() ? r.get(0).trim() : cur + " " + r.get(0).trim());
                input.setSelection(input.getText().length());
            }
            renderStatus();
            h.postDelayed(listenRunnable, 400);
        }

        @Override
        public void onError(int error) {
            listening = false;
            renderStatus();
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                Prefs.setMic(MainActivity.this, false);
                renderToggles();
                return;
            }
            if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                silentRounds++;
                if (silentRounds >= 3) {
                    Prefs.setMic(MainActivity.this, false);
                    renderToggles();
                    toast("한동안 말이 없어서 마이크를 껐어요");
                    return;
                }
            }
            h.postDelayed(listenRunnable,
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ? 1200 : 600);
        }
    };

    // ───────────────────────── 오버레이 (크기 조절) ─────────────────────────

    private void startOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            dialog().setTitle("다른 앱 위에 표시 권한")
                    .setMessage("루미나를 AI 앱 위에 패널로 띄우려면 '다른 앱 위에 표시' 권한이 필요해요.\n\n"
                            + "다음 화면에서 루미나를 찾아 허용으로 바꾼 뒤 돌아와 주세요.")
                    .setPositiveButton("허용하러 가기", (d, w) -> startActivity(new Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName()))))
                    .setNegativeButton("취소", null)
                    .show();
            return;
        }
        launchPanel();
    }

    /** 선택한 AI 앱을 열고 위쪽에 루미나 패널을 띄운 뒤 이 화면은 닫음 */
    @SuppressWarnings("deprecation")
    private void launchPanel() {
        if (launching) return;
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !Prefs.sp(this).getBoolean("noti_asked", false)) {
            Prefs.sp(this).edit().putBoolean("noti_asked", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTI);
            return;
        }
        int t = Prefs.target(this);
        if (!isInstalled(Prefs.PACKAGES[t])) {
            settingsMode = true;
            askInstall(t);
            return;
        }
        launching = true;
        speaker.stop();
        try {
            startForegroundService(new Intent(this, OverlayService.class));
        } catch (Exception e) {
            launching = false;
            toast("패널을 띄우지 못했어요");
            return;
        }
        openTargetApp(t);
        finish();
        overridePendingTransition(0, 0);
    }

    // ───────────────────────── 메뉴 ─────────────────────────

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert);
    }

    private void avatarMenu() {
        dialog().setTitle("아바타 설정")
                .setItems(new String[]{"기본 캐릭터", "갤러리에서 내 사진 고르기"}, (d, which) -> {
                    if (which == 0) {
                        Prefs.setPhoto(this, false);
                        avatar.loadFromPrefs();
                        OverlayService.refreshAvatar();
                    } else {
                        Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*")
                                .addCategory(Intent.CATEGORY_OPENABLE);
                        try {
                            startActivityForResult(Intent.createChooser(i, "아바타 사진 고르기"), REQ_PICK);
                        } catch (Exception e) {
                            toast("사진을 고를 수 있는 앱이 없어요");
                        }
                    }
                })
                .show();
    }

    private void showMenu() {
        dialog().setTitle("루미나")
                .setItems(new String[]{"사용 방법", "목소리 고르기", "대화 기록 지우기"}, (d, which) -> {
                    if (which == 0) showHelp();
                    else if (which == 1) voiceMenu();
                    else dialog().setMessage("대화 기록을 모두 지울까요?")
                            .setPositiveButton("지우기", (d2, w) -> store.clear())
                            .setNegativeButton("취소", null)
                            .show();
                })
                .show();
    }

    private void voiceMenu() {
        final java.util.List<android.speech.tts.Voice> vs = speaker.koreanVoices();
        if (vs.isEmpty()) {
            toast("한국어 목소리를 찾지 못했어요. 설정 > 텍스트 음성 변환에서 한국어를 설치해 주세요.");
            return;
        }
        String saved = Prefs.sp(this).getString("voice", null);
        int checked = 0;
        String[] items = new String[vs.size()];
        for (int i = 0; i < vs.size(); i++) {
            items[i] = Speaker.describe(vs.get(i), i);
            if (vs.get(i).getName().equals(saved)) checked = i;
        }
        dialog().setTitle("목소리 고르기 (누르면 미리 들어요)")
                .setSingleChoiceItems(items, checked, (d, w) -> speaker.chooseVoice(vs.get(w).getName(),
                        "안녕하세요. 이 목소리로 답변을 읽어드릴게요."))
                .setPositiveButton("확인", null)
                .show();
    }

    private void showHelp() {
        dialog().setTitle("사용 방법")
                .setMessage("루미나를 켜면 선택한 AI 앱이 아래에 뜨고, 루미나 패널이 위쪽 1/3을 덮어요.\n\n"
                        + "① 패널에서 ChatGPT / Gemini / Claude 중 하나를 고르세요.\n"
                        + "② 아래 AI 앱 입력창에 질문을 쓰고 전송하세요.\n"
                        + "   (패널 마이크를 누르고 말하면 질문을 복사해 둬요 → 입력창 길게 눌러 붙여넣기)\n"
                        + "③ 답이 나오면 답변의 복사 버튼을 누르고, 패널의 아바타를 누르세요.\n"
                        + "④ 루미나가 답을 보여주고, 스피커가 켜져 있으면 읽어줘요.\n\n"
                        + "• 스피커 버튼: 소리로 읽기 켜기/끄기\n"
                        + "• 크기 버튼: 큰 패널 → 작은 패널 → 동그라미(끌어서 이동, 길게 누르면 다시 커짐)\n"
                        + "• ✕: 패널 닫기 (루미나 앱을 다시 누르면 다시 떠요)\n"
                        + "• 패널의 '루' 버튼: 이 설정·대화 기록 화면")
                .setPositiveButton("확인", null)
                .show();
    }

    // ───────────────────────── 결과 처리 ─────────────────────────

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PICK || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        new Thread(() -> {
            try {
                Bitmap b = Photos.loadSquare(this, uri, 512);
                if (b == null) throw new IllegalStateException();
                Photos.save(this, b);
                Prefs.setPhoto(this, true);
                h.post(() -> {
                    avatar.setPhoto(b);
                    OverlayService.refreshAvatar();
                    toast("아바타를 내 사진으로 바꿨어요");
                });
            } catch (Exception e) {
                h.post(() -> toast("사진을 불러오지 못했어요"));
            }
        }).start();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        boolean granted = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
        if (req == REQ_MIC) {
            if (granted) enableMic();
            else toast("마이크 권한이 없어서 음성 입력을 켤 수 없어요");
        } else if (req == REQ_NOTI) {
            launchPanel();
        }
    }

    private void handleShare(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return;
        String text = i.getStringExtra(Intent.EXTRA_TEXT);
        if (text != null && ChatStore.receive(this, text, true)) toast("답변을 받았어요");
        i.setAction(Intent.ACTION_MAIN); // 화면 회전 등으로 다시 처리되지 않게
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
