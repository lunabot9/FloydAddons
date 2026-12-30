package gg.floyd.capture;

import gg.floyd.capture.archive.CaptureFiles;
import java.nio.file.Path;

/**
 * What recording reads before its first start: the allow-lists and the start times of the captures already in the
 * folder. {@link #load} reads them off the client thread, so neither switching the module on nor F9 reads files.
 * Until a load has returned, {@link #starts} is null and recording is refused; a load that throws leaves it so, and
 * the next load tries again.
 */
final class CaptureStartup {
    /** Reads what recording needs and returns the start times for new captures in {@code directory}. */
    @FunctionalInterface
    interface Loader {
        CaptureFiles.Starts load(Path directory);
    }

    private final Loader loader;
    private final Runnable loaded;
    private volatile CaptureFiles.Starts starts;

    /** {@code loaded} runs once, when the first load succeeds; a throw from it fails that load. */
    CaptureStartup(Loader loader, Runnable loaded) {
        this.loader = loader;
        this.loaded = loaded;
    }

    /**
     * Loads, unless an earlier load succeeded. The files are read without a lock held, so a start on the client
     * thread, which reads {@link #starts}, never waits for them.
     */
    void load(Path directory) {
        if (starts != null) return;
        CaptureFiles.Starts read = loader.load(directory);
        synchronized (this) {
            if (starts != null) return;
            loaded.run();
            starts = read;
        }
    }

    /** The start times once a load has succeeded; null before, while recording is refused. */
    CaptureFiles.Starts starts() {
        return starts;
    }
}
