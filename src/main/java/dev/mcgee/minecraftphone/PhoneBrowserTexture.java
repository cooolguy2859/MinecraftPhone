package dev.mcgee.minecraftphone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

/**
 * Transfers Chromium's BGRA frames to a Minecraft dynamic texture.
 * The actual frame dimensions are tracked independently from the CSS viewport
 * because high-density OSR rendering produces more pixels than CSS points.
 */
public final class PhoneBrowserTexture {
    private final Identifier id;
    private final Object frameLock = new Object();

    private byte[] pendingFrame;
    private int frameWidth;
    private int frameHeight;
    private volatile int textureWidth;
    private volatile int textureHeight;
    private boolean dirty;
    private NativeImageBackedTexture texture;

    public PhoneBrowserTexture(String name) {
        this.id = Identifier.of("minecraftphone", "browser_" + name);
    }

    public Identifier id() {
        return id;
    }

    public boolean hasTexture() {
        return texture != null;
    }

    public int width() {
        return textureWidth;
    }

    public int height() {
        return textureHeight;
    }

    public void pushFrame(byte[] bgra, int width, int height) {
        if (bgra == null || width <= 0 || height <= 0
                || (long) bgra.length < (long) width * height * 4L) return;
        synchronized (frameLock) {
            pendingFrame = bgra.clone();
            frameWidth = width;
            frameHeight = height;
            dirty = true;
        }
    }

    public void uploadIfDirty(MinecraftClient client) {
        byte[] frame;
        int width;
        int height;

        synchronized (frameLock) {
            if (!dirty || pendingFrame == null) return;
            frame = pendingFrame;
            width = frameWidth;
            height = frameHeight;
            dirty = false;
        }

        if (texture == null || texture.getImage() == null
                || texture.getImage().getWidth() != width
                || texture.getImage().getHeight() != height) {
            if (texture != null) {
                client.getTextureManager().destroyTexture(id);
                texture.close();
            }
            texture = new NativeImageBackedTexture("Minecraft Phone Browser", width, height, false);
            client.getTextureManager().registerTexture(id, texture);
        }

        NativeImage image = texture.getImage();
        if (image == null) return;

        int pixels = width * height;
        for (int index = 0; index < pixels; index++) {
            int offset = index * 4;
            int blue = frame[offset] & 0xFF;
            int green = frame[offset + 1] & 0xFF;
            int red = frame[offset + 2] & 0xFF;
            int alpha = frame[offset + 3] & 0xFF;
            int argb = (alpha << 24) | (red << 16) | (green << 8) | blue;
            image.setColorArgb(index % width, index / width, argb);
        }
        textureWidth = width;
        textureHeight = height;
        texture.upload();
    }
}
