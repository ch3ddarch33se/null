package com.ch3ddarch33se.thenull.timer;

import com.ch3ddarch33se.thenull.block.NullBlocks;
import com.ch3ddarch33se.thenull.travel.NullPortal;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

/** How the lower Null treats a block state at a position. */
enum BlockClass {
    EMPTY,
    /** Belongs to the Null ({@link NullBlocks#NATIVE}). */
    NATIVE,
    /** Anything else brought or made here; it corrodes. */
    FOREIGN,
    /** The main portal's crying obsidian, at one of its nine positions. */
    PORTAL,
    /** Transient or untouchable: flowing fluid, moving pistons, bedrock. */
    IGNORED;

    static BlockClass of(BlockPos pos, BlockState state) {
        if (state.isAir()) return EMPTY;
        if (state.is(Blocks.CRYING_OBSIDIAN) && NullPortal.isPortalBlock(pos)) return PORTAL;
        if (state.is(Blocks.MOVING_PISTON) || state.is(Blocks.BEDROCK)) return IGNORED;
        // Flowing fluid vanishes with its source; sources are foreign blocks.
        var fluid = state.getFluidState();
        if (!fluid.isEmpty() && !fluid.isSource() && state.getBlock() instanceof LiquidBlock) return IGNORED;
        return state.is(NullBlocks.NATIVE) ? NATIVE : FOREIGN;
    }

    /** States that restoration may overwrite: air and flowing fluid. */
    static boolean isOverwritable(BlockPos pos, BlockState state) {
        BlockClass type = of(pos, state);
        return type == EMPTY || (type == IGNORED && state.getBlock() instanceof LiquidBlock);
    }
}
