package com.ch3ddarch33se.thenull.verification;

import com.ch3ddarch33se.thenull.block.NullBlocks;
import com.ch3ddarch33se.thenull.timer.BlockTimers;
import com.ch3ddarch33se.thenull.timer.TimerEntry.Kind;
import com.ch3ddarch33se.thenull.travel.NullPortal;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Integration checks for lower-Null block timers. Every change goes through
 * real {@code setBlock} calls, so the block-change hook is exercised the same
 * way pistons, fluids and players exercise it. A controllable clock replaces
 * wall time.
 */
final class BlockTimerVerification {
    private static final int GAP_Y = -100;      // natural air inside the lower region
    private static final int TERRAIN_Y = -800;  // natural solid Sculk below the cave network
    private static final long STEP = 200;

    private BlockTimerVerification() { }

    static String run(ServerLevel level) {
        MinecraftServer server = level.getServer();
        AtomicLong time = new AtomicLong(System.currentTimeMillis());
        BlockTimers.useClock(time::get);
        try {
            // Foreign blocks corrode, whatever placed them.
            BlockPos foreign = at(level, 400, GAP_Y);
            set(level, foreign, Blocks.COBBLESTONE.defaultBlockState());
            requireTimer(level, foreign, Kind.CORRODE, BlockTimers.CORRODE_MILLIS, Optional.empty(), "foreign block");
            advance(server, time, BlockTimers.CORRODE_MILLIS);
            require(level.getBlockState(foreign).isAir() && none(level, foreign), "Foreign block did not corrode");

            BlockPos upper = at(level, 401, 100);
            set(level, upper, Blocks.COBBLESTONE.defaultBlockState());
            require(none(level, upper), "Upper Sift block was given a Null timer");
            set(level, upper, Blocks.AIR.defaultBlockState());

            // Native blocks that were not terrain expire; mining them restores nothing.
            BlockPos placedNative = at(level, 402, GAP_Y);
            set(level, placedNative, Blocks.SCULK.defaultBlockState());
            requireTimer(level, placedNative, Kind.EXPIRE, BlockTimers.EXPIRE_MILLIS, Optional.empty(), "placed native block");
            set(level, placedNative, Blocks.AIR.defaultBlockState());
            require(none(level, placedNative), "Mined placed native block was scheduled for restoration");

            // Natural terrain flickers back; a materializing block cannot be mined.
            BlockPos terrain = at(level, 403, TERRAIN_Y);
            BlockState sculk = Blocks.SCULK.defaultBlockState();
            require(level.getBlockState(terrain).equals(sculk) && none(level, terrain), "Test terrain is not natural Sculk");
            set(level, terrain, Blocks.AIR.defaultBlockState());
            requireTimer(level, terrain, Kind.RESTORE, BlockTimers.RESTORE_MILLIS, Optional.of(sculk), "natural terrain");
            advance(server, time, BlockTimers.RESTORE_MILLIS - BlockTimers.FLICKER_MILLIS);
            boolean sawMaterializing = false;
            for (int i = 0; i < 10; i++) {
                sawMaterializing |= BlockTimers.isMaterializing(level, terrain);
                advance(server, time, STEP);
            }
            require(sawMaterializing, "Restoring terrain never flickered into a protected materializing state");
            advance(server, time, BlockTimers.FLICKER_MILLIS);
            require(level.getBlockState(terrain).equals(sculk) && none(level, terrain), "Natural terrain was not restored");

            // Covering a hole keeps the terrain underneath.
            BlockPos covered = at(level, 404, TERRAIN_Y);
            set(level, covered, Blocks.AIR.defaultBlockState());
            set(level, covered, Blocks.DIRT.defaultBlockState());
            requireTimer(level, covered, Kind.CORRODE, BlockTimers.CORRODE_MILLIS, Optional.of(sculk), "block covering a hole");
            advance(server, time, BlockTimers.CORRODE_MILLIS + BlockTimers.FLICKER_MILLIS + STEP);
            require(level.getBlockState(covered).equals(sculk) && none(level, covered),
                "Terrain under a corroded block was not restored");

            // Changing a block's id keeps its deadline (dirt to grass, concrete powder setting).
            BlockPos changing = at(level, 405, GAP_Y);
            set(level, changing, Blocks.DIRT.defaultBlockState());
            advance(server, time, 10_000);
            set(level, changing, Blocks.GRASS_BLOCK.defaultBlockState());
            requireTimer(level, changing, Kind.CORRODE, BlockTimers.CORRODE_MILLIS - 10_000, Optional.empty(),
                "block that changed id");
            set(level, changing, Blocks.AIR.defaultBlockState());
            require(none(level, changing), "Removing a corroding block left its timer behind");

            // Fluid sources corrode; flowing fluid is ignored.
            BlockPos source = at(level, 406, GAP_Y);
            set(level, source, Blocks.WATER.defaultBlockState());
            requireTimer(level, source, Kind.CORRODE, BlockTimers.CORRODE_MILLIS, Optional.empty(), "water source");
            BlockPos flowing = at(level, 408, GAP_Y);
            set(level, flowing, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 3));
            require(none(level, flowing), "Flowing water was given a timer");
            set(level, source, Blocks.AIR.defaultBlockState());
            set(level, flowing, Blocks.AIR.defaultBlockState());

            // Corroding containers drop their contents instead of deleting them.
            BlockPos chest = at(level, 410, GAP_Y);
            set(level, chest, Blocks.CHEST.defaultBlockState());
            require(level.getBlockEntity(chest) instanceof Container, "Test chest has no container");
            ((Container) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 3));
            advance(server, time, BlockTimers.CORRODE_MILLIS);
            int dropped = level.getEntitiesOfClass(ItemEntity.class, new AABB(chest).inflate(2),
                item -> item.getItem().is(Items.DIAMOND)).stream().mapToInt(item -> item.getItem().getCount()).sum();
            require(level.getBlockState(chest).isAir() && dropped == 3, "Corroded chest lost its contents: " + dropped);
            level.getEntitiesOfClass(ItemEntity.class, new AABB(chest).inflate(2)).forEach(ItemEntity::discard);

            require(BlockTimers.restoredForm(NullBlocks.ABYSSITE_ORE.defaultBlockState())
                .equals(NullBlocks.ABYSSITE_STONE.defaultBlockState()), "Mined ore would regenerate as ore");

            // The portal is terrain with a longer delay, and repairing it is permanent.
            NullPortal.regenerate(level);
            BlockPos portal = new BlockPos(1, NullPortal.Y, 1);
            set(level, portal, Blocks.AIR.defaultBlockState());
            requireTimer(level, portal, Kind.RESTORE, BlockTimers.PORTAL_RESTORE_MILLIS,
                Optional.of(Blocks.CRYING_OBSIDIAN.defaultBlockState()), "broken portal block");
            set(level, portal, Blocks.CRYING_OBSIDIAN.defaultBlockState());
            require(none(level, portal) && NullPortal.isIntact(level), "Repaired portal block was not permanent");

            require(BlockTimers.ATTACHMENT.isPersistent(), "Chunk block timers are not serialized");
        } finally {
            BlockTimers.useClock(null);
        }
        return "PASSED: corrosion of any foreign block, upper-region exclusion, native expiry, flickering terrain "
            + "restore with mining protection, terrain kept under covering blocks, id changes keep deadlines, "
            + "fluid sources only, container contents dropped, ore restores as stone, self-healing portal, persistent data";
    }

    private static BlockPos at(ServerLevel level, int x, int y) {
        BlockPos pos = new BlockPos(x, y, 400);
        level.getChunkAt(pos);
        return pos;
    }

    private static void set(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_ALL);
    }

    private static void advance(MinecraftServer server, AtomicLong time, long millis) {
        long end = time.get() + millis;
        while (time.get() < end) {
            time.set(Math.min(end, time.get() + STEP));
            BlockTimers.tick(server);
        }
    }

    private static boolean none(ServerLevel level, BlockPos pos) {
        return BlockTimers.inspect(level, pos).isEmpty();
    }

    private static void requireTimer(ServerLevel level, BlockPos pos, Kind kind, long duration,
                                     Optional<BlockState> restore, String label) {
        var timer = BlockTimers.inspect(level, pos).orElseThrow(() -> new IllegalStateException(label + " has no timer"));
        require(timer.kind() == kind, label + " timer is " + timer.kind() + ", expected " + kind);
        require(timer.remainingMillis() == duration, label + " timer has " + timer.remainingMillis() + " ms, expected " + duration);
        require(timer.restore().equals(restore), label + " restores " + timer.restore() + ", expected " + restore);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
