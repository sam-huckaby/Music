package com.samhuckaby.music;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

public final class UiLayoutTest {
    @Test public void gridHeightIncludesTopMarginAndInterRowGaps() {
        assertEquals(18, Ui.gridHeight(0));
        assertEquals(178, Ui.gridHeight(7));
        assertEquals(358, Ui.gridHeight(8));
        assertEquals(1078, Ui.gridHeight(40));
    }

    @Test public void songListsUseShortLandscapeRowHeight() {
        assertEquals(0, Ui.songListHeight(0));
        assertEquals(54, Ui.songListHeight(1));
        assertEquals(540, Ui.songListHeight(10));
    }

    @Test public void songListHeightIncludesRoundedRowsAndDividers() {
        assertEquals(58 * 82, Ui.songListHeight(16f / 15f, 82));
    }

    @Test public void miniPlayerIsVisibleOutsideNowPlayingWhenSongExists() {
        assertEquals(false, Ui.miniPlayerVisible("now", true));
        assertEquals(true, Ui.miniPlayerVisible("home", true));
        assertEquals(true, Ui.miniPlayerVisible("artist", true));
        assertEquals(false, Ui.miniPlayerVisible("home", false));
    }
}
