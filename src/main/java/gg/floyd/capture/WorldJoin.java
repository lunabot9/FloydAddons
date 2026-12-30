package gg.floyd.capture;

/**
 * Tells a real world join from starting a recording in a world that is already loaded. The first position packet
 * after a join is classified JOIN; pressing F9 in-game must not turn the next Etherwarp or lagback into one.
 */
final class WorldJoin {
    private boolean loadedAtStart;
    private boolean pending;

    /** {@code loadedAtStart} is true when a level already existed the moment recording began. */
    WorldJoin(boolean loadedAtStart) {
        this.loadedAtStart = loadedAtStart;
    }

    /** The recorder observed a new level. The first one after an in-world start is the existing world, not a join. */
    void levelObserved() {
        pending = !loadedAtStart;
        loadedAtStart = false;
    }

    /** True once per join, for the first teleport that follows it. */
    boolean consume() {
        boolean join = pending;
        pending = false;
        return join;
    }
}
