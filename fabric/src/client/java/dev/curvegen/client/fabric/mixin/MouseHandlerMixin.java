package dev.curvegen.client.fabric.mixin;

import dev.curvegen.client.edit.Capture;
import dev.curvegen.client.edit.Editor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    private boolean curvegen$inWorld(long handle) {
        return handle != 0
                && handle == minecraft.getWindow().handle()
                && minecraft.gui.screen() == null
                && minecraft.gui.overlay() == null;
    }

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    void curvegen$onButton(long handle, MouseButtonInfo button, int action, CallbackInfo ci) {
        if (curvegen$inWorld(handle)
                && (Capture.mouseButton(button.button(), action == 1)
                        || Editor.mouseButton(button.button(), action == 1))) ci.cancel();
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    void curvegen$onScroll(long handle, double x, double y, CallbackInfo ci) {
        if (curvegen$inWorld(handle) && Editor.mouseScroll(y)) ci.cancel();
    }
}
