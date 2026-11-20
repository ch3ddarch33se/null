package com.ch3ddarch33se.thenull.client.mixin;

import com.ch3ddarch33se.thenull.client.NullClientEffects;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Minecraft 26.3's section graph measures view distance on X/Z only, which in
 * a 2016-block-tall dimension queues ~126 vertical sections per column. The
 * opaque bedrock separator splits the two regions, so:
 * <ul>
 *   <li>Above it, sections below the separator are never visible; the upper
 *       band keeps vanilla's column distance so distant mountains stay whole.</li>
 *   <li>Below it, the upper band is never visible, and the deep open cave and
 *       chamber use a spherical distance.</li>
 * </ul>
 */
@Mixin(SectionOcclusionGraph.class)
abstract class SphericalSectionCullingMixin {
    /** Section containing the separator (blocks -16..-1). */
    private static final int SEPARATOR_SECTION_Y = -1;

    @Shadow private ViewArea viewArea;

    @Inject(method = "isInViewDistance", at = @At("HEAD"), cancellable = true)
    private void thenull$cullAcrossSeparator(long section, long cameraSection, CallbackInfoReturnable<Boolean> cir) {
        if (!NullClientEffects.inNullDimension()) return;
        int sectionY = SectionPos.y(section);
        boolean cameraBelow = SectionPos.y(cameraSection) < 0;
        if (!cameraBelow) {
            if (sectionY < SEPARATOR_SECTION_Y) cir.setReturnValue(false);
            return; // vanilla distance for the upper band
        }
        if (sectionY > SEPARATOR_SECTION_Y) {
            cir.setReturnValue(false);
            return;
        }
        long dx = SectionPos.x(section) - SectionPos.x(cameraSection);
        long dy = sectionY - SectionPos.y(cameraSection);
        long dz = SectionPos.z(section) - SectionPos.z(cameraSection);
        // Center-to-center distance already includes the configured outer section.
        long radius = viewArea.getViewDistance();
        cir.setReturnValue(dx * dx + dy * dy + dz * dz <= radius * radius);
    }
}
