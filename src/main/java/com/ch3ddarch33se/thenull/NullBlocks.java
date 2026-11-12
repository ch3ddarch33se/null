package com.ch3ddarch33se.thenull;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** Placeholder native Null blocks for the original art phase. */
public final class NullBlocks {
    public static final Block ABYSSITE_STONE = register("abyssite_stone", 3.0F);
    public static final Block ABYSSITE_ORE = register("abyssite_ore", 4.0F);
    public static final Block NULLITE = register("nullite", 2.5F);

    private NullBlocks() { }

    public static void initialize() { }

    private static Block register(String path, float hardness) {
        Identifier id = Identifier.parse(TheNull.MOD_ID + ":" + path);
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id);
        Block block = new Block(BlockBehaviour.Properties.of()
            .strength(hardness, 6.0F)
            .setId(key));
        return Registry.register(BuiltInRegistries.BLOCK, id, block);
    }
}
