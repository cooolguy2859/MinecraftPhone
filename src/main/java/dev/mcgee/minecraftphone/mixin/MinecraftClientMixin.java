package dev.mcgee.minecraftphone.mixin;

import dev.mcgee.minecraftphone.PhoneCosmetic;
import dev.mcgee.minecraftphone.PhoneScreen;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Right-click opens the phone when the cosmetic is active and the main hand is empty.
 * Normal main-hand item use continues to work.
 */
@Mixin(MinecraftClient.class)
public abstract class MinecraftClientMixin {
    @Inject(method = "doItemUse", at = @At("HEAD"), cancellable = true)
    private void minecraftphone$openPhone(CallbackInfo ci) {
        MinecraftClient client = (MinecraftClient) (Object) this;
        if (!PhoneCosmetic.isEnabled()
                || client.player == null
                || client.currentScreen != null
                || !client.player.getMainHandStack().isEmpty()) {
            return;
        }

        ci.cancel();
        client.setScreen(new PhoneScreen());
    }
}
