package com.ch3ddarch33se.thenull;

import com.ch3ddarch33se.thenull.travel.NullTeleport;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.permissions.Permissions;

/** Operator-only {@code /null} development commands. */
final class NullCommands {
    private NullCommands() { }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("null")
            .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
            .then(Commands.literal("enter").executes(context -> NullTeleport.enter(context.getSource())))
            .then(Commands.literal("leave").executes(context -> NullTeleport.leave(context.getSource())))
            .then(Commands.literal("surface").executes(context -> NullTeleport.surface(context.getSource()))));
    }
}
