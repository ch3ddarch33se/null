package com.ch3ddarch33se.thenull.mixin;

import com.ch3ddarch33se.thenull.text.NullMessages;
import com.ch3ddarch33se.thenull.travel.NullPortal;
import com.ch3ddarch33se.thenull.travel.PlayerData;
import com.ch3ddarch33se.thenull.worldgen.NullLayout;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Entry bookkeeping and the lower-Null spawn-point ban. */
@Mixin(ServerPlayer.class)
abstract class ServerPlayerNullMixin {
    /** Every teleport into the dimension saves a return point; Overworld arrivals rebuild the portal. */
    @Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FFZ)Z", at = @At("HEAD"))
    private void thenull$captureOriginOnEntry(ServerLevel destination, double x, double y, double z,
                                              Set<Relative> relatives, float yaw, float pitch,
                                              boolean avoidSuffocation, CallbackInfoReturnable<Boolean> cir) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (NullLayout.isNullDimension(player.level()) || !NullLayout.isNullDimension(destination)) return;
        if (player.level().dimension().equals(Level.OVERWORLD)) NullPortal.regenerate(destination);
        PlayerData.capture(player);
    }

    @Inject(method = "setRespawnPosition", at = @At("HEAD"), cancellable = true)
    private void thenull$denyLowerNullRespawn(ServerPlayer.RespawnConfig config, boolean sendMessage, CallbackInfo ci) {
        if (config == null || !config.respawnData().dimension().equals(NullLayout.WORLD)
            || !NullLayout.isLowerRegion(config.respawnData().pos().getY())) {
            return;
        }
        ci.cancel();
        if (sendMessage) {
            NullMessages.send((ServerPlayer) (Object) this,
                NullMessages.error("You can't set your spawn point inside the Null."));
        }
    }
}
