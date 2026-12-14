package dev.mcgee.minecraftphone;

import me.friwi.jcefmaven.CefAppBuilder;
import me.friwi.jcefmaven.MavenCefAppHandlerAdapter;
import net.minecraft.client.MinecraftClient;
import org.cef.CefApp;
import org.cef.CefClient;
import org.cef.CefSettings;
import org.cef.handler.CefPermissionHandler;
import org.cef.browser.PhoneHeadlessBrowser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Desktop;
import java.io.File;
import java.net.URI;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Starts JCEF once and keeps one persistent browser session for each phone app.
 * Cookies and web storage are stored in .minecraft/minecraftphone/browser-profile.
 */
public final class BrowserManager {
    public static final int VIEW_WIDTH = 480;
    public static final int VIEW_HEIGHT = 900;

    private static final Logger LOGGER = LoggerFactory.getLogger("minecraftphone-browser");
    private static final ExecutorService BROWSER_THREAD = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "MinecraftPhone-Browser");
        thread.setDaemon(true);
        return thread;
    });
    private static final Map<String, BrowserSession> SESSIONS = new ConcurrentHashMap<>();
    private static final Set<String> REQUESTED = ConcurrentHashMap.newKeySet();

    private static volatile CefApp cefApp;
    private static volatile CefClient cefClient;
    private static volatile boolean starting;
    private static volatile boolean failed;
    private static volatile String status = "Browser engine has not started";
    private static volatile int progress = -1;
    private static File gameDirectory;
    private static volatile boolean callMicAllowed;
    private static volatile boolean callCameraAllowed;
    private static volatile String callRoom;

    private BrowserManager() {
    }

    public static void open(String app, File runDirectory) {
        if (!isSupportedApp(app)) return;
        gameDirectory = runDirectory;
        REQUESTED.add(app);
        ensureStarted();
        createRequestedSessions();
        BrowserSession session = SESSIONS.get(app);
        if (session != null) {
            session.browser().setWindowVisibility(true);
            session.browser().setFocus(true);
        }
    }

    public static synchronized String startCall(String room) {
        callRoom = room;
        callMicAllowed = false;
        callCameraAllowed = false;
        REQUESTED.add("call");
        ensureStarted();
        createRequestedSessions();
        return "https://meet.jit.si/" + room;
    }

    public static void setCallPermissions(boolean microphone, boolean camera) {
        callMicAllowed = microphone;
        callCameraAllowed = camera;
    }

    public static void stopCall() {
        callMicAllowed = false;
        callCameraAllowed = false;
        REQUESTED.remove("call");
        BrowserSession session = SESSIONS.remove("call");
        if (session != null) {
            BROWSER_THREAD.execute(() -> {
                try {
                    session.browser().close(true);
                } catch (Throwable throwable) {
                    LOGGER.warn("Could not close the phone call browser", throwable);
                }
            });
        }
        callRoom = null;
    }

    public static BrowserSession getSession(String app) {
        return SESSIONS.get(app);
    }

    public static String getStatus() {
        if (failed) return status;
        if (cefClient == null) {
            if (progress >= 0) return status + " " + progress + "%";
            return status;
        }
        return "Connected to " + (SESSIONS.isEmpty() ? "browser engine" : "website");
    }

    public static boolean isFailed() {
        return failed;
    }

    public static void setVisible(String app, boolean visible) {
        BrowserSession session = SESSIONS.get(app);
        if (session != null) {
            session.browser().setWindowVisibility(visible);
            session.browser().setWindowlessFrameRate(visible ? 24 : 1);
        }
    }

    public static void mouseMove(String app, int x, int y) {
        BrowserSession session = SESSIONS.get(app);
        if (session != null) session.browser().moveMouse(x, y);
    }

    public static void mousePress(String app, int x, int y, int button) {
        BrowserSession session = SESSIONS.get(app);
        if (session != null) session.browser().pressMouse(x, y, button);
    }

    public static void mouseRelease(String app, int x, int y, int button) {
        BrowserSession session = SESSIONS.get(app);
        if (session != null) session.browser().releaseMouse(x, y, button);
    }

    public static void mouseDrag(String app, int x, int y, int button) {
        BrowserSession session = SESSIONS.get(app);
        if (session != null) session.browser().dragMouse(x, y, button);
    }

    public static void mouseScroll(String app, int x, int y, double amount) {
        BrowserSession session = SESSIONS.get(app);
        if (session != null) session.browser().scrollMouse(x, y, amount);
    }

    public static void keyPress(String app, int awtKeyCode, int scanCode) {
        BrowserSession session = SESSIONS.get(app);
        if (session != null) session.browser().pressKey(awtKeyCode, scanCode, java.awt.event.KeyEvent.CHAR_UNDEFINED);
    }

    public static void typeCharacter(String app, int codePoint) {
        BrowserSession session = SESSIONS.get(app);
        if (session != null) session.browser().typeCodePoint(codePoint);
    }

    public static void openExternal(String app) {
        String url = "tiktok".equals(app) ? "https://www.tiktok.com/foryou"
                : "https://www.youtube.com/";
        try {
            if (!Desktop.isDesktopSupported()) {
                throw new UnsupportedOperationException("This system has no default desktop browser handler");
            }
            Desktop.getDesktop().browse(URI.create(url));
        } catch (Exception exception) {
            LOGGER.warn("Could not open {} in the default browser", app, exception);
        }
    }

    public static void navigateBack(String app) {
        BrowserSession session = SESSIONS.get(app);
        if (session != null && session.browser().canGoBack()) session.browser().goBack();
    }

    public static void shutdown() {
        BROWSER_THREAD.execute(() -> {
            for (BrowserSession session : SESSIONS.values()) {
                try {
                    session.browser().close(true);
                } catch (Throwable throwable) {
                    LOGGER.warn("Could not close a phone browser session", throwable);
                }
            }
            SESSIONS.clear();
            try {
                CefClient client = cefClient;
                cefClient = null;
                if (client != null) client.dispose();
                CefApp app = cefApp;
                cefApp = null;
                if (app != null) app.dispose();
            } catch (Throwable throwable) {
                LOGGER.warn("Could not shut down the phone browser engine cleanly", throwable);
            }
        });
    }

    public static void reload(String app) {
        BrowserSession session = SESSIONS.get(app);
        if (session != null) session.browser().reload();
    }

    private static boolean isSupportedApp(String app) {
        return "tiktok".equals(app) || "youtube".equals(app) || "call".equals(app);
    }

    private static synchronized void ensureStarted() {
        if (starting || cefClient != null || failed || gameDirectory == null) return;
        starting = true;
        status = "Downloading browser engine";
        BROWSER_THREAD.execute(() -> {
            try {
                File installDirectory = new File(gameDirectory, "minecraftphone/jcef-engine");
                File profileDirectory = new File(gameDirectory, "minecraftphone/browser-profile");
                File cacheDirectory = new File(profileDirectory, "default");
                if (!installDirectory.mkdirs() && !installDirectory.isDirectory()) {
                    throw new IllegalStateException("Could not create browser engine folder");
                }
                if (!cacheDirectory.mkdirs() && !cacheDirectory.isDirectory()) {
                    throw new IllegalStateException("Could not create browser profile folder");
                }

                CefAppBuilder builder = new CefAppBuilder();
                builder.setInstallDir(installDirectory);
                builder.setProgressHandler((state, percent) -> {
                    if (percent >= 0) {
                        progress = Math.round(percent);
                        status = "Downloading browser engine";
                    } else {
                        status = "Preparing browser engine";
                    }
                });

                CefSettings settings = builder.getCefSettings();
                settings.windowless_rendering_enabled = true;
                settings.root_cache_path = profileDirectory.getAbsolutePath();
                settings.cache_path = cacheDirectory.getAbsolutePath();
                settings.persist_session_cookies = true;
                settings.log_severity = CefSettings.LogSeverity.LOGSEVERITY_ERROR;
                builder.addJcefArgs("--disable-gpu", "--off-screen-rendering-enabled", "--autoplay-policy=no-user-gesture-required");
                builder.setAppHandler(new MavenCefAppHandlerAdapter() {
                    @Override
                    public void stateHasChanged(CefApp.CefAppState state) {
                        // Minecraft owns process lifetime; do not terminate it from CEF callbacks.
                    }
                });

                status = "Starting browser engine";
                CefApp app = builder.build();
                CefClient client = app.createClient();
                client.addPermissionHandler(new CefPermissionHandler() {
                    @Override
                    public boolean onRequestMediaAccessPermission(
                            org.cef.browser.CefBrowser browser,
                            org.cef.browser.CefFrame frame,
                            String requestingUrl,
                            int requestedPermissions,
                            org.cef.callback.CefMediaAccessCallback callback) {
                        if (requestingUrl == null || !requestingUrl.startsWith("https://meet.jit.si/")) {
                            callback.Cancel();
                            return true;
                        }
                        int allowed = 0;
                        if (callMicAllowed) allowed |= 1;
                        if (callCameraAllowed) allowed |= 2;
                        int granted = requestedPermissions & allowed;
                        if (granted == requestedPermissions && granted != 0) callback.Continue(granted);
                        else callback.cancel();
                        return true;
                    }
                });
                cefApp = app;
                cefClient = client;
                progress = 100;
                status = "Browser engine ready";
                LOGGER.info("Minecraft Phone browser engine started: {}", app.getVersion());
                createRequestedSessions();
            } catch (Throwable throwable) {
                failed = true;
                status = "Browser engine failed to start. Check the Minecraft log.";
                LOGGER.error("Could not start the Minecraft Phone browser engine", throwable);
            } finally {
                starting = false;
            }
        });
    }

    private static void createRequestedSessions() {
        CefClient client = cefClient;
        if (client == null || REQUESTED.isEmpty()) return;

        for (String app : REQUESTED) {
            if (!isSupportedApp(app) || SESSIONS.containsKey(app)) continue;
            String url = "tiktok".equals(app) ? "https://www.tiktok.com/foryou"
                    : "youtube".equals(app) ? "https://www.youtube.com/"
                    : "https://meet.jit.si/" + (callRoom == null ? "MinecraftPhoneCall" : callRoom)
                    + "#config.prejoinConfig.enabled=true&config.startWithAudioMuted=true&config.startWithVideoMuted=true";
            BROWSER_THREAD.execute(() -> {
                if (SESSIONS.containsKey(app)) return;
                try {
                    PhoneBrowserTexture texture = new PhoneBrowserTexture(app);
                    PhoneHeadlessBrowser browser = new PhoneHeadlessBrowser(
                            client, url, VIEW_WIDTH, VIEW_HEIGHT, texture::pushFrame);
                    browser.createImmediately();
                    browser.setWindowVisibility(true);
                    browser.setFocus(true);
                    browser.setWindowlessFrameRate(24);
                    SESSIONS.put(app, new BrowserSession(browser, texture));
                    LOGGER.info("Opened Minecraft Phone {} website", app);
                } catch (Throwable throwable) {
                    LOGGER.error("Could not create the {} browser tab", app, throwable);
                    status = "Could not open " + app + ". Check the Minecraft log.";
                    failed = true;
                }
            });
        }
    }

    public record BrowserSession(PhoneHeadlessBrowser browser, PhoneBrowserTexture texture) {
        public void uploadTexture(MinecraftClient client) {
            texture.uploadIfDirty(client);
        }
    }
}
