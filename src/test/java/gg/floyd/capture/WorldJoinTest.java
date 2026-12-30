package gg.floyd.capture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.floyd.capture.archive.CaptureFormat;
import org.junit.jupiter.api.Test;

class WorldJoinTest {
    @Test
    void pressingF9InALoadedWorldIsNotAJoin() {
        WorldJoin join = new WorldJoin(true);
        join.levelObserved();
        assertFalse(join.consume());
    }

    @Test
    void aLevelChangeAfterThatIsARealJoinAndIsConsumedOnce() {
        WorldJoin join = new WorldJoin(true);
        join.levelObserved();
        join.levelObserved();
        assertTrue(join.consume());
        assertFalse(join.consume());
    }

    @Test
    void startingOnTheTitleScreenThenJoiningIsAJoin() {
        WorldJoin join = new WorldJoin(false);
        assertFalse(join.consume());
        join.levelObserved();
        assertTrue(join.consume());
    }

    /** The first Etherwarp after F9 in a loaded world used to come out as JOIN. */
    @Test
    void firstEtherwarpAfterAnInWorldStartKeepsItsOwnKind() {
        WorldJoin join = new WorldJoin(true);
        join.levelObserved();
        int kind = TeleportKinds.classify(join.consume(), 200, CaptureFormat.TOOL_AOTV, true, CaptureFormat.TOOL_FLAG_ETHERWARP, 31.5);
        assertEquals(CaptureFormat.TELEPORT_ETHERWARP, kind);
        assertEquals(CaptureFormat.TELEPORT_LAGBACK, TeleportKinds.classify(join.consume(), -1, CaptureFormat.TOOL_NONE, false, 0, 0.4));
        WorldJoin real = new WorldJoin(false);
        real.levelObserved();
        assertEquals(CaptureFormat.TELEPORT_JOIN, TeleportKinds.classify(real.consume(), 200, CaptureFormat.TOOL_AOTV, true, CaptureFormat.TOOL_FLAG_ETHERWARP, 31.5));
    }
}
