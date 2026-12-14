package org.cef.browser;

import org.cef.CefBrowserSettings;
import org.cef.CefClient;
import org.cef.handler.CefScreenInfo;

import java.awt.Component;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.nio.ByteBuffer;

/**
 * Windowless CEF browser surface used inside the Minecraft phone.
 * The browser's CSS viewport is phone-sized; a 2x device scale keeps its
 * rendered texture crisp while retaining mobile website breakpoints.
 */
public final class PhoneHeadlessBrowser extends CefBrowserOsr {
    private static final double DEVICE_SCALE_FACTOR = 2.0;

    private final int viewWidth;
    private final int viewHeight;
    private final FrameSink frameSink;
    private final Object paintLock = new Object();

    private Rectangle popupBounds = new Rectangle();
    private boolean popupVisible;
    private byte[] mainFrame;
    private int mainFrameWidth;
    private int mainFrameHeight;

    public PhoneHeadlessBrowser(CefClient client, String url, int width, int height, FrameSink sink) {
        super(client, url, false, CefRequestContext.getGlobalContext(), new CefBrowserSettings());
        this.viewWidth = width;
        this.viewHeight = height;
        this.frameSink = sink;
    }

    @Override
    public Rectangle getViewRect(CefBrowser browser) {
        return new Rectangle(0, 0, viewWidth, viewHeight);
    }

    @Override
    public boolean getScreenInfo(CefBrowser browser, CefScreenInfo screenInfo) {
        Rectangle bounds = new Rectangle(0, 0, viewWidth, viewHeight);
        screenInfo.Set(DEVICE_SCALE_FACTOR, 24, 24, false, bounds, bounds);
        return true;
    }

    @Override
    public void onPopupShow(CefBrowser browser, boolean show) {
        synchronized (paintLock) {
            popupVisible = show;
        }
    }

    @Override
    public void onPopupSize(CefBrowser browser, Rectangle rect) {
        synchronized (paintLock) {
            popupBounds = rect == null ? new Rectangle() : new Rectangle(rect);
        }
    }

    @Override
    public void onPaint(CefBrowser browser, boolean popup, Rectangle[] dirtyRects,
                        ByteBuffer buffer, int width, int height) {
        if (frameSink == null || buffer == null || width <= 0 || height <= 0) return;

        ByteBuffer copy = buffer.duplicate();
        copy.position(0);
        byte[] pixels = new byte[width * height * 4];
        int count = Math.min(copy.remaining(), pixels.length);
        copy.get(pixels, 0, count);

        synchronized (paintLock) {
            if (!popup) {
                mainFrame = pixels;
                mainFrameWidth = width;
                mainFrameHeight = height;
                frameSink.onFrame(pixels.clone(), width, height);
                return;
            }

            // OSR popups (select menus and browser-owned overlays) are painted
            // separately by CEF. Composite them into the phone's main texture.
            if (!popupVisible || mainFrame == null || mainFrameWidth <= 0 || mainFrameHeight <= 0) return;
            byte[] composite = mainFrame.clone();
            int scale = (int) Math.round(DEVICE_SCALE_FACTOR);
            int left = popupBounds.x * scale;
            int top = popupBounds.y * scale;

            for (int py = 0; py < height; py++) {
                int targetY = top + py;
                if (targetY < 0 || targetY >= mainFrameHeight) continue;
                for (int px = 0; px < width; px++) {
                    int targetX = left + px;
                    if (targetX < 0 || targetX >= mainFrameWidth) continue;

                    int sourceOffset = (py * width + px) * 4;
                    int targetOffset = (targetY * mainFrameWidth + targetX) * 4;
                    int alpha = pixels[sourceOffset + 3] & 0xFF;
                    if (alpha == 0) continue;
                    int inverseAlpha = 255 - alpha;

                    for (int channel = 0; channel < 3; channel++) {
                        int foreground = pixels[sourceOffset + channel] & 0xFF;
                        int background = composite[targetOffset + channel] & 0xFF;
                        composite[targetOffset + channel] =
                                (byte) ((foreground * alpha + background * inverseAlpha) / 255);
                    }
                    composite[targetOffset + 3] = (byte) 0xFF;
                }
            }
            frameSink.onFrame(composite, mainFrameWidth, mainFrameHeight);
        }
    }

    private Component eventSource() {
        return getUIComponent();
    }

    public void moveMouse(int x, int y) {
        long now = System.currentTimeMillis();
        sendMouseEvent(new MouseEvent(eventSource(), MouseEvent.MOUSE_MOVED,
                now, 0, x, y, 0, false));
    }

    public void pressMouse(int x, int y, int button) {
        long now = System.currentTimeMillis();
        int awtButton = toAwtButton(button);
        int mask = toButtonMask(button);
        sendMouseEvent(new MouseEvent(eventSource(), MouseEvent.MOUSE_PRESSED,
                now, mask, x, y, 1, false, awtButton));
    }

    public void releaseMouse(int x, int y, int button) {
        long now = System.currentTimeMillis();
        sendMouseEvent(new MouseEvent(eventSource(), MouseEvent.MOUSE_RELEASED,
                now, 0, x, y, 1, false, toAwtButton(button)));
    }

    public void dragMouse(int x, int y, int button) {
        long now = System.currentTimeMillis();
        sendMouseEvent(new MouseEvent(eventSource(), MouseEvent.MOUSE_DRAGGED,
                now, toButtonMask(button), x, y, 0, false));
    }

    public void scrollMouse(int x, int y, double amount) {
        long now = System.currentTimeMillis();
        int rotation = (int) Math.round(-amount * 3.0);
        if (rotation == 0 && amount != 0.0) {
            rotation = amount > 0.0 ? -1 : 1;
        }
        sendMouseWheelEvent(new MouseWheelEvent(eventSource(), MouseEvent.MOUSE_WHEEL,
                now, 0, x, y, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, rotation));
    }

    public void pressKey(int awtKeyCode, int scanCode, char typedCharacter) {
        Component source = eventSource();
        long now = System.currentTimeMillis();
        sendKeyEvent(new KeyEvent(source, KeyEvent.KEY_PRESSED, now, 0,
                awtKeyCode, KeyEvent.CHAR_UNDEFINED));
        if (typedCharacter != KeyEvent.CHAR_UNDEFINED) {
            sendKeyEvent(new KeyEvent(source, KeyEvent.KEY_TYPED, now, 0,
                    KeyEvent.VK_UNDEFINED, typedCharacter));
        }
        sendKeyEvent(new KeyEvent(source, KeyEvent.KEY_RELEASED, now, 0,
                awtKeyCode, KeyEvent.CHAR_UNDEFINED));
    }

    public void typeCodePoint(int codePoint) {
        if (!Character.isValidCodePoint(codePoint)) return;
        for (char value : Character.toChars(codePoint)) {
            sendKeyEvent(new KeyEvent(eventSource(), KeyEvent.KEY_TYPED,
                    System.currentTimeMillis(), 0, KeyEvent.VK_UNDEFINED, value));
        }
    }

    private static int toAwtButton(int button) {
        return switch (button) {
            case 1 -> MouseEvent.BUTTON3;
            case 2 -> MouseEvent.BUTTON2;
            default -> MouseEvent.BUTTON1;
        };
    }

    private static int toButtonMask(int button) {
        return switch (button) {
            case 1 -> InputEvent.BUTTON3_DOWN_MASK;
            case 2 -> InputEvent.BUTTON2_DOWN_MASK;
            default -> InputEvent.BUTTON1_DOWN_MASK;
        };
    }

    @FunctionalInterface
    public interface FrameSink {
        void onFrame(byte[] bgra, int width, int height);
    }
}
