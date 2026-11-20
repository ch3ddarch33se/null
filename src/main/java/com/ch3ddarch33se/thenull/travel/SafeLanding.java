package com.ch3ddarch33se.thenull.travel;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Finds standing positions that will not hurt or trap a teleported player. */
public final class SafeLanding {
    private static final int[] COLUMN_OFFSETS = {0, 4, -4, 8, -8, 16, -16, 24, -24};
    private static final int SCAN_UP = 8;
    private static final int SCAN_DOWN = 24;

    private SafeLanding() { }

    /** A full, dry, harmless floor with two blocks of air above it, inside the border. */
    public static boolean isSafeFloor(ServerLevel level, BlockPos floor) {
        if (floor.getY() < level.getMinY() || floor.getY() + 2 > level.getMaxY()
            || !level.getWorldBorder().isWithinBounds(floor)) {
            return false;
        }
        BlockState support = level.getBlockState(floor);
        return support.isFaceSturdy(level, floor, Direction.UP)
            && support.getFluidState().isEmpty()
            && !support.is(Blocks.MAGMA_BLOCK) && !support.is(Blocks.CACTUS)
            && !support.is(Blocks.CAMPFIRE) && !support.is(Blocks.SOUL_CAMPFIRE)
            && level.getBlockState(floor.above()).isAir()
            && level.getBlockState(floor.above(2)).isAir();
    }

    public static boolean isSafeFeet(ServerLevel level, BlockPos feet) {
        return isSafeFloor(level, feet.below());
    }

    /**
     * The nearest safe feet position around {@code origin}: first close to
     * its height (caves, ceilinged dimensions), then on the open surface.
     * Returns {@code null} when nothing nearby is safe.
     */
    public static BlockPos findNear(ServerLevel level, BlockPos origin) {
        int top = Math.min(origin.getY() + SCAN_UP, level.getMaxY() - 2);
        int bottom = Math.max(origin.getY() - SCAN_DOWN, level.getMinY() + 1);
        for (int dx : COLUMN_OFFSETS) {
            for (int dz : COLUMN_OFFSETS) {
                int x = origin.getX() + dx;
                int z = origin.getZ() + dz;
                level.getChunkAt(new BlockPos(x, origin.getY(), z));
                for (int y = top; y >= bottom; y--) {
                    BlockPos feet = new BlockPos(x, y, z);
                    if (isSafeFeet(level, feet)) return feet;
                }
            }
        }
        // A heightmap in a ceilinged dimension would land on the roof.
        if (level.dimensionType().hasCeiling()) return null;
        for (int dx : COLUMN_OFFSETS) {
            for (int dz : COLUMN_OFFSETS) {
                BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING,
                    new BlockPos(origin.getX() + dx, 0, origin.getZ() + dz));
                if (isSafeFeet(level, feet)) return feet;
            }
        }
        return null;
    }
}
