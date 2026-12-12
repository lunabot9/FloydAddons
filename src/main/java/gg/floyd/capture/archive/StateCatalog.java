package gg.floyd.capture.archive;

/** Describes a global block-state ID once per archive so offline tools can rebuild block, fluid and collision grids. */
@FunctionalInterface
public interface StateCatalog {
    StateInfo describe(int stateId);

    /**
     * {@code name} is the canonical block-state string; {@code boxes} holds context-free collision AABBs as
     * minX,minY,minZ,maxX,maxY,maxZ sextets relative to the block origin; {@code fluid} indexes {@link CaptureFormat#FLUIDS}.
     */
    record StateInfo(String name, int flags, int fluid, int fluidAmount, float friction, float speedFactor,
                     float jumpFactor, double[] boxes) {}
}
