package dev.mcgee.minecraftphone;

import me.friwi.jcefmaven.CefAppBuilder;
import me.friwi.jcefmaven.MavenCefAppHandlerAdapter;
import net.minecraft.client.MinecraftClient;
import org.cef.CefApp;
import org.cef.CefClient;
import org.cef.CefSettings;
import org.cef.browser.PhoneHeadlessBrowser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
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
    // CSS viewport dimensions; rendered at 2x by PhoneHeadlessBrowser.
    public static final int VIEW_WIDTH = 360;
    public static final int VIEW_HEIGHT = 588;

    private static final String MOBILE_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/152.0.0.0 Mobile Safari/537.36";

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
        BrowserSession session = SESSIONS.get("call");
        if (session == null) return;

        // Drive the in-room Jitsi controls from the phone's own permission buttons.
        // The browser still uses its real media-permission policy; this only clicks
        // the corresponding conference controls after the user opts in.
        String script = """
                (() => {
                  const buttons = [...document.querySelectorAll('button,[role="button"]')];
                  const label = e => ((e.getAttribute('aria-label') || '') + ' '
                    + (e.getAttribute('data-testid') || '') + ' '
                    + (e.innerText || '')).toLowerCase().replace(/\\s+/g, ' ').trim();
                  const mic = buttons.find(e => /microphone|\\bunmute\\b|\\bmute\\b/.test(label(e)));
                  if (mic) {
                    const state = label(mic);
                    const isMuted = /unmute/.test(state);
                    if (isMuted !== %s) mic.click();
                  }
                  const cam = buttons.find(e => /camera|video/.test(label(e)));
                  if (cam) {
                    const state = label(cam);
                    const isCameraOn = /stop camera|turn off camera|camera on/.test(state);
                    const isCameraOff = /start camera|turn on camera|camera off/.test(state);
                    if (%s && isCameraOff) cam.click();
                    if (!%s && isCameraOn) cam.click();
                  }
                })();
                """.formatted(Boolean.toString(!microphone), Boolean.toString(camera), Boolean.toString(camera));
        session.browser().executeJavaScript(script, "https://meet.jit.si/", 0);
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
                builder.addJcefArgs(
                        "--disable-gpu",
                        "--off-screen-rendering-enabled",
                        "--autoplay-policy=no-user-gesture-required",
                        "--user-agent=" + MOBILE_USER_AGENT,
                        "--touch-events=enabled"
                );
                builder.setAppHandler(new MavenCefAppHandlerAdapter() {
                    @Override
                    public void stateHasChanged(CefApp.CefAppState state) {
                        // Minecraft owns process lifetime; do not terminate it from CEF callbacks.
                    }
                });

                status = "Starting browser engine";
                CefApp app = builder.build();
                CefClient client = app.createClient();
                client.addLoadHandler(new org.cef.handler.CefLoadHandlerAdapter() {
                    @Override
                    public void onLoadEnd(org.cef.browser.CefBrowser browser,
                                          org.cef.browser.CefFrame frame,
                                          int httpStatusCode) {
                        if (!frame.isMain()) return;
                        String script = """
                                (() => {
                                  try {
                                    let meta = document.querySelector('meta[name="viewport"]');
                                    if (!meta) {
                                      meta = document.createElement('meta');
                                      meta.name = 'viewport';
                                      document.head.appendChild(meta);
                                    }
                                    meta.content = 'width=device-width, initial-scale=1, maximum-scale=1, viewport-fit=cover';
                                    document.documentElement.style.width = '100%';
                                    document.documentElement.style.maxWidth = '100vw';
                                    document.documentElement.style.overflowX = 'hidden';
                                    if (document.body) {
                                      document.body.style.width = '100%';
                                      document.body.style.maxWidth = '100vw';
                                      document.body.style.overflowX = 'hidden';
                                    }
                                    if (location.hostname.endsWith('jit.si')) {
                                      const style = document.createElement('style');
                                      style.textContent = [
                                        '.chrome-extension-banner',
                                        '.chrome-extension-banner__container',
                                        '.chrome-extension-banner__button-container',
                                        '.chrome-extension-banner__checkbox-container',
                                        '[data-testid="chrome-extension-banner"]'
                                      ].join(',') + '{display:none!important;visibility:hidden!important;pointer-events:none!important}';
                                      (document.head || document.documentElement).appendChild(style);
                                      const hideBanner = () => document.querySelectorAll(
                                        '.chrome-extension-banner,[data-testid="chrome-extension-banner"]'
                                      ).forEach(node => node.remove());
                                      hideBanner();
                                      new MutationObserver(hideBanner).observe(document.documentElement,
                                        {childList:true,subtree:true});
                                      try {
                                        localStorage.setItem('hide_chrome_extension_banner', 'true');
                                      } catch (ignored) {}
                                    }
                                  } catch (ignored) {}
                                })();
                                """;
                        browser.executeJavaScript(script, frame.getURL(), 0);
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
                    : "youtube".equals(app) ? "https://m.youtube.com/"
                    : "https://meet.jit.si/" + (callRoom == null ? "MinecraftPhoneCall" : callRoom)
                    + "#config.prejoinConfig.enabled=false"
                    + "&config.deeplinking.disabled=true"
                    + "&config.disableInviteFunctions=true"
                    + "&config.disableThirdPartyRequests=true"
                    + "&config.enableWelcomePage=false"
                    + "&config.startWithAudioMuted=true"
                    + "&config.startWithVideoMuted=true"
                    + "&interfaceConfig.SHOW_CHROME_EXTENSION_BANNER=false"
                    + "&config.toolbarButtons=%5B%22microphone%22%2C%22camera%22%2C%22hangup%22%2C%22chat%22%5D";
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
