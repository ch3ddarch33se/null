package com.ch3ddarch33se.thenull.timer;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The timers of one chunk, keyed by packed block position. Stored as a chunk
 * attachment; callers mark the chunk unsaved after every mutation. Lookups and
 * updates are O(1), so busy chunks do not copy their whole timer list.
 */
public final class ChunkTimers {
    private record Stored(long pos, TimerEntry entry) {
        static final Stored INVALID = new Stored(0L, null);
        static final Codec<Stored> CODEC = RecordCodecBuilder.<Stored>create(instance -> instance.group(
            Codec.LONG.fieldOf("pos").forGetter(Stored::pos),
            TimerEntry.Kind.CODEC.fieldOf("kind").forGetter(stored -> stored.entry().kind()),
            Codec.LONG.fieldOf("deadline").forGetter(stored -> stored.entry().deadline()),
            BlockState.CODEC.optionalFieldOf("restore").forGetter(stored -> stored.entry().restore())
        ).apply(instance, (pos, kind, deadline, restore) ->
            kind == TimerEntry.Kind.RESTORE && restore.isEmpty()
                ? INVALID
                : new Stored(pos, new TimerEntry(kind, deadline, restore))));
    }

    /**
     * Each entry decodes on its own: an unknown kind or a block from a removed
     * mod drops only that entry instead of the chunk's whole timer list.
     */
    static final Codec<ChunkTimers> CODEC = Stored.CODEC.orElse(Stored.INVALID).listOf()
        .xmap(ChunkTimers::fromStored, ChunkTimers::toStored);

    private final Long2ObjectOpenHashMap<TimerEntry> entries = new Long2ObjectOpenHashMap<>();

    TimerEntry get(long pos) { return entries.get(pos); }

    boolean contains(long pos) { return entries.containsKey(pos); }

    void put(long pos, TimerEntry entry) { entries.put(pos, entry); }

    TimerEntry remove(long pos) { return entries.remove(pos); }

    int size() { return entries.size(); }

    boolean isEmpty() { return entries.isEmpty(); }

    void forEach(BiConsumer<Long, TimerEntry> action) {
        for (Long2ObjectMap.Entry<TimerEntry> entry : entries.long2ObjectEntrySet()) {
            action.accept(entry.getLongKey(), entry.getValue());
        }
    }

    private static ChunkTimers fromStored(List<Stored> stored) {
        var timers = new ChunkTimers();
        for (Stored entry : stored) {
            if (entry.entry() != null) timers.entries.put(entry.pos(), entry.entry());
        }
        return timers;
    }

    private List<Stored> toStored() {
        var stored = new ArrayList<Stored>(entries.size());
        forEach((pos, entry) -> stored.add(new Stored(pos, entry)));
        return stored;
    }
}
