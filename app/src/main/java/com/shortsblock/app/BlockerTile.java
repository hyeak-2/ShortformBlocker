package com.shortsblock.app;

import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** 알림창 빠른 설정 타일: 누르면 차단 켜기/끄기 (잠깐 허용 중이면 허용 취소) */
public class BlockerTile extends TileService {

    @Override
    public void onStartListening() { update(); }

    @Override
    public void onClick() {
        Prefs prefs = new Prefs(this);
        if (prefs.pausedNow()) prefs.cancelPause();
        else prefs.setMasterOn(!prefs.masterOn());
        update();
    }

    private void update() {
        Tile tile = getQsTile();
        if (tile == null) return;
        Prefs prefs = new Prefs(this);
        boolean paused = prefs.pausedNow();
        boolean on = prefs.masterOn() && !paused;
        tile.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel("숏폼 차단");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.setSubtitle(paused ? "잠깐 허용 중" : (on ? "켜짐" : "꺼짐"));
        }
        tile.updateTile();
    }
}
