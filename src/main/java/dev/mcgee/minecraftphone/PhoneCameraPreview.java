package dev.mcgee.minecraftphone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.util.Identifier;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Live preview of the current Minecraft framebuffer inside the phone's Camera app.
 * Captures are throttled and downscaled so the preview does not read the full
 * game framebuffer every rendered frame.
 */
public final class PhoneCameraPreview {
    private static final Identifier TEXTURE_ID = Identifier.of("minecraftphone", "camera_preview");
    private static final int CAPTURE_INTERVAL_FRAMES = 6;
    private static final int DOWNSCALE_FACTOR = 4;

    private static final AtomicBoolean CAPTURE_PENDING = new AtomicBoolean(false);
    private static volatile boolean active;
    private static volatile boolean ready;
    private static NativeImageBackedTexture texture;
    private static int textureWidth;
    private static int textureHeight;
    private static int framesUntilCapture;
    private static volatile long lastFrameAtMillis;
    private static volatile String captureError;

    private PhoneCameraPreview() {
    }

    public static void setActive(boolean value) {
        active = value;
        if (value) {
            framesUntilCapture = 0;
        }
    }

    /**
     * Called from Fabric's END_MAIN world-render event, before the phone GUI is
     * drawn. This captures the actual Minecraft world instead of recursively
     * capturing the phone screen itself.
     */
    public static void captureWorldFrame(MinecraftClient client) {
        if (!active || client == null) return;
        if (client.world == null || client.player == null) {
            captureError = "Join a world to use Camera";
            return;
        }
        if (CAPTURE_PENDING.get()) return;
        if (framesUntilCapture-- > 0) return;
        framesUntilCapture = CAPTURE_INTERVAL_FRAMES;

        if (!CAPTURE_PENDING.compareAndSet(false, true)) return;
        try {
            ScreenshotRecorder.takeScreenshot(client.getFramebuffer(), DOWNSCALE_FACTOR, image ->
                    client.execute(() -> uploadFrame(client, image)));
        } catch (Throwable exception) {
            captureError = "Camera capture failed: " + exception.getClass().getSimpleName();
            CAPTURE_PENDING.set(false);
        }
    }

    private static void uploadFrame(MinecraftClient client, NativeImage source) {
        try {
            if (!active || source == null) return;
            int width = source.getWidth();
            int height = source.getHeight();
            if (width <= 0 || height <= 0) return;

            if (texture == null || textureWidth != width || textureHeight != height) {
                if (texture != null) {
                    client.getTextureManager().destroyTexture(TEXTURE_ID);
                    texture.close();
                }
                texture = new NativeImageBackedTexture("Minecraft Phone Camera Preview",
                        width, height, false);
                textureWidth = width;
                textureHeight = height;
                client.getTextureManager().registerTexture(TEXTURE_ID, texture);
            }

            NativeImage destination = texture.getImage();
            if (destination == null) return;
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    destination.setColorArgb(x, y, source.getColorArgb(x, y));
                }
            }
            texture.upload();
            lastFrameAtMillis = System.currentTimeMillis();
            captureError = null;
            ready = true;
        } finally {
            if (source != null) source.close();
            CAPTURE_PENDING.set(false);
        }
    }

    public static void draw(DrawContext context, int x, int y, int width, int height) {
        context.fill(x, y, x + width, y + height, 0xFF05070D);
        NativeImageBackedTexture current = texture;
        if (!ready || current == null || textureWidth <= 0 || textureHeight <= 0) {
            String message = captureError == null ? "Waiting for Minecraft's live view..." : captureError;
            context.drawCenteredTextWithShadow(
                    MinecraftClient.getInstance().textRenderer,
                    message,
                    x + width / 2, y + height / 2, 0xFFFFFFFF
            );
            return;
        }

        // Fill the portrait camera preview and crop the sides of the landscape
        // game frame. Contain/letterbox made the preview look like a tiny thumbnail.
        float scale = Math.max((float) width / textureWidth, (float) height / textureHeight);
        int drawWidth = Math.max(1, (int) Math.ceil(textureWidth * scale));
        int drawHeight = Math.max(1, (int) Math.ceil(textureHeight * scale));
        int drawX = x + (width - drawWidth) / 2;
        int drawY = y + (height - drawHeight) / 2;
        context.enableScissor(x, y, x + width, y + height);
        try {
            context.drawTexture(RenderPipelines.GUI_TEXTURED, TEXTURE_ID,
                    drawX, drawY, 0.0F, 0.0F, drawWidth, drawHeight,
                    textureWidth, textureHeight);
        } finally {
            context.disableScissor();
        }

        // A small live indicator makes it clear this is the in-game camera feed.
        context.fill(x + 7, y + 7, x + 39, y + 21, 0xAA111827);
        context.drawTextWithShadow(MinecraftClient.getInstance().textRenderer,
                "LIVE", x + 12, y + 10, 0xFFFF6B72);
    }
}
