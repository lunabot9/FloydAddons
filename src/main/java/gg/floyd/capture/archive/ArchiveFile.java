package gg.floyd.capture.archive;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

/**
 * A recording on disk. It is written as {@code <name>.part} and renamed to its final name only after the footer is
 * written and the file closed, so the exports folder never lists an unfinished archive: not while it is still being
 * written, not after a failed write and not after a crash.
 */
public record ArchiveFile(Path file, StateCatalog catalog, String header) implements WriterThread.Opener {
    public static final String PARTIAL = ".part";

    public Path partial() {
        return file.resolveSibling(file.getFileName() + PARTIAL);
    }

    @Override
    public ArchiveWriter open() throws IOException {
        Files.createDirectories(file.getParent());
        OutputStream stream = Files.newOutputStream(partial(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        try {
            return new ArchiveWriter(stream, catalog, header);
        } catch (IOException | RuntimeException failure) {
            try {
                stream.close();
            } catch (IOException closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            discard(failure);
            throw failure;
        }
    }

    /** One atomic rename, so the final name never points at a partial archive. */
    @Override
    public void publish() throws IOException {
        Files.move(partial(), file, StandardCopyOption.ATOMIC_MOVE);
    }

    @Override
    public void discard(Exception failure) {
        try {
            Files.deleteIfExists(partial());
        } catch (IOException cleanupFailure) {
            failure.addSuppressed(cleanupFailure);
        }
    }
}
