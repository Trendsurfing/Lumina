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

/**
 * '크기 조절' 모드: AI 앱 위쪽을 루미나 패널로 덮음.
 * 큰 패널 → 작은 패널 → 동그라미(드래그 가능) 순서로 크기를 바꿀 수 있음.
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
    private FrameLayout spkBtn;
    private IconView spkIcon;

    // ───────────── 메인 화면에서 부르는 도우미 ─────────────

    static void setHidden(boolean h) {
        if (instance != null) instance.applyHidden(h);
    }

    static void refreshAvatar() {
        if (instance != null && instance.avatar != null) instance.avatar.loadFromPrefs();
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
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, OverlayService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_lumina)
                .setContentTitle("루미나 패널 표시 중")
                .setContentText("눌러서 루미나 열기")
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
        } else {
            boolean large = mode == Prefs.OV_LARGE;
            panel = buildPanel(large);
            int height = large ? (int) (dm.heightPixels * 0.34f) : WindowManager.LayoutParams.WRAP_CONTENT;
            lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, height, type, flags,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP;
        }
        attach();
        refresh();
    }

    private View buildPanel(boolean large) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.BG);
        float r = dp(24);
        bg.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
        bg.setStroke(Math.max(1, dp(1)), Ui.LINE);
        root.setBackground(bg);
        root.setElevation(dp(8));
        root.setPadding(dp(14), dp(8), dp(14), dp(12));

        // 윗줄: 상태 + 버튼들
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = label("루미나", 14, Ui.SUB, true);
        top.addView(name, margins(-2, -2, 0, 0, 10, 0));
        dot = new View(this);
        top.addView(dot, margins(dp(8), dp(8), 0, 0, 5, 0));
        status = label("대기 중", 13, Ui.MUTED, false);
        status.setSingleLine(true);
        top.addView(status, new LinearLayout.LayoutParams(0, -2, 1f));

        spkIcon = new IconView(this, IconView.SPEAKER, Ui.PRIMARY);
        spkBtn = smallButton(spkIcon);
        spkBtn.setOnClickListener(v -> toggleSpeaker());
        top.addView(spkBtn, margins(dp(40), dp(40), 4, 0, 0, 0));

        FrameLayout paste = smallButton(new IconView(this, IconView.PASTE, Ui.PRIMARY));
        paste.setOnClickListener(v -> grabAnswer());
        top.addView(paste, margins(dp(40), dp(40), 6, 0, 0, 0));

        FrameLayout resize = smallButton(new IconView(this, IconView.RESIZE, Ui.PRIMARY));
        resize.setOnClickListener(v -> cycleSize());
        top.addView(resize, margins(dp(40), dp(40), 6, 0, 0, 0));

        FrameLayout close = smallButton(new IconView(this, IconView.CLOSE, Ui.MUTED));
        close.setOnClickListener(v -> backToApp());
        top.addView(close, margins(dp(40), dp(40), 6, 0, 0, 0));

        root.addView(top);

        // 아래: 아바타 + 답변
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        body.setGravity(Gravity.CENTER_VERTICAL);

        avatar = new AvatarView(this);
        avatar.loadFromPrefs();
        avatar.setOnClickListener(v -> onAvatarTap());
        int av = large ? dp(112) : dp(58);
        body.addView(avatar, margins(av, av, 0, 0, 10, 0));

        answer = label("", 15, Ui.INK, false);
        answer.setLineSpacing(0, 1.2f);
        answer.setPadding(dp(14), dp(10), dp(14), dp(10));
        answer.setBackground(Ui.stroke(Color.WHITE, dp(18), Math.max(1, dp(1)), Ui.LINE));
        answer.setOnClickListener(v -> onAvatarTap());
        if (large) {
            ScrollView sc = new ScrollView(this);
            sc.setVerticalScrollBarEnabled(false);
            sc.addView(answer);
            body.addView(sc, new LinearLayout.LayoutParams(0, -1, 1f));
            root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
        } else {
            answer.setMaxLines(3);
            answer.setEllipsize(android.text.TextUtils.TruncateAt.END);
            body.addView(answer, new LinearLayout.LayoutParams(0, -2, 1f));
            root.addView(body, margins(-1, -2, 0, 4, 0, 0));
        }
        return root;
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
        answer = null;
        status = null;
        dot = null;
        spkBtn = null;
        spkIcon = null;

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

    private FrameLayout smallButton(IconView icon) {
        FrameLayout f = new FrameLayout(this);
        GradientDrawable g = Ui.oval(Color.WHITE);
        g.setStroke(Math.max(1, dp(1)), Ui.SOFT);
        f.setBackground(g);
        f.addView(icon, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        return f;
    }

    private LinearLayout.LayoutParams margins(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    // ───────────── 동작 ─────────────

    private void onAvatarTap() {
        Speaker sp = Speaker.get(this);
        if (sp.isSpeaking()) {
            sp.stop();
            return;
        }
        grabAnswer();
    }

    /** 투명 화면을 잠깐 띄워 클립보드의 답을 읽어옴 */
    private void grabAnswer() {
        Intent i = new Intent(this, ClipActivity.class)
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
        refresh();
    }

    private void cycleSize() {
        int m = Prefs.overlayMode(this);
        Prefs.setOverlayMode(this, (m + 1) % 3);
        build();
    }

    private void backToApp() {
        Speaker.get(this).stop();
        Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (Exception ignored) {
        }
        stopSelf();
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
        if (avatar != null) avatar.setSpeaking(sp.isSpeaking());
        if (status != null && dot != null) {
            String s;
            int c;
            if (sp.isSpeaking()) {
                s = "말하는 중 · 아바타를 누르면 멈춰요";
                c = Ui.PRIMARY2;
            } else if (store.awaiting) {
                s = "답을 복사한 뒤 아바타를 누르세요";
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
                answer.setText("AI 앱에서 질문하고, 답변의 복사 버튼을 누른 뒤 아바타를 눌러주세요.");
                answer.setTextColor(Ui.MUTED);
            } else {
                answer.setText(last);
                answer.setTextColor(Ui.INK);
            }
        }
        if (spkBtn != null && spkIcon != null) {
            boolean on = Prefs.speaker(this);
            if (on) {
                spkBtn.setBackground(Ui.gradOval());
                spkIcon.setColor(Color.WHITE);
            } else {
                GradientDrawable g = Ui.oval(Color.WHITE);
                g.setStroke(Math.max(1, dp(1)), Ui.SOFT);
                spkBtn.setBackground(g);
                spkIcon.setColor(0xFF9CA3AF);
            }
            spkIcon.setOff(!on);
        }
    }
}
