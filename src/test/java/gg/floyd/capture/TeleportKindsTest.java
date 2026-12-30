package gg.floyd.capture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.floyd.capture.archive.CaptureFormat;
import org.junit.jupiter.api.Test;

class TeleportKindsTest {
    @Test
    void useOfATeleportToolInsideTheWindowIsAnItemTeleport() {
        assertEquals(CaptureFormat.TELEPORT_ETHERWARP,
            TeleportKinds.classify(false, 100, CaptureFormat.TOOL_AOTV, true, CaptureFormat.TOOL_FLAG_ETHERWARP, 40));
        assertEquals(CaptureFormat.TELEPORT_INSTANT_TRANSMISSION,
            TeleportKinds.classify(false, 100, CaptureFormat.TOOL_AOTV, false, CaptureFormat.TOOL_FLAG_ETHERWARP, 8));
        assertEquals(CaptureFormat.TELEPORT_INSTANT_TRANSMISSION,
            TeleportKinds.classify(false, 100, CaptureFormat.TOOL_AOTE, true, 0, 8));
        assertTrue(TeleportKinds.consumesUse(CaptureFormat.TELEPORT_ETHERWARP));
        assertFalse(TeleportKinds.consumesUse(CaptureFormat.TELEPORT_LAGBACK));
    }

    @Test
    void everythingElseIsLagbackOrServerByDistance() {
        assertEquals(CaptureFormat.TELEPORT_LAGBACK, TeleportKinds.classify(false, -1, CaptureFormat.TOOL_NONE, false, 0, 3));
        assertEquals(CaptureFormat.TELEPORT_SERVER, TeleportKinds.classify(false, -1, CaptureFormat.TOOL_NONE, false, 0, 8.5));
        assertEquals(CaptureFormat.TELEPORT_LAGBACK,
            TeleportKinds.classify(false, TeleportKinds.USE_WINDOW_MS + 1, CaptureFormat.TOOL_AOTV, true, CaptureFormat.TOOL_FLAG_ETHERWARP, 2));
        assertEquals(CaptureFormat.TELEPORT_LAGBACK, TeleportKinds.classify(false, 100, CaptureFormat.TOOL_PICKAXE, false, 0, 2));
    }
}
