package org.cef.browser;

import org.cef.CefBrowserSettings;
import org.cef.CefClient;

import java.awt.Component;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.Rectangle;
import java.nio.ByteBuffer;

/**
 * Off-screen CEF browser used as the web surface in the Minecraft Phone.
 *
 * This class is intentionally in org.cef.browser so it can extend JCEF's
 * package-private OSR implementation and forward real input events.
 */
public final class PhoneHeadlessBrowser extends CefBrowserOsr {
    private final int viewWidth;
    private final int viewHeight;
    private final FrameSink frameSink;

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
    public void onPaint(CefBrowser browser, boolean popup, Rectangle[] dirtyRects,
                        ByteBuffer buffer, int width, int height) {
        if (!popup && frameSink != null && buffer != null && width > 0 && height > 0) {
            ByteBuffer copy = buffer.duplicate();
            copy.position(0);
            byte[] pixels = new byte[width * height * 4];
            int count = Math.min(copy.remaining(), pixels.length);
            copy.get(pixels, 0, count);
            frameSink.onFrame(pixels, width, height);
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
