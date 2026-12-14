package dev.mcgee.minecraftphone;

import net.minecraft.client.util.InputUtil;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.util.Identifier;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

public final class MinecraftPhoneClient implements ClientModInitializer {
    private static KeyBinding openPhoneKey;

    @Override
    public void onInitializeClient() {
        KeyBinding.Category category = KeyBinding.Category.create(
                Identifier.of("minecraftphone", "general")
        );

        openPhoneKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.minecraftphone.open",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_P,
                category
        ));

        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> BrowserManager.shutdown());

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("phone")
                        .executes(context -> {
                            boolean enabled = PhoneCosmetic.toggle();
                            context.getSource().sendFeedback(Text.literal(enabled
                                    ? "Phone cosmetic enabled in your offhand. Right-click with an empty main hand to open it."
                                    : "Phone cosmetic hidden. Your inventory was not changed."));
                            return 1;
                        })
                        .then(ClientCommandManager.literal("on").executes(context -> {
                            PhoneCosmetic.setEnabled(true);
                            context.getSource().sendFeedback(Text.literal(
                                    "Phone cosmetic enabled in your offhand. Right-click with an empty main hand to open it."));
                            return 1;
                        }))
                        .then(ClientCommandManager.literal("off").executes(context -> {
                            PhoneCosmetic.setEnabled(false);
                            context.getSource().sendFeedback(Text.literal(
                                    "Phone cosmetic hidden. Your inventory was not changed."));
                            return 1;
                        }))
                )
        );

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openPhoneKey.wasPressed()) {
                if (client.player != null && client.currentScreen == null) {
                    client.setScreen(new PhoneScreen());
                } else if (client.player != null && client.currentScreen instanceof PhoneScreen) {
                    client.setScreen(null);
                }
            }
        });
    }
}
