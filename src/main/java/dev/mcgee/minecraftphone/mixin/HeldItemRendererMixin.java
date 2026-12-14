package dev.mcgee.minecraftphone.mixin;

import dev.mcgee.minecraftphone.MinecraftPhoneMod;
import dev.mcgee.minecraftphone.PhoneCosmetic;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Replaces only the rendered offhand stack. The actual player inventory stack
 * remains equipped and usable; it is never changed or removed.
 */
@Mixin(HeldItemRenderer.class)
public abstract class HeldItemRendererMixin {
    @ModifyVariable(
            method = "renderFirstPersonItem",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 0
    )
    private ItemStack minecraftphone$renderCosmeticPhone(
            ItemStack original,
            AbstractClientPlayerEntity player,
            float tickProgress,
            float pitch,
            Hand hand,
            float swingProgress,
            ItemStack item,
            float equipProgress,
            MatrixStack matrices,
            OrderedRenderCommandQueue orderedRenderCommandQueue,
            int light
    ) {
        if (PhoneCosmetic.isEnabled()
                && hand == Hand.OFF_HAND
                && MinecraftPhoneMod.PHONE_ITEM != null) {
            // Temporary render-only stack. It never enters the player's inventory.
            return PhoneCosmetic.createVisualStack();
        }
        return original;
    }
}
