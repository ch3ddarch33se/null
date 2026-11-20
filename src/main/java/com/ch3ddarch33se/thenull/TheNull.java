package com.ch3ddarch33se.thenull;

import com.ch3ddarch33se.thenull.block.NullBlocks;
import com.ch3ddarch33se.thenull.timer.BlockTimers;
import com.ch3ddarch33se.thenull.travel.NullPortal;
import com.ch3ddarch33se.thenull.worldgen.CaveSettings;
import com.ch3ddarch33se.thenull.worldgen.LayeredChunkGenerator;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Registers The Null's generator, blocks, travel, timers and commands. */
public final class TheNull implements ModInitializer {
    public static final String MOD_ID = "thenull";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        // Fail at launch, not inside a worldgen thread, if the cave config is invalid.
        CaveSettings settings = CaveSettings.load();
        Registry.register(BuiltInRegistries.CHUNK_GENERATOR, id("layered"), LayeredChunkGenerator.CODEC);
        NullBlocks.initialize();
        NullPortal.initialize();
        BlockTimers.initialize();
        ServerTickEvents.END_SERVER_TICK.register(LayeredChunkGenerator::releaseNoiseCaches);
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            NullCommands.register(dispatcher));

        String version = FabricLoader.getInstance().getModContainer(MOD_ID)
            .map(mod -> mod.getMetadata().getVersion().getFriendlyString())
            .orElse("unknown");
        LOGGER.info("The Null {} initialized with {}", version, settings);
    }
}
