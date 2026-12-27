package dev.voidclient.mixin;

import dev.voidclient.VoidCoreClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Unique private long voidcore$lastZoomNs = 0L;

    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void voidcore$smoothZoom(Camera camera, float tickProgress, boolean changingFov, CallbackInfoReturnable<Float> cir) {
        if (!VoidCoreClient.CONFIG.smoothZoom || !changingFov) {
            return;
        }
        long now = System.nanoTime();
        float dt = voidcore$lastZoomNs == 0L ? 0.008f : (now - voidcore$lastZoomNs) / 1_000_000_000.0f;
        voidcore$lastZoomNs = now;
        float base = cir.getReturnValueF();
        float zoomed = VoidCoreClient.stepZoomFactor(base, dt);
        if (Math.abs(zoomed - base) > 0.05f) {
            cir.setReturnValue(zoomed);
        }
    }

    @Inject(method = "tiltViewWhenHurt", at = @At("HEAD"), cancellable = true)
    private void voidcore$scaleHurtCam(MatrixStack matrices, float tickProgress, CallbackInfo ci) {
        if (VoidCoreClient.CONFIG.hurtCamScale <= 0.01f) {
            ci.cancel();
        }
    }
}
