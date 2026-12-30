package gg.floyd.capture;

import gg.floyd.capture.archive.CaptureFormat;

/** Classifies a server position packet from what the recorder saw just before it; reads nothing from the game. */
final class TeleportKinds {
    static final long USE_WINDOW_MS = 1500;
    static final double LAGBACK_MAX_BLOCKS = 8.0;

    private TeleportKinds() {}

    /**
     * @param join the packet is the first after a real world join
     * @param sinceUseMs time since the last item use, or negative when there was none
     * @param useTool tool tag of the item used then
     * @param useSneaking whether the player was sneaking when they used it
     * @param useToolFlags tool flags of the item used then
     * @param distance blocks between the position before and after the packet
     */
    static int classify(boolean join, long sinceUseMs, int useTool, boolean useSneaking, int useToolFlags, double distance) {
        if (join) return CaptureFormat.TELEPORT_JOIN;
        boolean recentUse = sinceUseMs >= 0 && sinceUseMs <= USE_WINDOW_MS;
        if (recentUse && (useTool == CaptureFormat.TOOL_AOTV || useTool == CaptureFormat.TOOL_AOTE)) {
            return useSneaking && (useToolFlags & CaptureFormat.TOOL_FLAG_ETHERWARP) != 0
                ? CaptureFormat.TELEPORT_ETHERWARP : CaptureFormat.TELEPORT_INSTANT_TRANSMISSION;
        }
        return distance <= LAGBACK_MAX_BLOCKS ? CaptureFormat.TELEPORT_LAGBACK : CaptureFormat.TELEPORT_SERVER;
    }

    /** True when {@code classify} treats the packet as the consumption of the last item use. */
    static boolean consumesUse(int kind) {
        return kind == CaptureFormat.TELEPORT_ETHERWARP || kind == CaptureFormat.TELEPORT_INSTANT_TRANSMISSION;
    }
}
