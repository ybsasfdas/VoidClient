package dev.voidclient.mixin;

import dev.voidclient.VoidCoreClient;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecraftClient.class)
public abstract class MinecraftClientMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void voidcore$recordFrame(boolean tick, CallbackInfo ci) {
        VoidCoreClient.STATS.recordFrameNow();
    }

    @Inject(method = "getWindowTitle", at = @At("RETURN"), cancellable = true)
    private void voidcore$rebrandWindowTitle(CallbackInfoReturnable<String> cir) {
        if (!VoidCoreClient.CONFIG.voidWindowTitle) return;
        String current = cir.getReturnValue();
        if (current == null || current.isEmpty()) return;
        String updated = current
                .replace("Minecraft*", "VoidClient")
                .replace("Minecraft", "VoidClient");
        if (!updated.equals(current)) {
            cir.setReturnValue(updated);
        }
    }
}
