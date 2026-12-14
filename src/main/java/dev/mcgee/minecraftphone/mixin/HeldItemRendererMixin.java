package dev.mcgee.minecraftphone.mixin;

import dev.mcgee.minecraftphone.MinecraftPhoneMod;
import dev.mcgee.minecraftphone.PhoneCosmetic;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Replaces only the rendered offhand stack. The real inventory stack is untouched.
 */
@Mixin(HeldItemRenderer.class)
public abstract class HeldItemRendererMixin {
    @ModifyVariable(
            method = "renderFirstPersonItem",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 0
    )
    private ItemStack minecraftphone$renderCosmeticPhone(ItemStack original) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!PhoneCosmetic.isEnabled() || client.player == null) {
            return original;
        }

        // The offhand stack is passed directly to renderFirstPersonItem.
        if (original == client.player.getOffHandStack() && MinecraftPhoneMod.PHONE_ITEM != null) {
            return PhoneCosmetic.createVisualStack();
        }
        return original;
    }
}
