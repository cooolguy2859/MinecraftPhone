package org.cef.browser;

import org.cef.CefBrowserSettings;
import org.cef.CefClient;
import org.cef.handler.CefScreenInfo;

import java.awt.Component;
import java.awt.EventQueue;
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

    /**
     * JCEF's OSR component installs AWT listeners which forward events into
     * Chromium. Dispatch through those listeners on the AWT event thread instead
     * of calling the protected JNI send methods from Minecraft's render thread.
     */
    private void dispatchOnAwtThread(Runnable action) {
        if (EventQueue.isDispatchThread()) {
            action.run();
        } else {
            EventQueue.invokeLater(action);
        }
    }

    private void dispatchMouseEvent(int id, int x, int y, int modifiers,
                                    int clickCount, int button) {
        Component source = eventSource();
        if (source == null) return;

        dispatchOnAwtThread(() -> {
            MouseEvent event = new MouseEvent(source, id, System.currentTimeMillis(),
                    modifiers, x, y, clickCount, false, button);
            source.dispatchEvent(event);
        });
    }

    public void moveMouse(int x, int y) {
        dispatchMouseEvent(MouseEvent.MOUSE_MOVED, x, y, 0, 0, MouseEvent.NOBUTTON);
    }

    public void pressMouse(int x, int y, int button) {
        int awtButton = toAwtButton(button);
        dispatchMouseEvent(MouseEvent.MOUSE_PRESSED, x, y,
                toButtonMask(button), 1, awtButton);
    }

    public void releaseMouse(int x, int y, int button) {
        Component source = eventSource();
        if (source == null) return;

        int awtButton = toAwtButton(button);
        dispatchOnAwtThread(() -> {
            long now = System.currentTimeMillis();
            source.dispatchEvent(new MouseEvent(source, MouseEvent.MOUSE_RELEASED,
                    now, 0, x, y, 1, false, awtButton));
            // Synthetic AWT press/release dispatch does not automatically emit
            // MOUSE_CLICKED. JCEF's OSR listener expects the same sequence as a
            // real click, so explicitly forward the clicked event as well.
            source.dispatchEvent(new MouseEvent(source, MouseEvent.MOUSE_CLICKED,
                    now, 0, x, y, 1, false, awtButton));
        });
    }

    public void dragMouse(int x, int y, int button) {
        dispatchMouseEvent(MouseEvent.MOUSE_DRAGGED, x, y,
                toButtonMask(button), 0, MouseEvent.NOBUTTON);
    }

    public void scrollMouse(int x, int y, double amount) {
        Component source = eventSource();
        if (source == null || amount == 0.0) return;

        dispatchOnAwtThread(() -> {
            int rotation = (int) Math.round(-amount * 3.0);
            if (rotation == 0) rotation = amount > 0.0 ? -1 : 1;
            MouseWheelEvent event = new MouseWheelEvent(source, MouseEvent.MOUSE_WHEEL,
                    System.currentTimeMillis(), 0, x, y, 0, false,
                    MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, rotation);
            source.dispatchEvent(event);
        });
    }

    public void pressKey(int awtKeyCode, int scanCode, char typedCharacter) {
        Component source = eventSource();
        if (source == null) return;

        dispatchOnAwtThread(() -> {
            long now = System.currentTimeMillis();
            source.dispatchEvent(new KeyEvent(source, KeyEvent.KEY_PRESSED, now, 0,
                    awtKeyCode, KeyEvent.CHAR_UNDEFINED));
            if (typedCharacter != KeyEvent.CHAR_UNDEFINED) {
                source.dispatchEvent(new KeyEvent(source, KeyEvent.KEY_TYPED, now, 0,
                        KeyEvent.VK_UNDEFINED, typedCharacter));
            }
            source.dispatchEvent(new KeyEvent(source, KeyEvent.KEY_RELEASED, now, 0,
                    awtKeyCode, KeyEvent.CHAR_UNDEFINED));
        });
    }

    public void typeCodePoint(int codePoint) {
        if (!Character.isValidCodePoint(codePoint)) return;
        Component source = eventSource();
        if (source == null) return;

        dispatchOnAwtThread(() -> {
            long now = System.currentTimeMillis();
            for (char value : Character.toChars(codePoint)) {
                source.dispatchEvent(new KeyEvent(source, KeyEvent.KEY_TYPED, now, 0,
                        KeyEvent.VK_UNDEFINED, value));
            }
        });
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
