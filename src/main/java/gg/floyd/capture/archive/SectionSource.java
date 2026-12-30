package gg.floyd.capture.archive;

/** A private copy of one section's block states, read on the writer thread. */
@FunctionalInterface
public interface SectionSource {
    /** 4096 global block-state IDs in YZX order: index = (y << 8) | (z << 4) | x. */
    int[] globalIds();
}
