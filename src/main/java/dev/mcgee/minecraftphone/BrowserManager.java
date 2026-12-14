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
import java.util.HashMap;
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
    // Jitsi's call UI needs a slightly wider CSS viewport because its in-call
    // controls and participant tiles are laid out differently from social feeds.
    public static final int CALL_VIEW_WIDTH = 336;
    public static final int CALL_VIEW_HEIGHT = 396;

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
    private static volatile String callMode = "facetime";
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
        return startCall(room, "facetime");
    }

    public static synchronized String startCall(String room, String mode) {
        callRoom = room;
        callMode = "voice".equalsIgnoreCase(mode) ? "voice" : "facetime";
        if ("voice".equals(callMode)) {
            callCameraAllowed = false;
        }
        REQUESTED.add("call");
        ensureStarted();
        createRequestedSessions();
        return "https://meet.jit.si/" + room;
    }

    /** Stores the user's explicit choices before a call browser is created. */
    public static void setCallPermissions(boolean microphone, boolean camera) {
        callMicAllowed = microphone;
        callCameraAllowed = camera;
    }

    /**
     * Grants or blocks microphone/camera only for the Jitsi origin. This runs from
     * CefLifeSpanHandler.onAfterCreated, which is the CEF browser UI thread required
     * by CefRequestContext.setPreference. No global media permission switch is used.
     */
    private static void applyCallMediaPermissions(org.cef.browser.CefRequestContext requestContext) {
        applySiteMediaPermission(requestContext, "media_stream_mic", callMicAllowed);
        applySiteMediaPermission(requestContext, "media_stream_camera", callCameraAllowed);
    }

    private static void applySiteMediaPermission(
            org.cef.browser.CefRequestContext requestContext,
            String preferenceSuffix,
            boolean allowed
    ) {
        String preferenceName = "profile.content_settings.exceptions." + preferenceSuffix;
        if (!requestContext.canSetPreference(preferenceName)) {
            LOGGER.warn("CEF cannot update the {} permission preference", preferenceSuffix);
            return;
        }

        Map<String, Object> entries = new HashMap<>();
        Object existing = requestContext.getPreference(preferenceName);
        if (existing instanceof Map<?, ?> current) {
            for (Map.Entry<?, ?> entry : current.entrySet()) {
                if (entry.getKey() instanceof String key) {
                    entries.put(key, entry.getValue());
                }
            }
        }

        // Chromium stores per-origin permission exceptions under the exact origin
        // pattern. Do not change the defaults or permissions for any other website.
        long windowsEpochMicros = (System.currentTimeMillis() + 11_644_473_600_000L) * 1_000L;
        Map<String, Object> permission = new HashMap<>();
        permission.put("setting", allowed ? 1 : 2); // 1 = allow, 2 = block
        permission.put("last_modified", Long.toString(windowsEpochMicros));
        permission.put("last_used", Long.toString(windowsEpochMicros));
        entries.put("https://meet.jit.si:443,*", permission);

        String error = requestContext.setPreference(preferenceName, entries);
        if (error != null) {
            LOGGER.warn("Could not set Jitsi {} permission: {}", preferenceSuffix, error);
        } else {
            LOGGER.info("Jitsi {} permission {}", preferenceSuffix, allowed ? "allowed" : "blocked");
        }
    }

    public static void stopCall() {
        callMicAllowed = false;
        callCameraAllowed = false;
        callMode = "facetime";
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

    public static int viewWidth(String app) {
        return "call".equals(app) ? CALL_VIEW_WIDTH : VIEW_WIDTH;
    }

    public static int viewHeight(String app) {
        return "call".equals(app) ? CALL_VIEW_HEIGHT : VIEW_HEIGHT;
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
                        "--enable-media-stream",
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
                client.addLifeSpanHandler(new org.cef.handler.CefLifeSpanHandlerAdapter() {
                    @Override
                    public boolean onBeforePopup(org.cef.browser.CefBrowser browser,
                                                 org.cef.browser.CefFrame frame,
                                                 String targetUrl,
                                                 String targetFrameName) {
                        // Do not let website links spawn a desktop window. Reuse the
                        // phone's current embedded tab for normal HTTP(S) destinations.
                        if (targetUrl != null
                                && (targetUrl.startsWith("https://") || targetUrl.startsWith("http://"))) {
                            String currentUrl = browser.getURL();
                            boolean insideCall = currentUrl != null
                                    && currentUrl.startsWith("https://meet.jit.si/");
                            boolean sameMeetingOrigin = targetUrl.startsWith("https://meet.jit.si/");
                            // A call must never be replaced by an external sign-in, ad,
                            // or desktop hand-off page. Keep call popups on the meeting
                            // origin only; regular social/video tabs reuse their own tab.
                            if (!insideCall || sameMeetingOrigin) {
                                BROWSER_THREAD.execute(() -> {
                                    try {
                                        browser.loadURL(targetUrl);
                                    } catch (Throwable throwable) {
                                        LOGGER.warn("Could not route a popup link into the phone tab", throwable);
                                    }
                                });
                            } else {
                                LOGGER.debug("Blocked external popup during an in-phone call: {}", targetUrl);
                            }
                        }
                        return true;
                    }

                    @Override
                    public void onAfterCreated(org.cef.browser.CefBrowser browser) {
                        String url = browser.getURL();
                        if (url != null && url.startsWith("https://meet.jit.si/")) {
                            applyCallMediaPermissions(browser.getRequestContext());
                        }
                    }
                });

                client.addLoadHandler(new org.cef.handler.CefLoadHandlerAdapter() {
                    @Override
                    public void onLoadEnd(org.cef.browser.CefBrowser browser,
                                          org.cef.browser.CefFrame frame,
                                          int httpStatusCode) {
                        if (!frame.isMain()) return;
                        String script = """
                                (() => {
                                  try {
                                    const root = document.documentElement;
                                    let meta = document.querySelector('meta[name="viewport"]');
                                    if (!meta) {
                                      meta = document.createElement('meta');
                                      meta.name = 'viewport';
                                      document.head.appendChild(meta);
                                    }
                                    meta.content = 'width=device-width, initial-scale=1, maximum-scale=1, viewport-fit=cover';
                                    root.style.setProperty('width', '100%', 'important');
                                    root.style.setProperty('min-width', '0', 'important');
                                    root.style.setProperty('max-width', '100vw', 'important');
                                    root.style.setProperty('overflow-x', 'hidden', 'important');
                                    if (document.body) {
                                      document.body.style.setProperty('width', '100%', 'important');
                                      document.body.style.setProperty('min-width', '0', 'important');
                                      document.body.style.setProperty('max-width', '100vw', 'important');
                                      document.body.style.setProperty('overflow-x', 'hidden', 'important');
                                      document.body.style.setProperty('margin', '0', 'important');
                                    }

                                    const host = location.hostname.toLowerCase();
                                    const style = document.createElement('style');
                                    style.id = 'minecraftphone-screen-fit';
                                    style.textContent = [
                                      'html,body{width:100%!important;min-width:0!important;max-width:100vw!important;overflow-x:hidden!important}',
                                      '*,*::before,*::after{box-sizing:border-box!important}',
                                      'img,video,canvas,iframe{max-width:100%!important}',
                                      '[role="dialog"],dialog,[aria-modal="true"]{width:calc(100vw - 18px)!important;max-width:calc(100vw - 18px)!important;min-width:0!important;max-height:calc(100vh - 18px)!important;overflow:auto!important;box-sizing:border-box!important}',
                                      'ytm-app,ytm-browse,ytm-watch,ytm-search,ytm-pivot-bar-renderer,ytm-single-column-browse-results-renderer,ytm-item-section-renderer,ytm-message-renderer,ytd-app,#page-manager,#content{width:100%!important;min-width:0!important;max-width:100vw!important}',
                                      'tp-yt-paper-dialog,yt-dialog,ytd-popup-container,ytm-popup-container,ytm-dialog{width:calc(100vw - 20px)!important;max-width:calc(100vw - 20px)!important;min-width:0!important;max-height:calc(100vh - 20px)!important;overflow:auto!important;margin-left:auto!important;margin-right:auto!important}',
                                      '[class*="DivLoginContainer"],[class*="DivLoginModal"],[class*="DivModalContainer"],[class*="DivModalContent"],[class*="TUXModal"],[class*="LoginModal"],[class*="login-modal"],[data-e2e="modal"]{width:calc(100vw - 20px)!important;max-width:calc(100vw - 20px)!important;min-width:0!important;max-height:calc(100vh - 20px)!important;overflow:auto!important;box-sizing:border-box!important}',
                                      'video{object-fit:contain;max-height:100%!important}'
                                    ].join('');
                                    (document.head || root).appendChild(style);

                                    if (host.endsWith('jit.si')) {
                                      const promoSelectors = [
                                        '.chrome-extension-banner',
                                        '.chrome-extension-banner__container',
                                        '.chrome-extension-banner__button-container',
                                        '.chrome-extension-banner__checkbox-container',
                                        '[data-testid="chrome-extension-banner"]'
                                      ];
                                      const hideJitsiPromo = () => {
                                        document.querySelectorAll(promoSelectors.join(',')).forEach(node => node.remove());

                                        // The extension upsell has changed its class names
                                        // several times. Match its visible copy as a fallback
                                        // and remove only the small matching modal/container.
                                        document.querySelectorAll('body *').forEach(node => {
                                          if (node.children.length > 8) return;
                                          const content = (node.innerText || node.textContent || '')
                                            .replace(/\\s+/g, ' ').trim().toLowerCase();
                                          if (content.length > 0 && content.length < 700
                                              && ((content.includes('365 integration')
                                                && content.includes('extension'))
                                                || content.includes('install chrome extension')
                                                || content.includes('install the extension'))) {
                                            const overlay = node.closest(
                                              '[role="dialog"],[aria-modal="true"],[class*="Dialog"],[class*="dialog"],[class*="modal"],[class*="Modal"],[class*="banner"],[class*="Banner"]'
                                            ) || node;
                                            overlay.remove();
                                          }
                                        });
                                      };
                                      hideJitsiPromo();
                                      new MutationObserver(hideJitsiPromo).observe(root,
                                        {childList:true,subtree:true,characterData:true});
                                      try {
                                        localStorage.setItem('hide_chrome_extension_banner', 'true');
                                      } catch (ignored) {}
                                    }
                                  } catch (error) {
                                    console.warn('MinecraftPhone responsive page setup failed', error);
                                  }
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

    private static String createCallUrl() {
        String room = callRoom == null ? "MinecraftPhoneCall" : callRoom;
        boolean voiceOnly = "voice".equals(callMode);
        boolean startMuted = !callMicAllowed;
        boolean startVideoMuted = voiceOnly || !callCameraAllowed;
        String toolbar = voiceOnly
                ? "%5B%22microphone%22%2C%22hangup%22%2C%22chat%22%5D"
                : "%5B%22microphone%22%2C%22camera%22%2C%22hangup%22%2C%22chat%22%5D";

        return "https://meet.jit.si/" + room
                + "#config.prejoinConfig.enabled=false"
                + "&config.deeplinking.disabled=true"
                + "&config.disableInviteFunctions=true"
                + "&config.enableWelcomePage=false"
                + "&config.startWithAudioMuted=" + startMuted
                + "&config.startWithVideoMuted=" + startVideoMuted
                + "&config.disablePermissionPromptDialog=true"
                + "&config.disablePermissionGuidanceDialog=true"
                + "&interfaceConfig.SHOW_CHROME_EXTENSION_BANNER=false"
                + "&interfaceConfig.TOOLBAR_BUTTONS=" + toolbar;
    }

    private static void createRequestedSessions() {
        CefClient client = cefClient;
        if (client == null || REQUESTED.isEmpty()) return;

        for (String app : REQUESTED) {
            if (!isSupportedApp(app) || SESSIONS.containsKey(app)) continue;
            String url = "tiktok".equals(app) ? "https://www.tiktok.com/foryou"
                    : "youtube".equals(app) ? "https://m.youtube.com/"
                    : createCallUrl();
            BROWSER_THREAD.execute(() -> {
                if (SESSIONS.containsKey(app)) return;
                try {
                    PhoneBrowserTexture texture = new PhoneBrowserTexture(app);
                    PhoneHeadlessBrowser browser = new PhoneHeadlessBrowser(
                            client, url, viewWidth(app), viewHeight(app), texture::pushFrame);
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
