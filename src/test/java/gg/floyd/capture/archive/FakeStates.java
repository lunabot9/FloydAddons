package gg.floyd.capture.archive;

import java.util.Map;

/** A tiny deterministic block-state catalog standing in for the game registry. */
final class FakeStates implements StateCatalog {
    static final int AIR = 0;
    static final int STONE = 1;
    static final int DIRT = 10;
    static final int WATER = 86;
    private static final double[] FULL = {0, 0, 0, 1, 1, 1};
    private static final Map<Integer, String> NAMES = Map.of(AIR, "minecraft:air", STONE, "minecraft:stone",
        DIRT, "minecraft:dirt", WATER, "minecraft:water[level=0]");

    @Override
    public StateInfo describe(int stateId) {
        String name = NAMES.getOrDefault(stateId, "minecraft:test_block_" + stateId);
        if (stateId == AIR) return new StateInfo(name, CaptureFormat.STATE_AIR, 0, 0, 0.6F, 1F, 1F, new double[0]);
        if (stateId == WATER) return new StateInfo(name, CaptureFormat.STATE_FLUID_SOURCE, 1, 8, 0.6F, 1F, 1F, new double[0]);
        return new StateInfo(name, 0, 0, 0, 0.6F, 1F, 1F, FULL);
    }
}
