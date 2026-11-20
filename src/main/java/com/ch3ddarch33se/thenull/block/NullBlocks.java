package com.ch3ddarch33se.thenull.block;

import com.ch3ddarch33se.thenull.TheNull;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** Native Null blocks. Art and loot are placeholders for the original art phase. */
public final class NullBlocks {
    public static final Block ABYSSITE_STONE = register("abyssite_stone", 3.0F);
    public static final Block ABYSSITE_ORE = register("abyssite_ore", 4.0F);
    public static final Block NULLITE = register("nullite", 2.5F);

    /**
     * Blocks that belong to the lower Null. Natural ones regenerate when
     * removed; ones that appear later (placed, pushed or spread) expire.
     * Defined in {@code data/thenull/tags/block/native.json}.
     */
    public static final TagKey<Block> NATIVE = TagKey.create(Registries.BLOCK, TheNull.id("native"));

    private NullBlocks() { }

    /** Forces class initialization so the blocks register during mod init. */
    public static void initialize() { }

    private static Block register(String path, float hardness) {
        var id = TheNull.id(path);
        var key = ResourceKey.create(Registries.BLOCK, id);
        var block = new Block(BlockBehaviour.Properties.of().strength(hardness, 6.0F).setId(key));
        return Registry.register(BuiltInRegistries.BLOCK, id, block);
    }
}
