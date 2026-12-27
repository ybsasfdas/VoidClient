package dev.voidclient.mixin;

import dev.voidclient.VoidCoreClient;
import net.minecraft.client.ClientBrandRetriever;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientBrandRetriever.class)
public abstract class ClientBrandRetrieverMixin {
    @Inject(method = "getClientModName", at = @At("RETURN"), cancellable = true)
    private static void voidcore$clientBrand(CallbackInfoReturnable<String> cir) {
        if (VoidCoreClient.CONFIG.voidWindowTitle) {
            cir.setReturnValue("VoidClient");
        }
    }
}
