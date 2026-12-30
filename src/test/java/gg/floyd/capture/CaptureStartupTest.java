package gg.floyd.capture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import gg.floyd.capture.archive.CaptureFiles;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CaptureStartupTest {
    @TempDir Path captures;

    /**
     * Recording waits for the allow-lists and capture names: refused while the load has not run, still refused after
     * one that failed, and allowed once the next load, which reads them again, has succeeded.
     */
    @Test
    void recordingIsRefusedUntilALoadSucceedsAndAFailedLoadIsTriedAgain() {
        AtomicInteger loads = new AtomicInteger();
        AtomicInteger hooks = new AtomicInteger();
        CaptureStartup startup = new CaptureStartup(directory -> {
            if (loads.incrementAndGet() == 1) throw new IllegalStateException("allow-list failed to load");
            return CaptureFiles.Starts.after(directory);
        }, hooks::incrementAndGet);
        assertNull(startup.starts());

        assertThrows(IllegalStateException.class, () -> startup.load(captures));
        assertNull(startup.starts());
        assertEquals(0, hooks.get());

        startup.load(captures);
        assertNotNull(startup.starts());
        startup.load(captures);
        assertEquals(2, loads.get());
        assertEquals(1, hooks.get());
    }
}
