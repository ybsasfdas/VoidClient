package dev.voidclient.mixin;

import dev.voidclient.VoidCoreClient;
import net.minecraft.client.Mouse;
import net.minecraft.client.input.MouseInput;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mouse.class)
public abstract class MouseMixin {
    @Inject(method = "onMouseButton", at = @At("HEAD"))
    private void voidcore$recordClick(long window, MouseInput input, int action, CallbackInfo ci) {
        if (action != GLFW.GLFW_PRESS) return;
        int button = input.button();
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            VoidCoreClient.STATS.recordClick(true);
        } else if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            VoidCoreClient.STATS.recordClick(false);
        }
    }

    @Inject(method = "onMouseScroll", at = @At("HEAD"), cancellable = true)
    private void voidcore$zoomScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (VoidCoreClient.isZoomHeld()) {
            VoidCoreClient.onZoomScroll(vertical);
            ci.cancel();
        }
    }

    @ModifyVariable(method = "updateMouse", at = @At("HEAD"), argsOnly = true)
    private double voidcore$clampSpike(double timeDelta) {
        if (VoidCoreClient.CONFIG.mouseSpikeClamp && timeDelta > 0.05) {
            return 0.05;
        }
        return timeDelta;
    }
}
