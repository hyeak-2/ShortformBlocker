package com.shortsblock.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeSet;

/** 설정 저장소. 앱 업데이트로 화면 ID가 바뀌면 앱 안에서 목록을 고칠 수 있다. */
public class Prefs {
    public static final String YT = "com.google.android.youtube";
    public static final String IG = "com.instagram.android";

    // 쇼츠/릴스 전체화면 플레이어에만 있는 뷰 ID (":id/" 뒤 이름). 끝에 *를 붙이면 앞부분 일치.
    static final String DEFAULT_YT =
            "reel_player_page_container\nreel_recycler\nreel_watch_player\nreel_time_bar";
    static final String DEFAULT_IG =
            "clips_viewer_view_pager\nclips_viewer_container\nclips_video_container\nclips_root_layout";
    // 인스타 DM(다이렉트 메시지) 화면에 있는 뷰 ID
    static final String DEFAULT_DM = "row_thread_composer_*\ndirect_thread_*";
    // 인스타 탐색 탭: 이 탭 버튼이 '선택됨' 상태이고, 검색창이 보이지만 검색 중이 아닐 때 = 탐색 피드
    static final String DEFAULT_EXPLORE_TAB = "search_tab";
    static final String DEFAULT_SEARCH_BAR = "action_bar_search_edit_text";
    static final String DEFAULT_SEARCHING = "row_search_*\nrecent_search*\nsearch_results*";

    private final SharedPreferences sp;

    public Prefs(Context c) {
        sp = c.getSharedPreferences("blocker", Context.MODE_PRIVATE);
    }

    // ---- 전체 켜기/끄기 ----
    public boolean masterOn() { return sp.getBoolean("master", true); }
    public void setMasterOn(boolean v) { sp.edit().putBoolean("master", v).apply(); }

    // ---- 잠깐 허용 (끝나면 자동으로 다시 차단) ----
    public void pauseFor(int minutes) {
        sp.edit().putLong("pause_until", System.currentTimeMillis() + minutes * 60_000L).apply();
    }
    public void cancelPause() { sp.edit().remove("pause_until").apply(); }
    public long pauseRemainingMs() {
        return Math.max(0, sp.getLong("pause_until", 0) - System.currentTimeMillis());
    }
    public boolean pausedNow() { return pauseRemainingMs() > 0; }
    public int lastPauseMinutes() { return sp.getInt("pause_min", 15); }
    public void setLastPauseMinutes(int m) { sp.edit().putInt("pause_min", m).apply(); }

    // ---- 하루 허용 시간 (0 = 바로 차단) ----
    public int dailyLimitMin() { return sp.getInt("daily_min", 0); }
    public void setDailyLimitMin(int m) { sp.edit().putInt("daily_min", Math.max(0, m)).apply(); }
    public long usedTodayMs() {
        if (!LocalDate.now().toString().equals(sp.getString("used_day", ""))) return 0;
        return sp.getLong("used_ms", 0);
    }
    public void addUsed(long ms) {
        String today = LocalDate.now().toString();
        sp.edit().putString("used_day", today).putLong("used_ms", usedTodayMs() + ms).apply();
    }

    // ---- 앱별 ----
    public boolean enabled(String pkg) { return sp.getBoolean("en_" + pkg, true); }
    public void setEnabled(String pkg, boolean v) { sp.edit().putBoolean("en_" + pkg, v).apply(); }

    public String idsRaw(String pkg) {
        return sp.getString("ids_" + pkg, pkg.equals(YT) ? DEFAULT_YT : DEFAULT_IG);
    }
    public void setIdsRaw(String pkg, String raw) { sp.edit().putString("ids_" + pkg, raw).apply(); }
    public Set<String> ids(String pkg) { return parse(idsRaw(pkg)); }

    // ---- DM 릴스 허용 ----
    public boolean allowDmReels() { return sp.getBoolean("allow_dm", true); }
    public void setAllowDmReels(boolean v) { sp.edit().putBoolean("allow_dm", v).apply(); }
    public String dmIdsRaw() { return sp.getString("dm_ids", DEFAULT_DM); }
    public void setDmIdsRaw(String raw) { sp.edit().putString("dm_ids", raw).apply(); }
    public Set<String> dmIds() { return parse(dmIdsRaw()); }

    // ---- 인스타 탐색 탭 ----
    public boolean exploreEnabled() { return sp.getBoolean("en_explore", true); }
    public void setExploreEnabled(boolean v) { sp.edit().putBoolean("en_explore", v).apply(); }
    public String exploreTabRaw() { return sp.getString("explore_tab", DEFAULT_EXPLORE_TAB); }
    public String searchBarRaw() { return sp.getString("search_bar", DEFAULT_SEARCH_BAR); }
    public String searchingRaw() { return sp.getString("searching", DEFAULT_SEARCHING); }
    public void setExploreIds(String tab, String bar, String searching) {
        sp.edit().putString("explore_tab", tab).putString("search_bar", bar)
                .putString("searching", searching).apply();
    }
    public Set<String> exploreTab() { return parse(exploreTabRaw()); }
    public Set<String> searchBar() { return parse(searchBarRaw()); }
    public Set<String> searching() { return parse(searchingRaw()); }

    public void resetIds() {
        sp.edit().remove("ids_" + YT).remove("ids_" + IG).remove("dm_ids")
                .remove("explore_tab").remove("search_bar").remove("searching").apply();
    }

    // ---- 디버그 / 통계 ----
    public boolean debug() { return sp.getBoolean("debug", false); }
    public void setDebug(boolean v) { sp.edit().putBoolean("debug", v).apply(); }
    public void saveSeen(String pkg, Set<String> ids, Set<String> selected, Set<String> focused) {
        StringBuilder b = new StringBuilder();
        for (String id : new TreeSet<>(selected)) b.append("★선택됨: ").append(id).append('\n');
        for (String id : new TreeSet<>(focused)) b.append("✎입력중: ").append(id).append('\n');
        b.append(String.join("\n", new TreeSet<>(ids)));
        sp.edit().putString("seen_" + pkg, b.toString()).apply();
    }
    public String seen(String pkg) { return sp.getString("seen_" + pkg, ""); }
    public int count() { return sp.getInt("count", 0); }
    public void incCount() { sp.edit().putInt("count", count() + 1).apply(); }

    // ---- 유틸 ----
    private static Set<String> parse(String raw) {
        Set<String> out = new LinkedHashSet<>();
        for (String s : raw.split("[\\n,]")) {
            s = s.trim();
            int i = s.indexOf(":id/");
            if (i >= 0) s = s.substring(i + 4);
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    /** 화면에 보이는 ID 중 패턴과 일치하는 것이 하나라도 있는지. "abc*"는 앞부분 일치. */
    public static boolean matches(Set<String> found, Set<String> patterns) {
        for (String pat : patterns) {
            if (pat.endsWith("*")) {
                String pre = pat.substring(0, pat.length() - 1);
                for (String id : found) if (id.startsWith(pre)) return true;
            } else if (found.contains(pat)) {
                return true;
            }
        }
        return false;
    }

    public static String fmt(long ms) {
        long s = (ms + 999) / 1000;
        return String.format("%d:%02d", s / 60, s % 60);
    }
}
