package gg.floyd.capture;

import gg.floyd.capture.archive.Rec;
import gg.floyd.capture.archive.CaptureFormat;

/**
 * One {@code MultiPlayerGameMode.destroyBlock} call: the block and break progress seen on entry, kept until vanilla
 * reports whether the block was actually destroyed. A refused break (false return) is never recorded as DONE.
 */
final class BreakAttempt {
    private boolean open;
    private int x;
    private int y;
    private int z;
    private int state;
    private float progress;

    void begin(int x, int y, int z, int state, float progress) {
        open = true;
        this.x = x;
        this.y = y;
        this.z = z;
        this.state = state;
        this.progress = progress;
    }

    /** The DONE record when vanilla returned true for the call begun last, otherwise null. */
    Rec.BlockBreak finish(boolean destroyed, long tick, long nanos) {
        if (!open) return null;
        open = false;
        return destroyed ? new Rec.BlockBreak(tick, nanos, CaptureFormat.BREAK_DONE, x, y, z, 255, state, progress) : null;
    }
}
