package com.ch3ddarch33se.thenull.travel;

import com.ch3ddarch33se.thenull.TheNull;
import com.ch3ddarch33se.thenull.text.NullMessages;
import com.ch3ddarch33se.thenull.worldgen.NullLayout;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Set;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Travel between the Overworld, the upper Sift and the lower Null. Saving the
 * return origin and rebuilding the portal happen in {@code ServerPlayerNullMixin}
 * for every teleport into the dimension, commands included.
 */
public final class NullTeleport {
    // The central chamber replaced the original exposed surface around (0, 0).
    private static final int[] ENTRY_COLUMNS = {400, 416, 432};
    private static final int ENTRY_SCAN_TOP = -250;
    private static final int ENTRY_SCAN_BOTTOM = -440;
    private static final int SURFACE_MIN = 8;
    private static final int SURFACE_MAX = 40;
    private static final int SURFACE_STEP = 4;

    private NullTeleport() { }

    /** {@code /null enter}: land on exposed native surface in the lower Null. */
    public static int enter(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel sift = sift(source.getServer());
        if (sift == null) {
            NullMessages.send(source, NullMessages.error("The Sift dimension is not loaded."));
            return 0;
        }
        for (int x : ENTRY_COLUMNS) {
            for (int z : ENTRY_COLUMNS) {
                sift.getChunkAt(new BlockPos(x, ENTRY_SCAN_TOP, z));
                for (int y = ENTRY_SCAN_TOP; y >= ENTRY_SCAN_BOTTOM; y--) {
                    BlockPos floor = new BlockPos(x, y, z);
                    if (sift.getBlockState(floor).is(Blocks.SCULK) && SafeLanding.isSafeFloor(sift, floor)) {
                        teleport(player, sift, Vec3.atBottomCenterOf(floor.above()), player.getYRot(), player.getXRot());
                        NullMessages.send(player, NullMessages.topic(NullMessages.NULL,
                            "You entered {region}. Use {command} to return.", "the lower Null", "/null leave"));
                        return 1;
                    }
                }
            }
        }
        NullMessages.send(source, NullMessages.error("No safe Null surface was found. Try a fresh world."));
        return 0;
    }

    /** {@code /null surface}: land on the upper Sift near the development area. */
    public static int surface(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel sift = sift(source.getServer());
        if (sift == null) {
            NullMessages.send(source, NullMessages.error("The Sift dimension is not loaded."));
            return 0;
        }
        for (int x = SURFACE_MIN; x <= SURFACE_MAX; x += SURFACE_STEP) {
            for (int z = SURFACE_MIN; z <= SURFACE_MAX; z += SURFACE_STEP) {
                sift.getChunkAt(new BlockPos(x, 0, z));
                for (int y = NullLayout.UPPER_MAX_Y - 5; y > NullLayout.UPPER_MIN_Y; y--) {
                    BlockPos floor = new BlockPos(x, y, z);
                    if (SafeLanding.isSafeFloor(sift, floor)) {
                        teleport(player, sift, Vec3.atBottomCenterOf(floor.above()), player.getYRot(), player.getXRot());
                        NullMessages.send(player, NullMessages.success("You arrived on the {region}.", "upper Sift"));
                        return 1;
                    }
                }
            }
        }
        NullMessages.send(source, NullMessages.error("No safe upper surface was found near the landing area."));
        return 0;
    }

    /** {@code /null leave}: return to the saved origin. */
    public static int leave(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel sift = sift(source.getServer());
        if (needsPortal(player) && !NullPortal.isIntact(sift)) {
            NullMessages.send(source, NullPortal.brokenMessage(sift));
            return 0;
        }
        if (!returnToOrigin(player)) {
            NullMessages.send(source, NullMessages.error("Your saved origin is unavailable and no safe landing was found."));
            return 0;
        }
        NullMessages.send(player, NullMessages.success("You returned to your saved origin."));
        return 1;
    }

    public static boolean leaveFromPortal(ServerPlayer player) {
        if (!NullPortal.isIntact(sift(player.level().getServer())) || !returnToOrigin(player)) return false;
        NullMessages.send(player, NullMessages.success("You returned to your saved origin."));
        return true;
    }

    /** The upper Sift is reachable without the portal; only the lower Null depends on it. */
    private static boolean needsPortal(ServerPlayer player) {
        return NullLayout.isNullDimension(player.level()) && NullLayout.isLowerRegion(player.getY());
    }

    private static boolean returnToOrigin(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        PlayerData.Origin origin = PlayerData.origin(player);
        ServerLevel destination = origin == null ? null : originLevel(server, origin);
        if (destination != null) {
            BlockPos saved = BlockPos.containing(origin.x(), origin.y(), origin.z());
            destination.getChunkAt(saved);
            if (SafeLanding.isSafeFeet(destination, saved)) {
                teleport(player, destination, new Vec3(origin.x(), origin.y(), origin.z()), origin.yaw(), origin.pitch());
            } else {
                // The origin changed since it was saved (lava, blocks); land close by instead.
                BlockPos nearby = SafeLanding.findNear(destination, saved);
                if (nearby == null) return false;
                teleport(player, destination, Vec3.atBottomCenterOf(nearby), origin.yaw(), origin.pitch());
            }
            PlayerData.clear(player);
            return true;
        }

        ServerLevel overworld = server.getLevel(Level.OVERWORLD);
        if (overworld == null) return false;
        BlockPos spawn = server.getRespawnData().pos();
        BlockPos safe = SafeLanding.isSafeFeet(overworld, spawn) ? spawn : SafeLanding.findNear(overworld, spawn);
        if (safe == null) return false;
        teleport(player, overworld, Vec3.atBottomCenterOf(safe), player.getYRot(), player.getXRot());
        PlayerData.clear(player);
        return true;
    }

    private static ServerLevel originLevel(MinecraftServer server, PlayerData.Origin origin) {
        Identifier id = Identifier.tryParse(origin.dimension());
        if (id == null) {
            TheNull.LOGGER.warn("Ignoring malformed saved origin dimension {}", origin.dimension());
            return null;
        }
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    private static ServerLevel sift(MinecraftServer server) {
        return server.getLevel(NullLayout.WORLD);
    }

    private static void teleport(ServerPlayer player, ServerLevel destination, Vec3 position, float yaw, float pitch) {
        player.stopRiding();
        player.teleportTo(destination, position.x, position.y, position.z, Set.<Relative>of(), yaw, pitch, true);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
    }
}
