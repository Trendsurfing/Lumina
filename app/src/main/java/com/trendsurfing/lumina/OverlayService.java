package com.trendsurfing.lumina;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 루미나의 기본 화면: AI 앱(ChatGPT 등)은 아래에 그대로 보이고,
 * 루미나 패널이 화면 위쪽 약 1/3을 덮음.
 * 크기: 큰 패널(1/3) → 작은 패널 → 동그라미(드래그 가능) → 다시 큰 패널.
 */
public class OverlayService extends Service implements ChatStore.Listener, Speaker.Listener {

    static final String ACTION_STOP = "com.trendsurfing.lumina.STOP_OVERLAY";
    private static final String CHANNEL = "overlay";
    private static OverlayService instance;

    private WindowManager wm;
    private View panel;
    private WindowManager.LayoutParams lp;
    private boolean attached;
    private boolean hidden;

    private AvatarView avatar;
    private TextView answer, status;
    private View dot;
    private FrameLayout spkBtn, micBtn;
    private IconView spkIcon, micIcon;
    private TextView[] tabs;

    // ───────────── 다른 화면에서 부르는 도우미 ─────────────

    static boolean isRunning() { return instance != null; }

    static void setHidden(boolean h) {
        if (instance != null) instance.applyHidden(h);
    }

    static void refreshAvatar() {
        if (instance != null && instance.avatar != null) instance.avatar.loadFromPrefs();
    }

    static void refreshState() {
        if (instance != null) instance.refresh();
    }

    // ───────────── 생명주기 ─────────────

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        startInForeground();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        ChatStore.get(this).addListener(this);
        Speaker.get(this).addListener(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (panel == null) build();
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        ChatStore.get(this).removeListener(this);
        Speaker.get(this).removeListener(this);
        detach();
        instance = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void startInForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "루미나 패널", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).putExtra(MainActivity.EXTRA_SETTINGS, true),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, OverlayService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_lumina)
                .setContentTitle("루미나 패널 표시 중")
                .setContentText("눌러서 설정·대화 기록 열기")
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, "패널 닫기", stop).build())
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(7, n);
        }
    }

    // ───────────── 표시/숨김 ─────────────

    private void applyHidden(boolean h) {
        hidden = h;
        if (h) detach();
        else attach();
    }

    private void attach() {
        if (attached || panel == null || hidden) return;
        try {
            wm.addView(panel, lp);
            attached = true;
        } catch (Exception e) {
            attached = false;
        }
    }

    private void detach() {
        if (!attached || panel == null) return;
        try {
            wm.removeView(panel);
        } catch (Exception ignored) {
        }
        attached = false;
    }

    // ───────────── 화면 만들기 ─────────────

    private int dp(float v) { return Ui.dp(this, v); }

    private void build() {
        detach();
        answer = null;
        status = null;
        dot = null;
        spkBtn = micBtn = null;
        spkIcon = micIcon = null;
        tabs = null;

        int mode = Prefs.overlayMode(this);
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        int type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        DisplayMetrics dm = getResources().getDisplayMetrics();

        if (mode == Prefs.OV_BUBBLE) {
            panel = buildBubble();
            lp = new WindowManager.LayoutParams(dp(68), dp(68), type, flags, PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            int x = Prefs.bubbleX(this), y = Prefs.bubbleY(this);
            lp.x = (x <= 0) ? dm.widthPixels - dp(84) : x;
            lp.y = y;
        } else if (mode == Prefs.OV_SMALL) {
            panel = buildSmall();
            lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT, type, flags, PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP;
        } else {
            panel = buildLarge();
            lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,
                    (int) (dm.heightPixels / 3f), type, flags, PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP;
        }
        attach();
        refresh();
    }

    private LinearLayout panelRoot() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.BG);
        float r = dp(22);
        bg.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
        bg.setStroke(Math.max(1, dp(1)), Ui.LINE);
        root.setBackground(bg);
        root.setElevation(dp(8));
        return root;
    }

    /** 큰 패널 (화면 1/3) : 시안 디자인 */
    private View buildLarge() {
        LinearLayout root = panelRoot();
        root.setPadding(0, 0, 0, dp(10));

        // 1줄: 루미나 | ChatGPT Gemini Claude | 루
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setBackgroundColor(Color.WHITE);
        head.setPadding(dp(12), dp(6), dp(10), dp(6));
        head.addView(label("루미나", 17, Ui.INK, true));

        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setPadding(dp(3), dp(3), dp(3), dp(3));
        seg.setBackground(Ui.stroke(Ui.SEG, dp(999), Math.max(1, dp(1)), Ui.LINE));
        tabs = new TextView[3];
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView t = label(Prefs.NAMES[i], 13, Ui.MUTED, false);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setPadding(dp(2), dp(6), dp(2), dp(6));
            t.setOnClickListener(v -> onTab(idx));
            tabs[i] = t;
            seg.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        head.addView(seg, margins(0, -2, 1f, 8, 0, 8, 0));

        TextView me = label("루", 15, Color.WHITE, true);
        me.setGravity(Gravity.CENTER);
        me.setBackground(Ui.gradOval());
        me.setOnClickListener(v -> openSettings());
        head.addView(me, new LinearLayout.LayoutParams(dp(34), dp(34)));
        root.addView(head);

        View line = new View(this);
        line.setBackgroundColor(Ui.LINE);
        root.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1))));

        // 2줄: ● 상태 | 마이크 스피커 크기 닫기
        root.addView(buildControls(null), margins(-1, -2, 0f, 12, 6, 12, 0));

        // 3줄: 아바타 + 답변
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        body.setGravity(Gravity.CENTER_VERTICAL);
        body.setPadding(dp(12), dp(6), dp(12), 0);

        FrameLayout avBox = new FrameLayout(this);
        GradientDrawable glow = new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setColors(new int[]{0xFFDCDDFB, 0x00F3F4F9});
        glow.setGradientRadius(dp(70));
        avBox.setBackground(glow);
        avatar = new AvatarView(this);
        avatar.loadFromPrefs();
        avatar.setOnClickListener(v -> onAvatarTap());
        avBox.addView(avatar, new FrameLayout.LayoutParams(-1, -1));
        body.addView(avBox, new LinearLayout.LayoutParams(dp(112), -1));

        answer = label("", 15, Ui.INK, false);
        answer.setLineSpacing(0, 1.2f);
        answer.setPadding(dp(14), dp(10), dp(14), dp(10));
        answer.setBackground(Ui.stroke(Color.WHITE, dp(18), Math.max(1, dp(1)), Ui.LINE));
        answer.setOnClickListener(v -> onAnswerTap());
        ScrollView sc = new ScrollView(this);
        sc.setVerticalScrollBarEnabled(false);
        sc.addView(answer);
        body.addView(sc, margins(0, -1, 1f, 8, 0, 0, 0));

        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
        return root;
    }

    /** 작은 패널: 아바타 + 상태/버튼 한 줄 + 답변 2줄 */
    private View buildSmall() {
        LinearLayout root = panelRoot();
        root.setPadding(dp(10), dp(6), dp(10), dp(10));

        avatar = new AvatarView(this);
        avatar.setHalo(false);
        avatar.loadFromPrefs();
        avatar.setOnClickListener(v -> onAvatarTap());
        root.addView(buildControls(avatar));

        answer = label("", 14, Ui.INK, false);
        answer.setMaxLines(2);
        answer.setEllipsize(TextUtils.TruncateAt.END);
        answer.setPadding(dp(12), dp(8), dp(12), dp(8));
        answer.setBackground(Ui.stroke(Color.WHITE, dp(14), Math.max(1, dp(1)), Ui.LINE));
        answer.setOnClickListener(v -> onAnswerTap());
        root.addView(answer, margins(-1, -2, 0f, 0, 6, 0, 0));
        return root;
    }

    /** ● 상태 | 마이크 | 스피커 | 크기 | 닫기 */
    private View buildControls(AvatarView leading) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        if (leading != null) row.addView(leading, margins(dp(44), dp(44), 0f, 0, 0, 8, 0));

        dot = new View(this);
        row.addView(dot, margins(dp(8), dp(8), 0f, 0, 0, 6, 0));
        status = label("대기 중", 13, Ui.MUTED, false);
        status.setSingleLine(true);
        status.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(status, new LinearLayout.LayoutParams(0, -2, 1f));

        micIcon = new IconView(this, IconView.MIC, Ui.PRIMARY);
        micBtn = roundButton(micIcon);
        micBtn.setOnClickListener(v -> toggleMic());
        row.addView(micBtn, margins(dp(40), dp(40), 0f, 6, 0, 0, 0));

        spkIcon = new IconView(this, IconView.SPEAKER, Ui.PRIMARY);
        spkBtn = roundButton(spkIcon);
        spkBtn.setOnClickListener(v -> toggleSpeaker());
        row.addView(spkBtn, margins(dp(40), dp(40), 0f, 6, 0, 0, 0));

        FrameLayout resize = roundButton(new IconView(this, IconView.RESIZE, Ui.PRIMARY));
        resize.setOnClickListener(v -> cycleSize());
        row.addView(resize, margins(dp(40), dp(40), 0f, 6, 0, 0, 0));

        FrameLayout close = roundButton(new IconView(this, IconView.CLOSE, Ui.MUTED));
        close.setOnClickListener(v -> closePanel());
        row.addView(close, margins(dp(40), dp(40), 0f, 6, 0, 0, 0));
        return row;
    }

    private View buildBubble() {
        FrameLayout f = new FrameLayout(this);
        GradientDrawable ring = Ui.oval(Color.WHITE);
        ring.setStroke(dp(2), Ui.PRIMARY);
        f.setBackground(ring);
        f.setElevation(dp(6));
        avatar = new AvatarView(this);
        avatar.setHalo(false);
        avatar.loadFromPrefs();
        f.addView(avatar, new FrameLayout.LayoutParams(-1, -1));

        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        f.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy;
            int ox, oy;
            boolean moved;
            long down;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        sx = e.getRawX();
                        sy = e.getRawY();
                        ox = lp.x;
                        oy = lp.y;
                        moved = false;
                        down = e.getEventTime();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - sx, dy = e.getRawY() - sy;
                        if (Math.abs(dx) > slop || Math.abs(dy) > slop) moved = true;
                        if (moved && attached) {
                            lp.x = ox + (int) dx;
                            lp.y = oy + (int) dy;
                            wm.updateViewLayout(panel, lp);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (moved) {
                            Prefs.setBubblePos(OverlayService.this, lp.x, lp.y);
                        } else if (e.getEventTime() - down > 450) {
                            Prefs.setOverlayMode(OverlayService.this, Prefs.OV_LARGE);
                            build();
                        } else {
                            onAvatarTap();
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
        return f;
    }

    private TextView label(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private FrameLayout roundButton(IconView icon) {
        FrameLayout f = new FrameLayout(this);
        f.addView(icon, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        f.setBackground(offBg());
        return f;
    }

    private GradientDrawable offBg() {
        GradientDrawable g = Ui.oval(Color.WHITE);
        g.setStroke(Math.max(1, dp(1)), Ui.SOFT);
        return g;
    }

    /** w, h 는 픽셀(또는 -1/-2), 여백은 dp */
    private LinearLayout.LayoutParams margins(int w, int h, float weight, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h, weight);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    // ───────────── 동작 ─────────────

    private void onTab(int idx) {
        Prefs.setTarget(this, idx);
        refresh();
        String pkg = Prefs.PACKAGES[idx];
        Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch == null) {
            Toast.makeText(this, Prefs.NAMES[idx] + " 앱이 설치되어 있지 않아요", Toast.LENGTH_LONG).show();
            return;
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(launch);
        } catch (Exception ignored) {
        }
    }

    private void onAvatarTap() {
        Speaker sp = Speaker.get(this);
        if (sp.isSpeaking()) {
            sp.stop();
            return;
        }
        grabAnswer();
    }

    /** 답변 글자를 누르면 클립보드는 건드리지 않고, 마지막 답만 다시 읽어줌 */
    private void onAnswerTap() {
        Speaker sp = Speaker.get(this);
        if (sp.isSpeaking()) {
            sp.stop();
            return;
        }
        String last = ChatStore.get(this).latestAnswer();
        if (last != null) sp.speak(last);
    }

    /** 아바타를 눌렀을 때만: 투명 화면을 잠깐 띄워 클립보드의 답을 읽어옴 */
    private void grabAnswer() {
        startSmallActivity(ClipActivity.class);
    }

    private void toggleMic() {
        if (MicActivity.active != null) {
            MicActivity.cancel();
        } else {
            startSmallActivity(MicActivity.class);
        }
    }

    private void startSmallActivity(Class<?> cls) {
        Intent i = new Intent(this, cls)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        try {
            startActivity(i);
        } catch (Exception ignored) {
        }
    }

    private void toggleSpeaker() {
        boolean on = !Prefs.speaker(this);
        Prefs.setSpeaker(this, on);
        if (!on) Speaker.get(this).stop();
        Toast.makeText(this, on ? "스피커 켬: 답을 소리로 읽어드려요" : "스피커 끔: 글자로만 보여드려요",
                Toast.LENGTH_SHORT).show();
        refresh();
    }

    private void cycleSize() {
        int m = Prefs.overlayMode(this);
        Prefs.setOverlayMode(this, (m + 1) % 3);
        build();
    }

    private void closePanel() {
        Speaker.get(this).stop();
        Toast.makeText(this, "루미나 패널을 닫았어요. 루미나 앱을 누르면 다시 떠요", Toast.LENGTH_SHORT).show();
        stopSelf();
    }

    private void openSettings() {
        Intent i = new Intent(this, MainActivity.class)
                .putExtra(MainActivity.EXTRA_SETTINGS, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (Exception ignored) {
        }
    }

    // ───────────── 갱신 ─────────────

    @Override
    public void onChatChanged() {
        refresh();
    }

    @Override
    public void onSpeaking(boolean speaking) {
        refresh();
    }

    private void refresh() {
        Speaker sp = Speaker.get(this);
        ChatStore store = ChatStore.get(this);
        boolean listening = MicActivity.active != null;

        if (avatar != null) avatar.setSpeaking(sp.isSpeaking());

        if (tabs != null) {
            int sel = Prefs.target(this);
            for (int i = 0; i < tabs.length; i++) {
                TextView t = tabs[i];
                if (i == sel) {
                    t.setText(Prefs.NAMES[i]);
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

        if (status != null && dot != null) {
            String s;
            int c;
            if (sp.isSpeaking()) {
                s = "말하는 중 · 아바타 누르면 멈춤";
                c = Ui.PRIMARY2;
            } else if (listening) {
                s = "듣는 중";
                c = Ui.RED;
            } else if (store.awaiting) {
                s = "답 복사 후 아바타를 누르세요";
                c = Ui.AMBER;
            } else {
                s = "대기 중";
                c = Ui.GREEN;
            }
            status.setText(s);
            dot.setBackground(Ui.oval(c));
        }

        if (answer != null) {
            String last = store.latestAnswer();
            if (last == null) {
                answer.setText("아래 " + Prefs.targetName(this) + "에 질문하고, 답변의 복사 버튼을 누른 뒤 아바타를 눌러주세요.");
                answer.setTextColor(Ui.MUTED);
            } else {
                answer.setText(last);
                answer.setTextColor(Ui.INK);
            }
        }

        styleToggle(spkBtn, spkIcon, Prefs.speaker(this));
        styleToggle(micBtn, micIcon, listening);
    }

    private void styleToggle(FrameLayout btn, IconView icon, boolean on) {
        if (btn == null || icon == null) return;
        if (on) {
            btn.setBackground(Ui.gradOval());
            icon.setColor(Color.WHITE);
        } else {
            btn.setBackground(offBg());
            icon.setColor(icon == micIcon ? Ui.PRIMARY : 0xFF9CA3AF);
        }
        // 스피커는 꺼지면 X 표시, 마이크는 누르면 듣기 시작하는 버튼이라 X 표시 없음
        icon.setOff(icon == spkIcon && !on);
    }
}
