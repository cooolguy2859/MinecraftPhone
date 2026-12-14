package dev.mcgee.minecraftphone;

import net.minecraft.client.util.InputUtil;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.util.Identifier;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

public final class MinecraftPhoneClient implements ClientModInitializer {
    private static KeyBinding openPhoneKey;
    private static KeyBinding togglePhoneVisualKey;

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

        togglePhoneVisualKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.minecraftphone.toggle_visual",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_H,
                category
        ));

        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> BrowserManager.shutdown());

        // The phone UI is opened only with P; right-click remains normal Minecraft use.

        WorldRenderEvents.END_MAIN.register(context ->
                PhoneCameraPreview.captureWorldFrame(MinecraftClient.getInstance()));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("phone")
                        .executes(context -> {
                            boolean enabled = PhoneCosmetic.toggle();
                            context.getSource().sendFeedback(Text.literal(enabled
                                    ? "Phone visual enabled. Your real offhand item is unchanged."
                                    : "Phone visual hidden. Your real offhand item is unchanged."));
                            return 1;
                        })
                        .then(ClientCommandManager.literal("on").executes(context -> {
                            PhoneCosmetic.setEnabled(true);
                            context.getSource().sendFeedback(Text.literal(
                                    "Phone visual enabled. Your real offhand item is unchanged."));
                            return 1;
                        }))
                        .then(ClientCommandManager.literal("off").executes(context -> {
                            PhoneCosmetic.setEnabled(false);
                            context.getSource().sendFeedback(Text.literal(
                                    "Phone visual hidden. Your real offhand item is unchanged."));
                            return 1;
                        }))
                )
        );

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (togglePhoneVisualKey.wasPressed()) {
                boolean enabled = PhoneCosmetic.toggle();
                if (client.player != null) {
                    client.player.sendMessage(Text.literal(enabled
                            ? "Phone visual enabled."
                            : "Phone visual hidden."), true);
                }
            }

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
