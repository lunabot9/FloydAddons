package gg.floyd.capture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import gg.floyd.capture.archive.Rec;
import gg.floyd.capture.archive.CaptureFormat;
import org.junit.jupiter.api.Test;

class BreakAttemptTest {
    @Test
    void refusedBreakIsNeverRecordedAsDone() {
        BreakAttempt attempt = new BreakAttempt();
        attempt.begin(1, -60, 1, 7, 0.25F);
        assertNull(attempt.finish(false, 10, 100));
    }

    @Test
    void successfulBreakKeepsTheBlockAndProgressSeenOnEntry() {
        BreakAttempt attempt = new BreakAttempt();
        attempt.begin(1, -60, 1, 7, 0.25F);
        assertEquals(new Rec.BlockBreak(10, 100, CaptureFormat.BREAK_DONE, 1, -60, 1, 255, 7, 0.25F), attempt.finish(true, 10, 100));
    }

    @Test
    void anOutcomeCountsOnceAndNeverWithoutAnEntry() {
        BreakAttempt attempt = new BreakAttempt();
        assertNull(attempt.finish(true, 1, 1));
        attempt.begin(0, 0, 0, 1, 0F);
        attempt.finish(true, 1, 1);
        assertNull(attempt.finish(true, 2, 2));
    }
}
