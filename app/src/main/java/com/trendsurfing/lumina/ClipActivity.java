package com.trendsurfing.lumina;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Toast;

/**
 * 오버레이에서 아바타(또는 붙여넣기 버튼)를 누르면 아주 잠깐 뜨는 투명 화면.
 * 안드로이드는 화면 맨 앞에 있는 앱만 클립보드를 읽게 해서, 이 화면이 대신 읽고 바로 닫힘.
 */
public class ClipActivity extends Activity {
    private boolean done;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().getDecorView().postDelayed(() -> {
            if (!done) finishQuietly();
        }, 1500);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus || done) return;
        done = true;
        String text = ChatStore.readClipboard(this);
        boolean ok = ChatStore.receive(this, text, true);
        if (!ok) {
            String last = ChatStore.get(this).latestAnswer();
            if (text != null && last != null && text.trim().equals(last)) {
                if (Prefs.speaker(this)) Speaker.get(this).speak(last);
                else Toast.makeText(this, "이미 받은 답변이에요", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "새로 복사된 답변이 없어요. AI 앱에서 답변의 복사 버튼을 먼저 눌러주세요.",
                        Toast.LENGTH_LONG).show();
            }
        }
        finishQuietly();
    }

    @SuppressWarnings("deprecation")
    private void finishQuietly() {
        done = true;
        finish();
        overridePendingTransition(0, 0);
    }
}
