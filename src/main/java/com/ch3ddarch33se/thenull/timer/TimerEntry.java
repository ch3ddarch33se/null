package com.ch3ddarch33se.thenull.timer;

import com.mojang.serialization.Codec;
import java.util.Optional;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One persistent timer for one block position.
 *
 * @param kind     what happens at the deadline
 * @param deadline wall-clock epoch milliseconds
 * @param restore  the natural terrain that belongs at this position, if any.
 *                 Always present for {@link Kind#RESTORE}. For the other kinds
 *                 it is restored after the block is removed, so covering a
 *                 hole never erases the terrain underneath.
 */
public record TimerEntry(Kind kind, long deadline, Optional<BlockState> restore) {
    public enum Kind implements StringRepresentable {
        /** Natural terrain was removed; it flickers back, then returns. */
        RESTORE("restore"),
        /** A foreign block in the lower Null; it is removed at the deadline. */
        CORRODE("corrode"),
        /** A native block that was not part of the terrain; it is removed at the deadline. */
        EXPIRE("expire");

        public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        private final String name;

        Kind(String name) { this.name = name; }

        @Override public String getSerializedName() { return name; }
    }

    public TimerEntry {
        if (kind == Kind.RESTORE && restore.isEmpty()) {
            throw new IllegalArgumentException("A restore timer needs a block to restore");
        }
    }

    static TimerEntry restore(BlockState state, long deadline) {
        return new TimerEntry(Kind.RESTORE, deadline, Optional.of(state));
    }
}
