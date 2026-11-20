package com.ch3ddarch33se.thenull.travel;

import com.ch3ddarch33se.thenull.text.NullMessages;
import com.ch3ddarch33se.thenull.timer.BlockTimers;
import com.ch3ddarch33se.thenull.timer.TimerEntry;
import com.ch3ddarch33se.thenull.worldgen.CentralChamber;
import com.ch3ddarch33se.thenull.worldgen.NullLayout;
import java.util.OptionalLong;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * The 3x3 crying-obsidian return portal on the central chamber floor. It can
 * be broken; broken blocks reform after {@link BlockTimers#PORTAL_RESTORE_MILLIS},
 * and an arrival from the Overworld rebuilds it at once. Only players in the
 * lower Null depend on it.
 */
public final class NullPortal {
    public static final int Y = CentralChamber.AIR_MIN_Y;
    private static final int RADIUS = 1;

    private NullPortal() { }

    public static void initialize() {
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (!(world instanceof ServerLevel level) || !NullLayout.isNullDimension(level)
                || !isPortalBlock(hit.getBlockPos()) || !(player instanceof ServerPlayer traveler)) {
                return InteractionResult.PASS;
            }
            if (!isIntact(level)) {
                NullMessages.send(traveler, brokenMessage(level));
                return InteractionResult.FAIL;
            }
            return NullTeleport.leaveFromPortal(traveler) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        });
    }

    public static boolean isPortalBlock(BlockPos pos) {
        return pos.getY() == Y && Math.abs(pos.getX()) <= RADIUS && Math.abs(pos.getZ()) <= RADIUS;
    }

    public static void regenerate(ServerLevel level) {
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                level.setBlock(new BlockPos(dx, Y, dz), Blocks.CRYING_OBSIDIAN.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
    }

    public static boolean isIntact(ServerLevel level) {
        if (level == null) return false;
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                if (!level.getBlockState(new BlockPos(dx, Y, dz)).is(Blocks.CRYING_OBSIDIAN)) return false;
            }
        }
        return true;
    }

    /** Milliseconds until every broken portal block has reformed, if all are scheduled. */
    public static OptionalLong millisUntilReformed(ServerLevel level) {
        long longest = 0;
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                BlockPos pos = new BlockPos(dx, Y, dz);
                if (level.getBlockState(pos).is(Blocks.CRYING_OBSIDIAN)) continue;
                var timer = BlockTimers.inspect(level, pos);
                if (timer.isEmpty() || timer.get().kind() != TimerEntry.Kind.RESTORE) return OptionalLong.empty();
                longest = Math.max(longest, timer.get().remainingMillis());
            }
        }
        return OptionalLong.of(Math.max(0, longest));
    }

    public static Component brokenMessage(ServerLevel level) {
        OptionalLong remaining = millisUntilReformed(level);
        return remaining.isPresent()
            ? NullMessages.error("The main portal is broken. It reforms in {time}, or when someone arrives from the Overworld.",
                formatDuration(remaining.getAsLong()))
            : NullMessages.error("The main portal is broken. It reforms when someone arrives from the Overworld.");
    }

    static String formatDuration(long millis) {
        long seconds = (millis + 999) / 1000;
        return seconds >= 60 ? (seconds / 60) + "m " + (seconds % 60) + "s" : seconds + "s";
    }
}
