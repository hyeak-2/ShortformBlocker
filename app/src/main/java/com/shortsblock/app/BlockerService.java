package com.shortsblock.app;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import java.util.HashSet;
import java.util.Set;

/**
 * 유튜브/인스타 화면 구조(뷰 ID)를 읽어 쇼츠·릴스 플레이어가 보이면 뒤로 가기를 누른다.
 *
 * 인스타 탐색 탭(피드 그리드)도 같은 방식으로 막되, 검색 중이거나 검색 결과에서 연 화면은 허용한다.
 *
 * 허용 순서: 전체 꺼짐 → 항목별 꺼짐 → 잠깐 허용 중 → DM에서 연 릴스 → 하루 허용 시간 남음 → 차단
 */
public class BlockerService extends AccessibilityService {

    private static final long CHECK_DELAY_MS = 250;
    private static final long RECHECK_MS = 3000;      // 허용 중 시청 시간 측정·타이머 만료 확인 주기
    private static final long BACK_COOLDOWN_MS = 700;
    private static final int MAX_BACKS_BEFORE_HOME = 4;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable recheck = this::check;
    private boolean pending = false;
    private long lastActionAt = 0;
    private int backStreak = 0;
    private Prefs prefs;

    // 현재 쇼츠/릴스 세션 상태
    private boolean inReel = false;
    private boolean reelFromDm = false;
    private boolean prevScreenWasDm = false;
    private long lastCountAt = 0;
    private boolean allowanceToastShown = false;
    // DM에서 연 릴스: 다음 릴스로 넘겼는지 확인용
    private int dmScrollSum = 0;
    private int dmStartIndex = -1;

    @Override
    protected void onServiceConnected() {
        prefs = new Prefs(this);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        CharSequence pkg = event.getPackageName();
        if (pkg == null) return;
        String p = pkg.toString();
        if (!p.equals(Prefs.YT) && !p.equals(Prefs.IG)) return;

        // DM에서 연 릴스를 위아래로 넘겨 다른 릴스로 가면, 그때부터는 일반 릴스로 취급해 차단
        if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_SCROLLED
                && p.equals(Prefs.IG) && inReel && reelFromDm && isReelSwipe(event)) {
            reelFromDm = false;
        }

        if (pending) return;           // 이벤트가 쏟아질 때 검사를 묶어서 한 번만
        pending = true;
        handler.postDelayed(() -> { pending = false; check(); }, CHECK_DELAY_MS);
    }

    private void check() {
        handler.removeCallbacks(recheck);
        if (prefs == null) prefs = new Prefs(this);

        AccessibilityNodeInfo root = getRootInActiveWindow();
        String p = (root == null || root.getPackageName() == null) ? "" : root.getPackageName().toString();
        if (!(p.equals(Prefs.YT) || p.equals(Prefs.IG))) { endReel(); return; }

        Set<String> found = new HashSet<>();
        Set<String> selected = new HashSet<>();
        Set<String> focused = new HashSet<>();
        collectIds(root, found, selected, focused, 0);
        if (prefs.debug()) prefs.saveSeen(p, found, selected, focused);

        boolean reelHit = Prefs.matches(found, prefs.ids(p));
        boolean exploreHit = !reelHit && p.equals(Prefs.IG) && isExploreFeed(found, selected, focused);
        boolean hit = reelHit || exploreHit;
        boolean dmVisible = p.equals(Prefs.IG) && Prefs.matches(found, prefs.dmIds());

        if (!hit) {
            endReel();
            // 화면 전환 중의 빈 화면은 무시하고, 제대로 그려진 화면만 기억
            if (found.size() > 5) prevScreenWasDm = dmVisible;
            return;
        }

        if (!inReel) {             // 쇼츠/릴스 화면에 새로 들어옴
            inReel = true;
            reelFromDm = prevScreenWasDm;   // 릴스 화면 자체의 공유(DM) 버튼은 무시하고 직전 화면만 본다
            dmScrollSum = 0;
            dmStartIndex = -1;
            allowanceToastShown = false;
            lastCountAt = 0;
        }

        boolean targetOn = reelHit ? prefs.enabled(p) : prefs.exploreEnabled();
        if (!prefs.masterOn() || !targetOn) { backStreak = 0; return; }

        if (prefs.pausedNow()) {   // 잠깐 허용 중: 타이머가 끝나는지 계속 확인
            backStreak = 0;
            handler.postDelayed(recheck, Math.min(RECHECK_MS, prefs.pauseRemainingMs() + 200));
            return;
        }

        if (reelHit && p.equals(Prefs.IG) && reelFromDm && prefs.allowDmReels()) {
            backStreak = 0;        // DM에서 연 릴스는 허용 (하루 시간도 차감하지 않음)
            return;
        }

        int limitMin = prefs.dailyLimitMin();
        if (limitMin > 0) {        // 하루 허용 시간 차감
            long now = SystemClock.uptimeMillis();
            if (lastCountAt > 0) prefs.addUsed(Math.min(now - lastCountAt, RECHECK_MS + 2000));
            lastCountAt = now;
            long remain = limitMin * 60_000L - prefs.usedTodayMs();
            if (remain > 0) {
                if (!allowanceToastShown) {
                    allowanceToastShown = true;
                    toast("오늘 남은 숏폼 시간 " + Prefs.fmt(remain));
                }
                backStreak = 0;
                handler.postDelayed(recheck, Math.min(RECHECK_MS, remain + 200));
                return;
            }
        }

        block(reelHit ? (p.equals(Prefs.YT) ? "쇼츠" : "릴스") : "탐색 탭");
    }

    /** 화면 대부분을 차지하는 릴스 목록이 한 칸 이상 넘어갔는지 (댓글창 같은 작은 목록은 무시) */
    private boolean isReelSwipe(AccessibilityEvent e) {
        AccessibilityNodeInfo src = e.getSource();
        if (src == null) return false;
        Rect r = new Rect();
        src.getBoundsInScreen(r);
        int screenH = getResources().getDisplayMetrics().heightPixels;
        if (r.height() < screenH * 0.6) return false;

        int idx = e.getFromIndex();
        if (idx >= 0) {
            if (dmStartIndex < 0) dmStartIndex = idx;
            else if (idx != dmStartIndex) return true;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            int dy = e.getScrollDeltaY();
            if (dy != -1) dmScrollSum += Math.abs(dy);
        }
        return dmScrollSum > screenH * 0.5;
    }

    /** 탐색 탭 버튼이 선택돼 있고, 위쪽 검색창이 보이는데 검색 중(입력·결과 화면)이 아니면 탐색 피드 */
    private boolean isExploreFeed(Set<String> found, Set<String> selected, Set<String> focused) {
        if (!Prefs.matches(selected, prefs.exploreTab())) return false;
        Set<String> bar = prefs.searchBar();
        if (!Prefs.matches(found, bar)) return false;      // 검색창이 없으면 프로필·게시물 등 다른 화면
        if (Prefs.matches(focused, bar)) return false;     // 검색어 입력 중
        if (Prefs.matches(found, prefs.searching())) return false; // 검색 결과/최근 검색 화면
        return true;
    }

    private void block(String what) {
        long now = SystemClock.uptimeMillis();
        if (now - lastActionAt < BACK_COOLDOWN_MS) {
            handler.postDelayed(recheck, BACK_COOLDOWN_MS);
            return;
        }
        lastActionAt = now;
        backStreak++;

        if (backStreak >= MAX_BACKS_BEFORE_HOME) {
            performGlobalAction(GLOBAL_ACTION_HOME);
            backStreak = 0;
        } else {
            performGlobalAction(GLOBAL_ACTION_BACK);
        }
        if (backStreak <= 1) {
            prefs.incCount();
            toast(prefs.dailyLimitMin() > 0 ? "오늘 허용 시간 끝 — " + what + " 차단됨" : what + " 차단됨");
        }
        // 뒤로 가기 후에도 여전히 쇼츠/릴스 화면이면 다시 처리
        handler.postDelayed(recheck, BACK_COOLDOWN_MS + 100);
    }

    private void endReel() {
        inReel = false;
        lastCountAt = 0;
        backStreak = 0;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void collectIds(AccessibilityNodeInfo node, Set<String> out,
                            Set<String> selected, Set<String> focused, int depth) {
        if (node == null || depth > 80) return;
        if (node.isVisibleToUser()) {
            String id = node.getViewIdResourceName();
            if (id != null) {
                int i = id.indexOf(":id/");
                String name = i >= 0 ? id.substring(i + 4) : id;
                out.add(name);
                if (node.isSelected()) selected.add(name);
                if (node.isFocused()) focused.add(name);
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            collectIds(node.getChild(i), out, selected, focused, depth + 1);
        }
    }

    @Override
    public void onInterrupt() { }
}
