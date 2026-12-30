package gg.floyd.capture;

import gg.floyd.capture.archive.SectionSource;
import gg.floyd.capture.archive.CaptureFormat;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;

/** A private copy of a section's states taken on the client thread and expanded on the writer thread. */
record ContainerSource(PalettedContainer<BlockState> states) implements SectionSource {
    @Override
    public int[] globalIds() {
        int[] ids = new int[CaptureFormat.SECTION_VOLUME];
        int index = 0;
        BlockState last = null;
        int lastId = 0;
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    BlockState state = states.get(x, y, z);
                    if (state != last) {
                        last = state;
                        lastId = Block.getId(state);
                    }
                    ids[index++] = lastId;
                }
            }
        }
        return ids;
    }
}
