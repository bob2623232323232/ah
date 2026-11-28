package dev.esscodes.mixin;

import dev.esscodes.AhOverlay;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws our overlays at the very end of the container screen's own render, which is before the item tooltip is drawn.
 * (Fabric's afterRender event fires after the tooltip, so anything drawn there ends up on top of it.)
 */
@Mixin(AbstractContainerScreen.class)
public abstract class ContainerScreenMixin {
    @Shadow
    protected int leftPos;
    @Shadow
    protected int topPos;
    @Shadow
    protected int imageWidth;

    @Inject(method = "render", at = @At("TAIL"))
    private void esscodes$overlays(GuiGraphics g, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        AhOverlay.render((AbstractContainerScreen<?>) (Object) this, g, leftPos, topPos, imageWidth);
    }
}
