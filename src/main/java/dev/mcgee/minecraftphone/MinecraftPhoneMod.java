package dev.mcgee.minecraftphone;

import net.fabricmc.api.ModInitializer;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;

/**
 * Registers the cosmetic item in the local client registry.
 * It is never inserted into the player's real inventory or sent to a server.
 */
public final class MinecraftPhoneMod implements ModInitializer {
    public static final Identifier PHONE_ID = Identifier.of("minecraftphone", "phone");
    public static Item PHONE_ITEM;

    @Override
    public void onInitialize() {
        RegistryKey<Item> key = RegistryKey.of(RegistryKeys.ITEM, PHONE_ID);
        PHONE_ITEM = Registry.register(
                Registries.ITEM,
                PHONE_ID,
                new Item(new Item.Settings().registryKey(key).maxCount(1))
        );
    }
}
