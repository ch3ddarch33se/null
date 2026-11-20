package com.ch3ddarch33se.thenull.mixin;

import com.ch3ddarch33se.thenull.timer.BlockTimers;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Observes every effective block change in a loaded chunk, so block timers
 * see placements, pistons, fluids, explosions and growth alike.
 */
@Mixin(LevelChunk.class)
abstract class LevelChunkBlockChangeMixin {
    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void thenull$observeBlockChange(BlockPos pos, BlockState state, int flags,
                                            CallbackInfoReturnable<BlockState> cir) {
        BlockState previous = cir.getReturnValue();
        if (previous != null) BlockTimers.onBlockChanged((LevelChunk) (Object) this, pos, previous, state);
    }
}
