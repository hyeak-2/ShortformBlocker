package com.shortsblock.app;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.quicksettings.TileService;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** 설정 화면 */
public class MainActivity extends Activity {

    private Prefs prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() { refreshStatus(); handler.postDelayed(this, 1000); }
    };

    private TextView status, countView, pauseStatus, dailyStatus, seenYt, seenIg;
    private EditText idsYt, idsIg, idsDm, pauseMin, dailyMin, exTab, exBar, exSearching;
    private Switch master;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        col.setPadding(pad, pad, pad, pad);

        // ---- 상태 / 전체 스위치 ----
        status = text(col, "", 18, true);
        countView = text(col, "", 14, false);

        master = new Switch(this);
        master.setText("전체 차단 켜기");
        master.setTextSize(18);
        master.setTypeface(Typeface.DEFAULT_BOLD);
        master.setPadding(0, dp(12), 0, dp(12));
        master.setOnCheckedChangeListener((v, on) -> { prefs.setMasterOn(on); changed(); });
        col.addView(master);
        text(col, "팁: 알림창 → 연필(편집) → '숏폼 차단' 타일을 추가하면 앱을 열지 않고 바로 껐다 켤 수 있어요.", 13, false);

        Button open = new Button(this);
        open.setText("접근성 설정 열기");
        open.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        col.addView(open);
        text(col, "설치된 앱 → 숏폼 차단기 → 사용 켜기.\n"
                + "켜지지 않으면: 설정 → 애플리케이션 → 숏폼 차단기 → ⋮ → '제한된 설정 허용' 후 다시 시도.", 13, false);

        // ---- 잠깐 허용 ----
        header(col, "⏱ 잠깐 허용 (시간이 지나면 다시 차단)");
        LinearLayout pr = row(col);
        pauseMin = number(pr, prefs.lastPauseMinutes());
        label(pr, "분 동안 ");
        Button startPause = new Button(this);
        startPause.setText("허용 시작");
        startPause.setOnClickListener(v -> {
            int m = readInt(pauseMin);
            if (m <= 0) { toast("1분 이상 입력하세요"); return; }
            prefs.setLastPauseMinutes(m);
            prefs.pauseFor(m);
            toast(m + "분 뒤 다시 차단돼요");
            changed();
        });
        pr.addView(startPause);
        LinearLayout quick = row(col);
        for (int m : new int[]{5, 15, 30, 60}) {
            Button q = new Button(this);
            q.setText(m + "분");
            q.setOnClickListener(v -> { pauseMin.setText(String.valueOf(m)); startPause.performClick(); });
            quick.addView(q);
        }
        pauseStatus = text(col, "", 14, false);
        Button stopPause = new Button(this);
        stopPause.setText("지금 바로 다시 차단");
        stopPause.setOnClickListener(v -> { prefs.cancelPause(); changed(); });
        col.addView(stopPause);

        // ---- 하루 허용 시간 ----
        header(col, "📅 하루 허용 시간");
        text(col, "하루에 이만큼은 쇼츠·릴스를 볼 수 있고, 다 쓰면 차단돼요. 0이면 처음부터 차단. 매일 자정에 초기화.", 13, false);
        LinearLayout dr = row(col);
        label(dr, "하루 ");
        dailyMin = number(dr, prefs.dailyLimitMin());
        label(dr, "분 ");
        Button saveDaily = new Button(this);
        saveDaily.setText("저장");
        saveDaily.setOnClickListener(v -> {
            prefs.setDailyLimitMin(readInt(dailyMin));
            toast("저장됨");
            refreshStatus();
        });
        dr.addView(saveDaily);
        dailyStatus = text(col, "", 14, false);

        // ---- 앱별 ----
        header(col, "유튜브 쇼츠");
        sw(col, "쇼츠 차단", prefs.enabled(Prefs.YT), on -> prefs.setEnabled(Prefs.YT, on));
        idsYt = idsBox(col, "차단할 화면 ID (한 줄에 하나, *는 앞부분 일치)", prefs.idsRaw(Prefs.YT));

        header(col, "인스타그램 릴스");
        sw(col, "릴스 차단", prefs.enabled(Prefs.IG), on -> prefs.setEnabled(Prefs.IG, on));
        sw(col, "DM으로 받은 릴스는 허용", prefs.allowDmReels(), prefs::setAllowDmReels);
        text(col, "DM 대화방에서 연 릴스는 차단하지 않고 하루 허용 시간에서도 빼지 않아요. "
                + "그 릴스에서 다른 릴스로 계속 넘겨도, 릴스 화면을 나가기 전까지는 허용돼요.", 13, false);
        idsIg = idsBox(col, "차단할 화면 ID", prefs.idsRaw(Prefs.IG));
        idsDm = idsBox(col, "DM 화면 ID (DM 릴스가 차단되면 여기를 고치세요)", prefs.dmIdsRaw());

        header(col, "인스타그램 탐색 탭");
        sw(col, "탐색 탭 피드 차단", prefs.exploreEnabled(), prefs::setExploreEnabled);
        text(col, "돋보기 탭의 추천 피드가 보이면 홈으로 돌려보내요. 검색창을 눌러 검색하는 것과 "
                + "검색 결과에서 프로필·게시물을 여는 건 허용돼요. 릴스 차단과 따로 켜고 끌 수 있어요.", 13, false);
        exTab = idsBox(col, "탐색 탭 버튼 ID (선택됨 상태로 판단)", prefs.exploreTabRaw());
        exBar = idsBox(col, "탐색 화면 위쪽 검색창 ID", prefs.searchBarRaw());
        exSearching = idsBox(col, "검색 중 화면 ID (이게 보이면 허용)", prefs.searchingRaw());

        LinearLayout br = row(col);
        Button save = new Button(this);
        save.setText("ID 목록 저장");
        save.setOnClickListener(v -> {
            prefs.setIdsRaw(Prefs.YT, idsYt.getText().toString());
            prefs.setIdsRaw(Prefs.IG, idsIg.getText().toString());
            prefs.setDmIdsRaw(idsDm.getText().toString());
            prefs.setExploreIds(exTab.getText().toString(), exBar.getText().toString(),
                    exSearching.getText().toString());
            toast("저장됨");
        });
        Button reset = new Button(this);
        reset.setText("기본값 복원");
        reset.setOnClickListener(v -> {
            prefs.resetIds();
            idsYt.setText(prefs.idsRaw(Prefs.YT));
            idsIg.setText(prefs.idsRaw(Prefs.IG));
            idsDm.setText(prefs.dmIdsRaw());
            exTab.setText(prefs.exploreTabRaw());
            exBar.setText(prefs.searchBarRaw());
            exSearching.setText(prefs.searchingRaw());
        });
        br.addView(save);
        br.addView(reset);

        // ---- 디버그 ----
        header(col, "차단이 이상할 때 (디버그)");
        text(col, "켜 두고 쇼츠·릴스, DM, 탐색 탭을 연 뒤 이 화면으로 돌아오면 그 화면의 ID가 아래에 나타나요. "
                + "★는 선택된 탭, ✎는 입력 중인 칸이에요. 알맞은 ID를 골라 위 목록에 추가하세요.", 13, false);
        sw(col, "화면 ID 기록", prefs.debug(), prefs::setDebug);
        text(col, "유튜브 마지막 화면:", 13, true);
        seenYt = mono(col);
        text(col, "인스타 마지막 화면:", 13, true);
        seenIg = mono(col);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(col);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        master.setChecked(prefs.masterOn());
        countView.setText("지금까지 차단한 횟수: " + prefs.count());
        seenYt.setText(prefs.seen(Prefs.YT).isEmpty() ? "(없음)" : prefs.seen(Prefs.YT));
        seenIg.setText(prefs.seen(Prefs.IG).isEmpty() ? "(없음)" : prefs.seen(Prefs.IG));
        handler.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
    }

    /** 설정이 바뀌면 화면과 알림창 타일을 갱신 */
    private void changed() {
        refreshStatus();
        TileService.requestListeningState(this, new ComponentName(this, BlockerTile.class));
    }

    private void refreshStatus() {
        long pause = prefs.pauseRemainingMs();
        if (!serviceEnabled()) {
            status.setText("⚠️ 접근성 권한이 꺼져 있어요");
            status.setTextColor(0xFFC62828);
        } else if (!prefs.masterOn()) {
            status.setText("⏸ 차단 꺼짐");
            status.setTextColor(0xFF757575);
        } else if (pause > 0) {
            status.setText("⏱ 잠깐 허용 중 — " + Prefs.fmt(pause) + " 뒤 다시 차단");
            status.setTextColor(0xFFEF6C00);
        } else {
            status.setText("✅ 차단 작동 중");
            status.setTextColor(0xFF2E7D32);
        }
        pauseStatus.setText(pause > 0 ? "남은 시간 " + Prefs.fmt(pause) : "허용 중 아님");

        int limit = prefs.dailyLimitMin();
        long used = prefs.usedTodayMs();
        dailyStatus.setText(limit == 0 ? "꺼짐 (항상 차단)"
                : "오늘 " + Prefs.fmt(used) + " 사용 / " + limit + "분"
                  + (used >= limit * 60_000L ? " — 다 썼어요" : ""));
    }

    private boolean serviceEnabled() {
        String list = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (list == null) return false;
        ComponentName me = new ComponentName(this, BlockerService.class);
        for (String s : list.split(":")) {
            if (me.equals(ComponentName.unflattenFromString(s))) return true;
        }
        return false;
    }

    // ---- 작은 UI 헬퍼 ----
    interface OnToggle { void set(boolean on); }

    private TextView text(LinearLayout p, String s, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(4), 0, dp(4));
        p.addView(t);
        return t;
    }

    private void label(LinearLayout p, String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(15);
        p.addView(t);
    }

    private void header(LinearLayout p, String s) {
        TextView t = text(p, s, 16, true);
        t.setPadding(0, dp(24), 0, dp(4));
    }

    private LinearLayout row(LinearLayout p) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        p.addView(r);
        return r;
    }

    private EditText number(LinearLayout p, int value) {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setEms(3);
        e.setGravity(Gravity.CENTER);
        e.setText(String.valueOf(value));
        p.addView(e);
        return e;
    }

    private int readInt(EditText e) {
        try { return Integer.parseInt(e.getText().toString().trim()); }
        catch (NumberFormatException ex) { return 0; }
    }

    private void sw(LinearLayout p, String label, boolean checked, OnToggle onToggle) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setChecked(checked);
        s.setOnCheckedChangeListener((v, on) -> onToggle.set(on));
        p.addView(s);
    }

    private EditText idsBox(LinearLayout p, String caption, String value) {
        text(p, caption, 12, false);
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setGravity(Gravity.TOP);
        e.setMinLines(2);
        e.setTextSize(13);
        e.setTypeface(Typeface.MONOSPACE);
        e.setText(value);
        p.addView(e);
        return e;
    }

    private TextView mono(LinearLayout p) {
        TextView t = text(p, "", 11, false);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextIsSelectable(true);
        return t;
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
