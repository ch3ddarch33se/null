package com.ch3ddarch33se.thenull.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * The vertical layout of the single {@code thenull:sift} dimension. Every
 * system that needs to know which region a coordinate belongs to reads these
 * constants instead of repeating the numbers.
 *
 * <pre>
 *   255 ┐ upper Sift surface (vanilla noise band 0..255)
 *     0 ┘
 *    -1 ┐ bedrock separator
 *    -4 ┘
 *    -5 ┐ guaranteed air gap
 *  -256 ┘
 *  -257 ┐ lower Null: native surface band, caves, central chamber
 * -1756 ┘ chamber floor
 * -1757 ┐ bottom bedrock
 * -1760 ┘
 * </pre>
 */
public final class NullLayout {
    public static final Identifier ID = Identifier.parse("thenull:sift");
    public static final ResourceKey<Level> WORLD = ResourceKey.create(Registries.DIMENSION, ID);

    public static final int MIN_Y = -1760;
    public static final int HEIGHT = 2016;
    public static final int UPPER_MIN_Y = 0;
    public static final int UPPER_MAX_Y = 255;
    /** Lowest block of the bedrock separator; everything below it is the lower Null. */
    public static final int SEPARATOR_MIN_Y = -4;
    public static final int GAP_MIN_Y = -256;
    /** Bottom of the vanilla-noise native surface band. */
    public static final int SURFACE_MIN_Y = -368;

    private NullLayout() { }

    public static boolean isNullDimension(Level level) {
        return level.dimension().equals(WORLD);
    }

    /** True below the bedrock separator, in the lower Null region. */
    public static boolean isLowerRegion(double y) {
        return y < SEPARATOR_MIN_Y;
    }

    public static boolean isLowerNull(Level level, BlockPos pos) {
        return isNullDimension(level) && isLowerRegion(pos.getY());
    }
}
