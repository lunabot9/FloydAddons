package gg.floyd.capture;

import gg.floyd.capture.archive.Privacy;
import gg.floyd.capture.archive.CaptureFormat;
import gg.floyd.capture.archive.StateCatalog;
import java.util.List;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;

/**
 * Block-state definitions from immutable registry data, resolved on the writer thread. Collision boxes use an empty
 * world at the origin, so position-offset and world-dependent shapes are flagged rather than guessed.
 */
final class McStates implements StateCatalog {
    static final McStates INSTANCE = new McStates();
    private static final double[] NO_BOXES = new double[0];

    private McStates() {}

    @Override
    public StateInfo describe(int stateId) {
        BlockState state = Block.BLOCK_STATE_REGISTRY.byId(stateId);
        if (state == null) return new StateInfo(Privacy.UNKNOWN_STATE, CaptureFormat.STATE_COLLISION_UNKNOWN, 0, 0, 0.6F, 1F, 1F, NO_BOXES);
        int flags = (state.isAir() ? CaptureFormat.STATE_AIR : 0) | (state.hasOffsetFunction() ? CaptureFormat.STATE_HAS_OFFSET : 0);
        FluidState fluid = state.getFluidState();
        int fluidKind = 0;
        if (!fluid.isEmpty()) {
            var type = fluid.getType();
            fluidKind = type == Fluids.WATER || type == Fluids.FLOWING_WATER ? 1
                : type == Fluids.LAVA || type == Fluids.FLOWING_LAVA ? 2 : 3;
            if (fluid.isSource()) flags |= CaptureFormat.STATE_FLUID_SOURCE;
        }
        double[] boxes;
        try {
            List<AABB> shapes = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs();
            boxes = new double[shapes.size() * 6];
            int index = 0;
            for (AABB box : shapes) {
                boxes[index++] = box.minX;
                boxes[index++] = box.minY;
                boxes[index++] = box.minZ;
                boxes[index++] = box.maxX;
                boxes[index++] = box.maxY;
                boxes[index++] = box.maxZ;
            }
        } catch (RuntimeException contextDependent) {
            flags |= CaptureFormat.STATE_COLLISION_UNKNOWN;
            boxes = NO_BOXES;
        }
        Block block = state.getBlock();
        return new StateInfo(BlockStateParser.serialize(state), flags, fluidKind, fluid.getAmount(), block.getFriction(),
            block.getSpeedFactor(), block.getJumpFactor(), boxes);
    }
}
