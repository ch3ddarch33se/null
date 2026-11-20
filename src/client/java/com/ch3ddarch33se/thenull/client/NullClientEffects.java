package com.ch3ddarch33se.thenull.client;

import com.ch3ddarch33se.thenull.worldgen.NullLayout;
import net.minecraft.client.Minecraft;

/** Client-side predicates shared by The Null's renderer mixins. */
public final class NullClientEffects {
    private NullClientEffects() { }

    public static boolean inNullDimension() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null && NullLayout.isNullDimension(minecraft.level);
    }

    /** The player is below the bedrock separator, in the dark lower Null. */
    public static boolean underground() {
        Minecraft minecraft = Minecraft.getInstance();
        return inNullDimension() && minecraft.player != null && NullLayout.isLowerRegion(minecraft.player.getY());
    }
}
