package gg.floyd.capture.archive;

/**
 * One ring entry: a record plus the {@link Rec.World} that was current when it was captured (null before the first
 * level). The writer writes that WORLD in front of the record whenever it differs from the last one written, so a
 * surviving record is always archived under its own world, however many other entries the ring dropped. Compare
 * worlds by identity: every level change allocates a fresh instance, even back into the same dimension.
 */
public record Queued(Rec.World world, Rec rec) {
    /** An entry that belongs to no particular world. */
    public static Queued untagged(Rec rec) {
        return new Queued(null, rec);
    }
}
