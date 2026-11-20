package com.ch3ddarch33se.thenull.timer;

import com.ch3ddarch33se.thenull.TheNull;
import com.ch3ddarch33se.thenull.block.NullBlocks;
import com.ch3ddarch33se.thenull.travel.NullPortal;
import com.ch3ddarch33se.thenull.worldgen.NullLayout;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.LongSupplier;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

/**
 * Wall-clock regeneration and corrosion in the lower Null.
 *
 * <p>Every block change in a loaded lower-Null chunk passes through
 * {@link #onBlockChanged}, whatever caused it: players, pistons, fluids,
 * explosions, falling blocks, growth, dispensers or commands. Each position
 * holds at most one {@link TimerEntry}, and that entry remembers the natural
 * terrain underneath it:
 * <ul>
 *   <li>Removing natural native terrain schedules {@code RESTORE}: after
 *       {@value #RESTORE_MILLIS} ms it flickers for {@value #FLICKER_MILLIS} ms
 *       and returns. Ores return as host stone.</li>
 *   <li>A foreign block schedules {@code CORRODE} and is removed after
 *       {@value #CORRODE_MILLIS} ms. Changing its id (concrete powder setting,
 *       dirt turning to grass) keeps the original deadline.</li>
 *   <li>A native block that was not part of the terrain schedules
 *       {@code EXPIRE} and is removed after {@value #EXPIRE_MILLIS} ms.</li>
 *   <li>Removing a corroding or expiring block returns the terrain it
 *       covered.</li>
 * </ul>
 * The main portal is terrain too: a broken portal block reforms after
 * {@value #PORTAL_RESTORE_MILLIS} ms, and placing crying obsidian back is permanent.
 */
public final class BlockTimers {
    public static final long RESTORE_MILLIS = 60_000L;
    public static final long CORRODE_MILLIS = 90_000L;
    public static final long EXPIRE_MILLIS = 3_600_000L;
    public static final long PORTAL_RESTORE_MILLIS = 300_000L;
    public static final long FLICKER_MILLIS = 5_000L;
    private static final long FLICKER_STEP_MILLIS = 200L;
    private static final long BLOCKED_RETRY_MILLIS = 1_000L;
    /** Bounds per-chunk save data; new timers beyond it are refused and logged. */
    static final int MAX_ENTRIES_PER_CHUNK = 16_384;
    /** Bounds tick time when many timers come due at once, e.g. on chunk load. */
    private static final int MAX_STEPS_PER_TICK = 512;
    private static final float RESTORE_DAMAGE = 2.0F;

    /** Persistent per-chunk timers. Public so other mods can recognise the data. */
    public static final AttachmentType<ChunkTimers> ATTACHMENT = AttachmentRegistry.<ChunkTimers>builder()
        .persistent(ChunkTimers.CODEC)
        .buildAndRegister(TheNull.id("position_timers"));

    private static LongSupplier clock = System::currentTimeMillis;
    private static Scheduler scheduler;
    /** Set while this class writes blocks, so its own writes are not re-classified. */
    private static boolean applying;

    /** A read-only view of the timer at a position. */
    public record Timer(TimerEntry.Kind kind, long remainingMillis, Optional<BlockState> restore) { }

    private BlockTimers() { }

    public static void initialize() {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> scheduler = new Scheduler());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> scheduler = null);
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
            if (scheduler != null) scheduler.load(level, chunk);
        });
        ServerTickEvents.END_SERVER_TICK.register(BlockTimers::tick);
        // A materializing block cannot be mined for early drops or a permanent hole.
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) ->
            !(world instanceof ServerLevel level) || !isMaterializing(level, pos));
    }

    /** Replaces the wall clock. Intended for deterministic tests. */
    public static void useClock(LongSupplier replacement) {
        clock = replacement == null ? System::currentTimeMillis : replacement;
    }

    /** The natural form restored after removal: ores return as their host stone. */
    public static BlockState restoredForm(BlockState removed) {
        return removed.is(NullBlocks.ABYSSITE_ORE) ? NullBlocks.ABYSSITE_STONE.defaultBlockState() : removed;
    }

    public static Optional<Timer> inspect(ServerLevel level, BlockPos pos) {
        ChunkTimers timers = level.getChunkAt(pos).getAttached(ATTACHMENT);
        TimerEntry entry = timers == null ? null : timers.get(pos.asLong());
        if (entry == null) return Optional.empty();
        return Optional.of(new Timer(entry.kind(), entry.deadline() - clock.getAsLong(), entry.restore()));
    }

    /** True while restored terrain is flickering back in at this position. */
    public static boolean isMaterializing(ServerLevel level, BlockPos pos) {
        if (scheduler == null || !NullLayout.isLowerNull(level, pos)) return false;
        ChunkTimers timers = level.getChunkAt(pos).getAttached(ATTACHMENT);
        TimerEntry entry = timers == null ? null : timers.get(pos.asLong());
        return entry != null && entry.kind() == TimerEntry.Kind.RESTORE && !level.getBlockState(pos).isAir();
    }

    /** Called from {@code LevelChunkBlockChangeMixin} after every effective block change. */
    public static void onBlockChanged(LevelChunk chunk, BlockPos pos, BlockState oldState, BlockState newState) {
        if (applying || scheduler == null || !(chunk.getLevel() instanceof ServerLevel level)) return;
        if (!NullLayout.isLowerNull(level, pos) || !level.getServer().isSameThread()) return;
        BlockPos at = pos.immutable();
        BlockClass before = BlockClass.of(at, oldState);
        BlockClass after = BlockClass.of(at, newState);
        if (before == after && oldState.getBlock() == newState.getBlock()) return;

        ChunkTimers timers = chunk.getAttached(ATTACHMENT);
        TimerEntry existing = timers == null ? null : timers.get(at.asLong());
        TimerEntry next = transition(existing, before, oldState, after, at, clock.getAsLong());
        if (next != existing) write(level, chunk, at, next);
    }

    /** The timer a position should hold after a change from {@code before} to {@code after}. */
    private static TimerEntry transition(TimerEntry existing, BlockClass before, BlockState oldState,
                                         BlockClass after, BlockPos pos, long now) {
        Optional<BlockState> terrain = existing != null ? existing.restore() : naturalTerrain(before, oldState);
        return switch (after) {
            case EMPTY, IGNORED -> existing != null && existing.kind() == TimerEntry.Kind.RESTORE
                ? existing
                : terrain.map(state -> TimerEntry.restore(state, now + restoreDelay(pos, state))).orElse(null);
            case NATIVE -> existing != null && existing.kind() == TimerEntry.Kind.EXPIRE
                ? existing
                : new TimerEntry(TimerEntry.Kind.EXPIRE, now + EXPIRE_MILLIS, terrain);
            case FOREIGN -> existing != null && existing.kind() == TimerEntry.Kind.CORRODE
                ? existing
                : new TimerEntry(TimerEntry.Kind.CORRODE, now + CORRODE_MILLIS, terrain);
            case PORTAL -> null;
        };
    }

    /** Terrain that was present before any timer touched this position. */
    private static Optional<BlockState> naturalTerrain(BlockClass type, BlockState state) {
        return switch (type) {
            case NATIVE -> Optional.of(restoredForm(state));
            case PORTAL -> Optional.of(state);
            default -> Optional.empty();
        };
    }

    private static long restoreDelay(BlockPos pos, BlockState state) {
        return BlockClass.of(pos, state) == BlockClass.PORTAL ? PORTAL_RESTORE_MILLIS : RESTORE_MILLIS;
    }

    public static void tick(MinecraftServer server) {
        Scheduler active = scheduler;
        if (active == null) return;
        long now = clock.getAsLong();
        for (int step = 0; step < MAX_STEPS_PER_TICK; step++) {
            Scheduler.Wake wake = active.queue.peek();
            if (wake == null || wake.at() > now) return;
            active.queue.poll();
            if (!active.isCurrent(wake)) continue;

            ServerLevel level = server.getLevel(wake.key().dimension());
            BlockPos pos = BlockPos.of(wake.key().pos());
            LevelChunk chunk = level == null ? null : level.getChunkSource().getChunkNow(
                SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
            ChunkTimers timers = chunk == null ? null : chunk.getAttached(ATTACHMENT);
            TimerEntry entry = timers == null ? null : timers.get(wake.key().pos());
            if (entry == null) {
                // Unloaded chunks resume from their saved entries on the next load.
                active.serials.remove(wake.key());
                continue;
            }
            long next = advance(level, chunk, pos, entry, now);
            if (next >= 0) active.schedule(wake.key(), next);
        }
    }

    /** Applies a due timer. Returns the next wake time, or -1 when the entry was rewritten or removed. */
    private static long advance(ServerLevel level, LevelChunk chunk, BlockPos pos, TimerEntry entry, long now) {
        if (entry.kind() == TimerEntry.Kind.RESTORE) return advanceRestore(level, chunk, pos, entry, now);
        if (now < entry.deadline()) return entry.deadline();
        BlockClass expected = entry.kind() == TimerEntry.Kind.CORRODE ? BlockClass.FOREIGN : BlockClass.NATIVE;
        if (BlockClass.of(pos, level.getBlockState(pos)) == expected) {
            // Container contents drop through vanilla's block-entity removal side effects.
            apply(level, pos, Blocks.AIR.defaultBlockState());
        }
        write(level, chunk, pos, entry.restore()
            .map(state -> TimerEntry.restore(state, now + FLICKER_MILLIS))
            .orElse(null));
        return -1;
    }

    private static long advanceRestore(ServerLevel level, LevelChunk chunk, BlockPos pos, TimerEntry entry, long now) {
        long flickerStart = entry.deadline() - FLICKER_MILLIS;
        if (now < flickerStart) return flickerStart;

        BlockState restore = entry.restore().orElseThrow();
        BlockState current = level.getBlockState(pos);
        boolean showing = current.equals(restore);
        if (!showing && !BlockClass.isOverwritable(pos, current)) {
            if (current.is(Blocks.MOVING_PISTON)) return now + BLOCKED_RETRY_MILLIS;
            // Occupied by a change that bypassed block updates (e.g. direct section edits).
            write(level, chunk, pos, null);
            return -1;
        }
        if (now < entry.deadline()) {
            apply(level, pos, showing ? Blocks.AIR.defaultBlockState() : restore);
            return Math.min(now + FLICKER_STEP_MILLIS, entry.deadline());
        }
        if (!restore.canSurvive(level, pos)) {
            // e.g. lichen whose supporting wall is still missing: wait for it.
            if (showing) apply(level, pos, Blocks.AIR.defaultBlockState());
            write(level, chunk, pos, TimerEntry.restore(restore, now + RESTORE_MILLIS));
            return -1;
        }
        apply(level, pos, restore);
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, new AABB(pos),
            candidate -> candidate.isAlive() && !candidate.isSpectator())) {
            entity.hurt(level.damageSources().inWall(), RESTORE_DAMAGE);
        }
        write(level, chunk, pos, null);
        return -1;
    }

    private static void apply(ServerLevel level, BlockPos pos, BlockState state) {
        applying = true;
        try {
            level.setBlock(pos, state, Block.UPDATE_ALL);
        } finally {
            applying = false;
        }
    }

    /** Stores, replaces or removes ({@code entry == null}) the timer at a position. */
    private static void write(ServerLevel level, LevelChunk chunk, BlockPos pos, TimerEntry entry) {
        Scheduler active = scheduler;
        if (active == null) return;
        long key = pos.asLong();
        ChunkTimers timers = chunk.getAttached(ATTACHMENT);
        if (entry == null) {
            if (timers == null || timers.remove(key) == null) return;
            if (timers.isEmpty()) chunk.removeAttached(ATTACHMENT);
            chunk.markUnsaved();
            active.forget(level.dimension(), key);
            return;
        }
        if (timers == null) {
            timers = new ChunkTimers();
            chunk.setAttached(ATTACHMENT, timers);
        }
        if (!timers.contains(key) && timers.size() >= MAX_ENTRIES_PER_CHUNK) {
            active.warnFull(chunk.getPos());
            return;
        }
        timers.put(key, entry);
        chunk.markUnsaved();
        active.schedule(new Scheduler.Key(level.dimension(), key), firstWake(entry));
    }

    private static long firstWake(TimerEntry entry) {
        return entry.kind() == TimerEntry.Kind.RESTORE ? entry.deadline() - FLICKER_MILLIS : entry.deadline();
    }

    /**
     * In-memory wake-up queue for one server run. Saved chunk data is the
     * source of truth; a wake is current only while its serial matches the
     * position's latest schedule, so replaced timers never fire twice.
     */
    private static final class Scheduler {
        record Key(ResourceKey<Level> dimension, long pos) { }
        record Wake(long at, Key key, long serial) { }

        final PriorityQueue<Wake> queue = new PriorityQueue<>(Comparator.comparingLong(Wake::at));
        final Map<Key, Long> serials = new HashMap<>();
        private final Set<ChunkPos> warnedChunks = new HashSet<>();
        private long nextSerial;

        void schedule(Key key, long at) {
            long serial = ++nextSerial;
            serials.put(key, serial);
            queue.add(new Wake(at, key, serial));
        }

        boolean isCurrent(Wake wake) {
            Long serial = serials.get(wake.key());
            return serial != null && serial == wake.serial();
        }

        void forget(ResourceKey<Level> dimension, long pos) {
            serials.remove(new Key(dimension, pos));
        }

        void load(ServerLevel level, LevelChunk chunk) {
            ChunkTimers timers = chunk.getAttached(ATTACHMENT);
            if (timers == null) return;
            timers.forEach((pos, entry) -> schedule(new Key(level.dimension(), pos), firstWake(entry)));
        }

        void warnFull(ChunkPos chunk) {
            if (warnedChunks.add(chunk)) {
                TheNull.LOGGER.warn("Chunk {} reached {} block timers; further changes there are not timed",
                    chunk, MAX_ENTRIES_PER_CHUNK);
            }
        }
    }
}
