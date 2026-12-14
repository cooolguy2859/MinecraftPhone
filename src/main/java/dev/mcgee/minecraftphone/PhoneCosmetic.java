package dev.mcgee.minecraftphone;

import net.minecraft.item.ItemStack;

/**
 * Client-only visual state for the phone shown in the offhand.
 * This class never reads from or mutates the player's inventory.
 */
public final class PhoneCosmetic {
    private static volatile boolean enabled;

    private PhoneCosmetic() {
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static boolean toggle() {
        enabled = !enabled;
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static ItemStack createVisualStack() {
        if (MinecraftPhoneMod.PHONE_ITEM == null) {
            return ItemStack.EMPTY;
        }
        return new ItemStack(MinecraftPhoneMod.PHONE_ITEM);
    }
}
