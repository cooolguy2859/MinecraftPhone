package dev.mcgee.minecraftphone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.EditBoxWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

public final class PhoneScreen extends Screen {
    // The order matches the home-screen layout in the phone design reference.
    // Every icon maps to a page that exists in this mod.
    private static final String[] APPS = {
            "TikTok", "YouTube", "Contacts", "Calls",
            "Messages", "Gallery", "Camera", "Music",
            "Settings", "Games", "Cases", "Notes",
            "Calendar", "Gram"
    };

    private static final int[] APP_COLORS = {
            0xFF111318, 0xFFE62117, 0xFFB87FE6, 0xFF24B86A,
            0xFF20B96B, 0xFFE2A33A, 0xFF71889F, 0xFFB84AA1,
            0xFF737B8B, 0xFF13A5A0, 0xFF7046B8, 0xFFE18B35,
            0xFF2779C8, 0xFFCE4774
    };

    private static final String[] APP_SYMBOLS = {
            "♪", "▶", "●", "☎",
            "•••", "✿", "◎", "♫",
            "⚙", "▰", "◆", "N",
            "31", "G"
    };

    private static final int[] CASE_COLORS = {
            0xFF171923, 0xFF102E48, 0xFF3C1E57,
            0xFF174B39, 0xFF71351D, 0xFFB6A7A0
    };

    private static final int[] WALLPAPERS = {
            0xFF102D5C, 0xFF142D2A, 0xFF3B1B50,
            0xFF4C2331, 0xFF142331
    };

    private static final Map<String, List<String>> MESSAGE_HISTORY = new HashMap<>();

    private static int selectedCase;
    private static int selectedWallpaper;
    private static boolean musicPlaying;
    private static String selectedCallMode = "facetime";
    private static final List<String> selectedCallPlayers = new ArrayList<>();
    private static String activeCallRoom;
    private static boolean callMicAllowed;
    private static boolean callCameraAllowed;

    private String page;
    private final String targetPlayer;
    private EditBoxWidget composer;
    private EditBoxWidget notesBox;
    private EditBoxWidget callRoomBox;

    private int phoneX;
    private int phoneY;
    private int phoneW;
    private int phoneH;
    private int screenX;
    private int screenY;
    private int screenW;
    private int screenH;
    private TetrisGame tetris;

    public PhoneScreen() {
        this("lock", null);
    }

    private PhoneScreen(String page, String targetPlayer) {
        super(Text.literal("Minecraft Phone"));
        this.page = page;
        this.targetPlayer = targetPlayer;
        if ("games".equals(page)) {
            this.tetris = new TetrisGame();
        }
    }

    @Override
    protected void init() {
        calculateLayout();

        if (isBrowserPage()) {
            BrowserManager.open(page, client.runDirectory);
        }
        if ("camera".equals(page)) PhoneCameraPreview.setActive(true);
        if ("active_call".equals(page)) BrowserManager.open("call", client.runDirectory);

        if ("chat".equals(page)) {
            composer = EditBoxWidget.builder()
                    .x(screenX + 10)
                    .y(screenY + screenH - 47)
                    .placeholder(Text.literal("Message..."))
                    .textColor(0xFF202536)
                    .hasBackground(true)
                    .build(textRenderer, screenW - 78, 25, Text.empty());
            composer.setMaxLength(256);
            addDrawableChild(composer);
        }

        if ("notes".equals(page)) {
            notesBox = EditBoxWidget.builder()
                    .x(screenX + 12)
                    .y(screenY + 112)
                    .placeholder(Text.literal("Write a note..."))
                    .textColor(0xFF202536)
                    .hasBackground(true)
                    .build(textRenderer, screenW - 24, 126, Text.empty());
            notesBox.setMaxLength(2000);
            addDrawableChild(notesBox);
        }

        if ("join_call".equals(page)) {
            callRoomBox = EditBoxWidget.builder()
                    .x(screenX + 12)
                    .y(screenY + 112)
                    .placeholder(Text.literal("MinecraftPhone-..."))
                    .textColor(0xFF202536)
                    .hasBackground(true)
                    .build(textRenderer, screenW - 24, 27, Text.empty());
            callRoomBox.setMaxLength(80);
            addDrawableChild(callRoomBox);
        }
    }

    private float layoutScale = 1.0F;
    private float layoutOffsetX;
    private float layoutOffsetY;

    private void calculateLayout() {
        // All app screens are authored against one 280x500 phone canvas.
        // Scale that canvas uniformly so no page is wider or taller than the
        // available Minecraft GUI area.
        phoneW = 280;
        phoneH = 500;
        phoneX = 0;
        phoneY = 0;
        layoutScale = Math.max(0.2F, Math.min(1.0F,
                Math.min((width - 24.0F) / phoneW, (height - 24.0F) / phoneH)));
        layoutOffsetX = (width - phoneW * layoutScale) / 2.0F;
        layoutOffsetY = (height - phoneH * layoutScale) / 2.0F;
        screenX = phoneX + 11;
        screenY = phoneY + 14;
        screenW = phoneW - 22;
        screenH = phoneH - 28;
    }

    private double layoutX(double screenX) {
        return (screenX - layoutOffsetX) / layoutScale;
    }

    private double layoutY(double screenY) {
        return (screenY - layoutOffsetY) / layoutScale;
    }

    @Override
    public void tick() {
        super.tick();
        if ("games".equals(page) && tetris != null) {
            tetris.tick();
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float deltaTicks) {
        calculateLayout();
        context.fill(0, 0, width, height, 0xB9000000);

        context.getMatrices().pushMatrix();
        context.getMatrices().translate(layoutOffsetX, layoutOffsetY);
        context.getMatrices().scale(layoutScale, layoutScale);

        // Layered rounded shell, polished dark bezel, and inset glass.
        drawRoundedRect(context, phoneX - 7, phoneY - 7, phoneW + 14, phoneH + 14, 31, 0x66000000);
        drawRoundedRect(context, phoneX - 3, phoneY - 3, phoneW + 6, phoneH + 6, 29, 0xFF030408);
        drawRoundedRect(context, phoneX, phoneY, phoneW, phoneH, 27, CASE_COLORS[selectedCase]);
        drawRoundedRect(context, phoneX + 3, phoneY + 3, phoneW - 6, phoneH - 6, 24, 0xFF080B12);
        drawRoundedRect(context, screenX, screenY, screenW, screenH, 21, 0xFF080D18);
        context.fill(phoneX + phoneW / 2 - 25, phoneY + 5, phoneX + phoneW / 2 + 25, phoneY + 8, 0xFF303541);
        context.fill(phoneX + phoneW / 2 + 34, phoneY + 4, phoneX + phoneW / 2 + 40, phoneY + 10, 0xFF202C43);

        drawStatusBar(context);
        drawCurrentPage(context, (int) layoutX(mouseX), (int) layoutY(mouseY));

        // The home indicator is always visible like a modern phone.
        context.fill(screenX + screenW / 2 - 28, screenY + screenH - 10,
                screenX + screenW / 2 + 28, screenY + screenH - 7, 0xFFE8EDF7);

        super.render(context, (int) layoutX(mouseX), (int) layoutY(mouseY), deltaTicks);
        context.getMatrices().popMatrix();
    }

    private void drawStatusBar(DrawContext context) {
        String time = PhoneClockSettings.time();
        context.drawTextWithShadow(textRenderer, time, screenX + 13, screenY + 12, 0xFFFFFFFF);
        context.drawTextWithShadow(textRenderer, "5G", screenX + screenW - 54, screenY + 12, 0xFFFFFFFF);
        context.fill(screenX + screenW - 30, screenY + 12,
                screenX + screenW - 13, screenY + 21, 0xFFFFFFFF);
        context.fill(screenX + screenW - 28, screenY + 14,
                screenX + screenW - 16, screenY + 19, 0xFF37C878);
        context.fill(screenX + screenW / 2 - 27, screenY + 5,
                screenX + screenW / 2 + 27, screenY + 17, 0xFF03050A);
    }

    private void drawCurrentPage(DrawContext context, int mouseX, int mouseY) {
        switch (page) {
            case "lock" -> drawLockScreen(context);
            case "home" -> drawHome(context, mouseX, mouseY);
            case "messages" -> drawPlayerPicker(context, "Messages", "Choose someone online to message.");
            case "contacts" -> drawPlayerPicker(context, "Contacts", "Online players on this server.");
            case "calls" -> drawPlayerPicker(context, "Calls", "Choose a player to open the call screen.");
            case "chat" -> drawChat(context);
            case "active_call" -> drawActiveCall(context);
            case "join_call" -> drawJoinCall(context);
            case "gallery" -> drawGallery(context);
            case "camera" -> drawCamera(context);
            case "music" -> drawMusic(context);
            case "settings" -> drawSettings(context);
            case "accounts" -> drawAccounts(context);
            case "cases" -> drawCases(context);
            case "games" -> drawGames(context);
            case "notes" -> drawNotes(context);
            case "calendar" -> drawCalendar(context);
            case "gram" -> drawGram(context);
            case "tiktok", "youtube" -> drawWebApp(context);
            default -> drawHome(context, mouseX, mouseY);
        }

        if (!"lock".equals(page) && !"home".equals(page)) {
            drawBackHeader(context, pageTitle());
        }
    }

    private void drawLockScreen(DrawContext context) {
        int wallpaper = WALLPAPERS[selectedWallpaper];
        context.fill(screenX + 5, screenY + 25, screenX + screenW - 5,
                screenY + screenH - 5, wallpaper);
        String time = PhoneClockSettings.time();
        context.drawCenteredTextWithShadow(textRenderer, time,
                screenX + screenW / 2, screenY + 116, 0xFFFFFFFF);
        context.drawCenteredTextWithShadow(textRenderer,
                PhoneClockSettings.date(),
                screenX + screenW / 2, screenY + 145, 0xFFE1E8F4);
        context.drawCenteredTextWithShadow(textRenderer, "Minecraft Phone",
                screenX + screenW / 2, screenY + 205, 0xFFFFFFFF);
        context.drawCenteredTextWithShadow(textRenderer, "Tap to unlock",
                screenX + screenW / 2, screenY + screenH - 42, 0xFFFFFFFF);
    }

    private void drawHome(DrawContext context, int mouseX, int mouseY) {
        drawHomeWallpaper(context);
        context.drawTextWithShadow(textRenderer, "Good afternoon", screenX + 13, screenY + 39, 0xFFFFFFFF);
        context.drawTextWithShadow(textRenderer, "Minecraft • " + worldLabel(),
                screenX + 13, screenY + 55, 0xFFCED8F4);

        int columns = 4;
        int tileW = (screenW - 12) / columns;
        int tileH = 70;
        int startX = screenX + 6;
        int startY = screenY + 83;

        for (int i = 0; i < APPS.length; i++) {
            int col = i % columns;
            int row = i / columns;
            int cellX = startX + col * tileW;
            int cellY = startY + row * tileH;
            int iconSize = 39;
            int iconX = cellX + (tileW - iconSize) / 2;
            drawAppIcon(context, i, iconX, cellY, iconSize);
            context.drawCenteredTextWithShadow(textRenderer, APPS[i],
                    cellX + tileW / 2, cellY + 45, 0xFFFFFFFF);
        }

        // Translucent three-app dock, like the supplied iPhone reference.
        int dockY = screenY + screenH - 47;
        drawRoundedRect(context, screenX + 12, dockY, screenW - 24, 36, 14, 0xAA17152A);
        int[] dockApps = {3, 4, 6}; // Calls, Messages, Camera
        for (int i = 0; i < dockApps.length; i++) {
            int x = screenX + 43 + i * ((screenW - 86) / 2);
            drawAppIcon(context, dockApps[i], x - 17, dockY + 2, 34);
        }
    }

    private void drawHomeWallpaper(DrawContext context) {
        int left = screenX + 4;
        int top = screenY + 25;
        int right = screenX + screenW - 4;
        int bottom = screenY + screenH - 4;
        int from = WALLPAPERS[selectedWallpaper];
        int to = 0xFF090719;
        int bands = 30;
        for (int i = 0; i < bands; i++) {
            int y1 = top + (bottom - top) * i / bands;
            int y2 = top + (bottom - top) * (i + 1) / bands + 1;
            float t = (float) i / (bands - 1);
            context.fill(left, y1, right, y2, blendColor(from, to, t));
        }

        // Soft purple light wave along the lower wallpaper, behind the dock.
        int waveBase = screenY + screenH - 128;
        for (int x = left + 2; x < right - 2; x += 4) {
            double phase = (x - left) * 0.045;
            int y = waveBase + (int) (Math.sin(phase) * 10.0);
            context.fill(x, y + 5, Math.min(right, x + 5), y + 8, 0x884D26B8);
            context.fill(x, y + 8, Math.min(right, x + 5), y + 10, 0x443B188A);
        }
    }

    private static int blendColor(int first, int second, float amount) {
        int a = (int) (((first >>> 24) & 255) * (1 - amount) + ((second >>> 24) & 255) * amount);
        int r = (int) (((first >>> 16) & 255) * (1 - amount) + ((second >>> 16) & 255) * amount);
        int g = (int) (((first >>> 8) & 255) * (1 - amount) + ((second >>> 8) & 255) * amount);
        int b = (int) ((first & 255) * (1 - amount) + (second & 255) * amount);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private void drawAppIcon(DrawContext context, int index, int x, int y, int size) {
        int color = APP_COLORS[index];
        drawRoundedRect(context, x, y, size, size, Math.max(7, size / 4), color);
        context.fill(x + 3, y + 3, x + size - 3, y + 5, 0x22FFFFFF);

        String app = APPS[index];
        int cx = x + size / 2;
        int cy = y + size / 2;
        switch (app) {
            case "TikTok" -> {
                context.drawCenteredTextWithShadow(textRenderer, "♪", cx - 1, y + 8, 0xFF25F4EE);
                context.drawCenteredTextWithShadow(textRenderer, "♪", cx + 1, y + 7, 0xFFFF315D);
                context.drawCenteredTextWithShadow(textRenderer, "♪", cx, y + 7, 0xFFFFFFFF);
            }
            case "YouTube" -> {
                drawRoundedRect(context, x + 6, y + 11, size - 12, size - 22, 7, 0xFFFFFFFF);
                context.drawCenteredTextWithShadow(textRenderer, "▶", cx, y + 13, 0xFFE62117);
            }
            case "Contacts" -> {
                drawRoundedRect(context, cx - 6, y + 7, 12, 12, 6, 0xFFFFFFFF);
                drawRoundedRect(context, cx - 12, y + 21, 24, 11, 6, 0xFFFFFFFF);
            }
            case "Calls" -> context.drawCenteredTextWithShadow(textRenderer, "☎", cx, y + 9, 0xFFFFFFFF);
            case "Messages" -> {
                drawRoundedRect(context, x + 6, y + 9, size - 12, 21, 8, 0xFFFFFFFF);
                context.fill(x + 11, y + 27, x + 16, y + 33, 0xFFFFFFFF);
                context.drawCenteredTextWithShadow(textRenderer, "•••", cx, y + 15, 0xFF20B96B);
            }
            case "Gallery" -> {
                int petal = size / 5;
                int[][] points = {{cx - petal / 2, cy - petal * 2}, {cx + petal, cy - petal},
                        {cx + petal, cy + petal}, {cx - petal / 2, cy + petal * 2},
                        {cx - petal * 2, cy + petal}, {cx - petal * 2, cy - petal}};
                int[] petals = {0xFFFF6B6B, 0xFFFFC857, 0xFF65D6A5, 0xFF5CB8FF, 0xFFB58CFF, 0xFFFF8CC6};
                for (int i = 0; i < points.length; i++) {
                    drawRoundedRect(context, points[i][0], points[i][1], petal, petal, 3, petals[i]);
                }
            }
            case "Camera" -> {
                drawRoundedRect(context, x + 6, y + 11, size - 12, size - 19, 6, 0xFFEAF1F8);
                drawRoundedRect(context, cx - 7, cy - 5, 14, 14, 7, 0xFF29425B);
                drawRoundedRect(context, cx - 3, cy - 1, 6, 6, 3, 0xFF7EC7FF);
            }
            case "Music" -> context.drawCenteredTextWithShadow(textRenderer, "♫", cx, y + 8, 0xFFFFFFFF);
            case "Settings" -> context.drawCenteredTextWithShadow(textRenderer, "⚙", cx, y + 8, 0xFFFFFFFF);
            case "Games" -> {
                drawRoundedRect(context, x + 6, y + 12, size - 12, size - 22, 7, 0xFFFFFFFF);
                context.fill(cx - 10, cy - 1, cx + 1, cy + 2, 0xFF343A48);
                context.fill(cx - 6, cy - 5, cx - 3, cy + 6, 0xFF343A48);
                context.fill(cx + 6, cy - 3, cx + 10, cy + 1, 0xFF7B45CE);
            }
            case "Cases" -> context.drawCenteredTextWithShadow(textRenderer, "◆", cx, y + 9, 0xFFFFFFFF);
            case "Notes" -> {
                drawRoundedRect(context, x + 8, y + 6, size - 16, size - 12, 5, 0xFFFFF5D8);
                for (int line = 0; line < 3; line++) {
                    context.fill(x + 12, y + 15 + line * 6, x + size - 12, y + 17 + line * 6, 0xFFDBA83A);
                }
            }
            case "Calendar" -> {
                context.fill(x + 5, y + 7, x + size - 5, y + 15, 0xFFD94C4C);
                context.drawCenteredTextWithShadow(textRenderer, "31", cx, y + 17, 0xFF243247);
            }
            case "Gram" -> {
                drawRoundedRect(context, x + 8, y + 8, size - 16, size - 16, 7, 0xFFFFFFFF);
                drawRoundedRect(context, cx - 6, cy - 6, 12, 12, 6, 0xFFCE4774);
                context.fill(x + size - 13, y + 10, x + size - 9, y + 14, 0xFFCE4774);
            }
        }
    }

    private void drawRoundedRect(DrawContext context, int x, int y, int w, int h,
                                 int radius, int color) {
        if (w <= 0 || h <= 0) return;
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        if (r < 2) {
            context.fill(x, y, x + w, y + h, color);
            return;
        }
        for (int band = 0; band < r; band += 2) {
            double dy = r - band;
            int inset = r - (int) Math.sqrt(Math.max(0.0, r * r - dy * dy));
            int next = Math.min(r, band + 2);
            context.fill(x + inset, y + band, x + w - inset, y + next, color);
            int bottomBand = h - next;
            context.fill(x + inset, y + bottomBand, x + w - inset, y + h - band, color);
        }
        context.fill(x, y + r, x + w, y + h - r, color);
    }

    private void drawBackHeader(DrawContext context, String title) {
        context.fill(screenX + 6, screenY + 27, screenX + screenW - 6,
                screenY + 58, 0xFF121E30);
        context.drawTextWithShadow(textRenderer, "‹ Back",
                screenX + 12, screenY + 39, 0xFF8FC6FF);
        context.drawCenteredTextWithShadow(textRenderer, title,
                screenX + screenW / 2, screenY + 39, 0xFFFFFFFF);
        if (isBrowserPage()) {
            drawPill(context, "↻", screenX + screenW - 36, screenY + 30,
                    25, 25, 0xFF263A54);
        }
    }

    private void drawPlayerPicker(DrawContext context, String title, String subtitle) {
        if ("Calls".equals(title)) {
            drawCallPicker(context);
            return;
        }

        context.drawTextWithShadow(textRenderer, subtitle, screenX + 12,
                screenY + 69, 0xFFB9C5D8);
        List<String> names = onlinePlayers();
        if (names.isEmpty()) {
            context.drawCenteredTextWithShadow(textRenderer,
                    "No other players online", screenX + screenW / 2,
                    screenY + 150, 0xFFE7EAF0);
            context.drawCenteredTextWithShadow(textRenderer,
                    "Join a multiplayer server", screenX + screenW / 2,
                    screenY + 168, 0xFF9BA9BD);
            return;
        }

        int y = screenY + 97;
        for (int i = 0; i < Math.min(8, names.size()); i++) {
            String name = names.get(i);
            context.fill(screenX + 10, y, screenX + screenW - 10, y + 29, 0xFF1C2B40);
            context.fill(screenX + 15, y + 5, screenX + 34, y + 24,
                    0xFF337BC0);
            context.drawCenteredTextWithShadow(textRenderer,
                    name.substring(0, 1).toUpperCase(), screenX + 24, y + 10, 0xFFFFFFFF);
            context.drawTextWithShadow(textRenderer, name, screenX + 42, y + 10, 0xFFFFFFFF);
            context.drawTextWithShadow(textRenderer, "Online", screenX + screenW - 48,
                    y + 10, 0xFF5BDD91);
            y += 34;
        }
    }

    private void drawChat(DrawContext context) {
        context.drawTextWithShadow(textRenderer, "Chat with " + targetPlayer,
                screenX + 12, screenY + 70, 0xFFFFFFFF);
        List<String> messages = MESSAGE_HISTORY.getOrDefault(targetPlayer, List.of());
        int y = screenY + 101;
        int max = Math.min(9, messages.size());
        for (int i = Math.max(0, messages.size() - max); i < messages.size(); i++) {
            String message = messages.get(i);
            int color = message.startsWith("You:") ? 0xFF155C3A : 0xFF1D344E;
            context.fill(screenX + 12, y, screenX + screenW - 12, y + 25, color);
            context.drawTextWithShadow(textRenderer, trim(message, 31),
                    screenX + 18, y + 8, 0xFFFFFFFF);
            y += 30;
        }
        context.fill(screenX + screenW - 56, screenY + screenH - 48,
                screenX + screenW - 10, screenY + screenH - 22, 0xFF2479D0);
        context.drawCenteredTextWithShadow(textRenderer, "Send",
                screenX + screenW - 33, screenY + screenH - 39, 0xFFFFFFFF);
        context.drawTextWithShadow(textRenderer, "Uses this server's /msg command",
                screenX + 12, screenY + screenH - 65, 0xFF9BAFC9);
    }

    private void drawCallPicker(DrawContext context) {
        context.drawTextWithShadow(textRenderer, "Call type",
                screenX + 12, screenY + 68, 0xFFFFFFFF);
        int half = (screenW - 30) / 2;
        int leftX = screenX + 10;
        int rightX = leftX + half + 10;
        int modeY = screenY + 84;
        drawPill(context, "Voice Call", leftX, modeY, half, 27,
                "voice".equals(selectedCallMode) ? 0xFF287CC5 : 0xFF26364B);
        drawPill(context, "FaceTime", rightX, modeY, half, 27,
                "facetime".equals(selectedCallMode) ? 0xFF287CC5 : 0xFF26364B);

        context.drawTextWithShadow(textRenderer,
                "Select up to 2 players (3 people total).",
                screenX + 12, screenY + 120, 0xFFB9C5D8);
        context.drawTextWithShadow(textRenderer,
                "You are included automatically.",
                screenX + 12, screenY + 136, 0xFF899BB3);

        List<String> names = onlinePlayers();
        int y = screenY + 159;
        if (names.isEmpty()) {
            context.drawCenteredTextWithShadow(textRenderer, "No other players online",
                    screenX + screenW / 2, y + 18, 0xFFE7EAF0);
        } else {
            for (int i = 0; i < Math.min(6, names.size()); i++) {
                String name = names.get(i);
                boolean selected = selectedCallPlayers.contains(name);
                context.fill(screenX + 10, y, screenX + screenW - 10, y + 25,
                        selected ? 0xFF24563E : 0xFF1C2B40);
                context.fill(screenX + 15, y + 4, screenX + 31, y + 21,
                        selected ? 0xFF43C783 : 0xFF337BC0);
                context.drawCenteredTextWithShadow(textRenderer, selected ? "✓" : "+",
                        screenX + 23, y + 8, 0xFFFFFFFF);
                context.drawTextWithShadow(textRenderer, trim(name, 20),
                        screenX + 39, y + 8, 0xFFFFFFFF);
                context.drawTextWithShadow(textRenderer, selected ? "Added" : "Online",
                        screenX + screenW - (selected ? 49 : 48), y + 8,
                        selected ? 0xFF74E5A7 : 0xFF5BDD91);
                y += 29;
            }
        }

        int accessHalf = (screenW - 34) / 2;
        drawPill(context, callMicAllowed ? "Mic access: ON" : "Mic access: OFF",
                screenX + 14, screenY + 344, accessHalf, 25,
                callMicAllowed ? 0xFF267B52 : 0xFF34445B);
        String cameraAccessLabel = "voice".equals(selectedCallMode)
                ? "Camera: VOICE OFF"
                : callCameraAllowed ? "Camera access: ON" : "Camera access: OFF";
        drawPill(context, cameraAccessLabel,
                screenX + 20 + accessHalf, screenY + 344, accessHalf, 25,
                callCameraAllowed && "facetime".equals(selectedCallMode)
                        ? 0xFF267B52 : 0xFF34445B);
        drawPill(context, "Join Room", screenX + 14, screenY + 374,
                screenW - 28, 26, 0xFF5B4693);

        int totalPeople = 1 + selectedCallPlayers.size();
        String startLabel = selectedCallMode.equals("facetime")
                ? "Start FaceTime (" + totalPeople + ")"
                : "Start Voice Call (" + totalPeople + ")";
        drawPill(context, startLabel, screenX + 14, screenY + screenH - 61,
                screenW - 28, 30,
                selectedCallPlayers.isEmpty() ? 0xFF4A5361 : 0xFF247BBD);
        context.drawCenteredTextWithShadow(textRenderer,
                "Group calls support up to 3 people.",
                screenX + screenW / 2, screenY + screenH - 25, 0xFF94A7BF);
    }

    private void drawJoinCall(DrawContext context) {
        context.drawTextWithShadow(textRenderer, "Enter the room code from the caller.",
                screenX + 12, screenY + 74, 0xFFFFFFFF);
        context.drawTextWithShadow(textRenderer, "Room codes keep the call inside Minecraft.",
                screenX + 12, screenY + 94, 0xFFB9C5D8);

        drawPill(context, "Join Call", screenX + 14, screenY + 153,
                screenW - 28, 29, 0xFF247BBD);

        int half = (screenW - 34) / 2;
        drawPill(context, callMicAllowed ? "Mic access: ON" : "Mic access: OFF",
                screenX + 14, screenY + 203, half, 26,
                callMicAllowed ? 0xFF267B52 : 0xFF34445B);
        drawPill(context, "voice".equals(selectedCallMode) ? "Camera: VOICE OFF"
                        : callCameraAllowed ? "Camera access: ON" : "Camera access: OFF",
                screenX + 20 + half, screenY + 203, half, 26,
                callCameraAllowed && "facetime".equals(selectedCallMode)
                        ? 0xFF267B52 : 0xFF34445B);

        context.drawCenteredTextWithShadow(textRenderer,
                "Microphone and camera are off unless you enable them.",
                screenX + screenW / 2, screenY + 249, 0xFF91A4BE);
    }

    private void drawActiveCall(DrawContext context) {
        context.drawCenteredTextWithShadow(textRenderer,
                "voice".equals(selectedCallMode) ? "VOICE CALL" : "FACETIME",
                screenX + screenW / 2, screenY + 68, 0xFFFFFFFF);
        context.drawCenteredTextWithShadow(textRenderer,
                activeCallRoom == null ? "Private call room" : "Room: " + trim(activeCallRoom, 25),
                screenX + screenW / 2, screenY + 86, 0xFF9DB8D8);
        String mediaStatus = "Mic " + (callMicAllowed ? "ON" : "OFF")
                + "  •  Camera " + (callCameraAllowed && "facetime".equals(selectedCallMode) ? "ON" : "OFF");
        context.drawCenteredTextWithShadow(textRenderer, mediaStatus,
                screenX + screenW / 2, screenY + 100, 0xFF8FA5C1);

        BrowserManager.BrowserSession session = BrowserManager.getSession("call");
        int x = screenX + 8;
        int y = screenY + 117;
        int w = screenW - 16;
        int h = screenH - 187;
        context.enableScissor(x, y, x + w, y + h);
        try {
            if (session != null) {
                session.uploadTexture(client);
                if (session.texture().hasTexture()) {
                    context.drawTexture(RenderPipelines.GUI_TEXTURED, session.texture().id(),
                            x, y, 0.0F, 0.0F, w, h,
                            session.texture().width(), session.texture().height());
                } else {
                    context.fill(x, y, x + w, y + h, 0xFF17263B);
                    context.drawCenteredTextWithShadow(textRenderer, "Connecting to private call...",
                            x + w / 2, y + h / 2, 0xFFFFFFFF);
                }
            } else {
                context.fill(x, y, x + w, y + h, 0xFF17263B);
                context.drawCenteredTextWithShadow(textRenderer, BrowserManager.getStatus(),
                        x + w / 2, y + h / 2, 0xFFFFFFFF);
            }
        } finally {
            context.disableScissor();
        }
        drawPill(context, "End Call", screenX + 52, screenY + screenH - 57,
                screenW - 104, 30, 0xFFDA3D54);
    }

    private void drawCamera(DrawContext context) {
        context.drawTextWithShadow(textRenderer, "Live Minecraft view",
                screenX + 12, screenY + 70, 0xFFFFFFFF);
        int top = screenY + 94;
        int bottom = screenY + screenH - 104;
        PhoneCameraPreview.draw(context, screenX + 10, top,
                screenW - 20, Math.max(1, bottom - top));
        drawPill(context, "Capture screenshot", screenX + 20,
                screenY + screenH - 76, screenW - 40, 32, 0xFFDBE3EF);
        context.drawCenteredTextWithShadow(textRenderer, "Saves current game view",
                screenX + screenW / 2, screenY + screenH - 34, 0xFFB8C7D9);
    }

    private void drawGallery(DrawContext context) {
        context.drawTextWithShadow(textRenderer, "Recent screenshots",
                screenX + 12, screenY + 70, 0xFFFFFFFF);
        File folder = new File(client.runDirectory, "screenshots");
        File[] images = folder.listFiles((dir, name) ->
                name.toLowerCase().endsWith(".png"));
        if (images == null || images.length == 0) {
            context.drawCenteredTextWithShadow(textRenderer,
                    "No photos yet", screenX + screenW / 2, screenY + 145, 0xFFE7EAF0);
            context.drawCenteredTextWithShadow(textRenderer,
                    "Take one in the Camera app", screenX + screenW / 2,
                    screenY + 166, 0xFF9BA9BD);
            return;
        }
        List<File> recent = new ArrayList<>(List.of(images));
        recent.sort(Comparator.comparingLong(File::lastModified).reversed());
        int y = screenY + 95;
        for (int i = 0; i < Math.min(8, recent.size()); i++) {
            File image = recent.get(i);
            context.fill(screenX + 10, y, screenX + screenW - 10, y + 27, 0xFF1D2C40);
            context.drawTextWithShadow(textRenderer, trim(image.getName(), 28),
                    screenX + 17, y + 9, 0xFFFFFFFF);
            y += 32;
        }
        context.drawTextWithShadow(textRenderer, "Files are stored in .minecraft/screenshots",
                screenX + 10, screenY + screenH - 36, 0xFF9BAFC9);
    }

    private void drawMusic(DrawContext context) {
        context.drawCenteredTextWithShadow(textRenderer, "♫",
                screenX + screenW / 2, screenY + 104, 0xFF57D59B);
        context.drawCenteredTextWithShadow(textRenderer, "Minecraft Music",
                screenX + screenW / 2, screenY + 151, 0xFFFFFFFF);
        context.drawCenteredTextWithShadow(textRenderer,
                musicPlaying ? "Playback demo is on" : "No playlist selected",
                screenX + screenW / 2, screenY + 174, 0xFFB5C2D6);
        drawPill(context, musicPlaying ? "Pause" : "Play demo",
                screenX + 42, screenY + 220, screenW - 84, 32, 0xFF266DBB);
        context.drawCenteredTextWithShadow(textRenderer,
                "Add-on music files can be connected later.",
                screenX + screenW / 2, screenY + 270, 0xFF9BAFC9);
    }

    private void drawSettings(DrawContext context) {
        context.drawTextWithShadow(textRenderer, "Personalize your phone",
                screenX + 12, screenY + 72, 0xFFFFFFFF);
        drawPill(context, "Change wallpaper", screenX + 14, screenY + 115,
                screenW - 28, 31, 0xFF315B92);
        drawPill(context, "Change phone case", screenX + 14, screenY + 158,
                screenW - 28, 31, 0xFF315B92);
        drawPill(context, "Manage Accounts", screenX + 14, screenY + 201,
                screenW - 28, 31, 0xFF267B65);
        drawPill(context, "Time zone: " + PhoneClockSettings.zoneLabel(),
                screenX + 14, screenY + 245, screenW - 28, 29, 0xFF315B92);
        drawPill(context, "Clock: " + PhoneClockSettings.formatLabel(),
                screenX + 14, screenY + 285, screenW - 28, 29, 0xFF315B92);
        int half = (screenW - 34) / 2;
        drawPill(context, "Time -1h", screenX + 14, screenY + 328,
                half, 26, 0xFF315B92);
        drawPill(context, "Time +1h", screenX + 20 + half, screenY + 328,
                half, 26, 0xFF315B92);
        drawPill(context, "Offset: " + PhoneClockSettings.offsetLabel(),
                screenX + 14, screenY + 363, screenW - 28, 26, 0xFF26364B);
    }

    private void drawAccounts(DrawContext context) {
        context.drawTextWithShadow(textRenderer, "Your connected services",
                screenX + 12, screenY + 72, 0xFFFFFFFF);
        context.fill(screenX + 10, screenY + 91, screenX + screenW - 10,
                screenY + 145, 0xFF1C2B40);
        context.drawTextWithShadow(textRenderer, "YouTube", screenX + 20,
                screenY + 101, 0xFFFFFFFF);
        context.drawTextWithShadow(textRenderer, "Sign in or manage your Google account",
                screenX + 20, screenY + 119, 0xFFB9C5D8);
        drawPill(context, "Open YouTube", screenX + 14, screenY + 151,
                screenW - 28, 29, 0xFFB52D2D);
        context.fill(screenX + 10, screenY + 190, screenX + screenW - 10,
                screenY + 244, 0xFF1C2B40);
        context.drawTextWithShadow(textRenderer, "TikTok", screenX + 20,
                screenY + 200, 0xFFFFFFFF);
        context.drawTextWithShadow(textRenderer, "Sign in or manage your TikTok account",
                screenX + 20, screenY + 218, 0xFFB9C5D8);
        drawPill(context, "Open TikTok", screenX + 14, screenY + 250,
                screenW - 28, 29, 0xFF252525);
        context.drawCenteredTextWithShadow(textRenderer,
                "Sign in on each official website.", screenX + screenW / 2,
                screenY + 293, 0xFFB9C5D8);
        context.drawCenteredTextWithShadow(textRenderer,
                "Sessions are saved on this computer.", screenX + screenW / 2,
                screenY + 308, 0xFF91A4BE);
        context.drawCenteredTextWithShadow(textRenderer,
                "Sign out from the app profile menu.", screenX + screenW / 2,
                screenY + 323, 0xFF91A4BE);
    }

    private void drawCases(DrawContext context) {
        context.drawCenteredTextWithShadow(textRenderer, "Choose your case",
                screenX + screenW / 2, screenY + 76, 0xFFFFFFFF);
        String[] labels = {"Graphite", "Ocean", "Violet", "Forest", "Amber", "Pearl"};
        for (int i = 0; i < labels.length; i++) {
            int col = i % 2;
            int row = i / 2;
            int x = screenX + 15 + col * (screenW / 2);
            int y = screenY + 112 + row * 77;
            context.fill(x, y, x + 76, y + 54, CASE_COLORS[i]);
            context.drawCenteredTextWithShadow(textRenderer, labels[i],
                    x + 38, y + 60, 0xFFFFFFFF);
            if (selectedCase == i) {
                context.fill(x + 69, y + 4, x + 73, y + 8, 0xFF55E39B);
            }
        }
    }

    private void drawGames(DrawContext context) {
        context.drawTextWithShadow(textRenderer, "TETRIS",
                screenX + 12, screenY + 69, 0xFFFFFFFF);
        context.drawTextWithShadow(textRenderer, "← → move   ↓ drop   SPACE rotate",
                screenX + 12, screenY + 86, 0xFFBAC9DE);
        int cell = Math.max(7, Math.min(10, screenW / 24));
        int boardW = TetrisGame.WIDTH * cell;
        int boardH = TetrisGame.HEIGHT * cell;
        int bx = screenX + (screenW - boardW) / 2;
        int by = screenY + 110;
        context.fill(bx - 3, by - 3, bx + boardW + 3, by + boardH + 3, 0xFF03050B);

        for (int y = 0; y < TetrisGame.HEIGHT; y++) {
            for (int x = 0; x < TetrisGame.WIDTH; x++) {
                int color = tetris.board[y][x];
                drawTetrisCell(context, bx + x * cell, by + y * cell, cell,
                        color == 0 ? 0xFF172337 : color);
            }
        }

        for (int[] part : tetris.active) {
            int px = tetris.x + part[0];
            int py = tetris.y + part[1];
            if (py >= 0 && py < TetrisGame.HEIGHT && px >= 0 && px < TetrisGame.WIDTH) {
                drawTetrisCell(context, bx + px * cell, by + py * cell, cell, tetris.color);
            }
        }

        context.drawCenteredTextWithShadow(textRenderer,
                tetris.gameOver ? "GAME OVER — press R" : "Score: " + tetris.score,
                screenX + screenW / 2, by + boardH + 10, 0xFFFFFFFF);
    }

    private void drawNotes(DrawContext context) {
        context.drawTextWithShadow(textRenderer, "Notes",
                screenX + 12, screenY + 72, 0xFFFFFFFF);
        context.drawTextWithShadow(textRenderer, "Your note is kept while this screen is open.",
                screenX + 12, screenY + 93, 0xFF9BAFC9);
    }

    private void drawCalendar(DrawContext context) {
        java.time.LocalDate now = java.time.LocalDate.now();
        context.drawCenteredTextWithShadow(textRenderer,
                now.getMonth().toString() + " " + now.getYear(),
                screenX + screenW / 2, screenY + 85, 0xFFFFFFFF);
        String[] days = {"S", "M", "T", "W", "T", "F", "S"};
        for (int i = 0; i < days.length; i++) {
            context.drawCenteredTextWithShadow(textRenderer, days[i],
                    screenX + 21 + i * ((screenW - 42) / 6), screenY + 119, 0xFF9DB3CF);
        }
        java.time.LocalDate first = now.withDayOfMonth(1);
        int offset = first.getDayOfWeek().getValue() % 7;
        int total = now.lengthOfMonth();
        for (int day = 1; day <= total; day++) {
            int index = offset + day - 1;
            int col = index % 7;
            int row = index / 7;
            int x = screenX + 11 + col * ((screenW - 32) / 7);
            int y = screenY + 145 + row * 31;
            if (day == now.getDayOfMonth()) {
                context.fill(x - 5, y - 3, x + 19, y + 19, 0xFF297AC8);
            }
            context.drawCenteredTextWithShadow(textRenderer, String.valueOf(day),
                    x + 7, y + 3, 0xFFFFFFFF);
        }
    }

    private void drawGram(DrawContext context) {
        context.drawTextWithShadow(textRenderer, "Gram • Social feed",
                screenX + 12, screenY + 72, 0xFFFFFFFF);
        String[] posts = {
                "Minecraft sunsets are unreal.",
                "New build coming soon!",
                "Anyone online for a survival world?",
                "Share your screenshots in chat."
        };
        int y = screenY + 104;
        for (String post : posts) {
            context.fill(screenX + 10, y, screenX + screenW - 10, y + 54, 0xFF1B2A40);
            context.drawTextWithShadow(textRenderer, "Player post",
                    screenX + 18, y + 8, 0xFF73B8FF);
            context.drawTextWithShadow(textRenderer, trim(post, 30),
                    screenX + 18, y + 27, 0xFFFFFFFF);
            y += 62;
        }
    }

    private void drawWebApp(DrawContext context) {
        int x = browserLeft();
        int y = browserTop();
        int w = browserWidth();
        int h = browserHeight();

        context.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF05080E);
        BrowserManager.BrowserSession session = BrowserManager.getSession(page);
        if (session != null) {
            session.uploadTexture(client);
            PhoneBrowserTexture texture = session.texture();
            if (texture.hasTexture()) {
                // Keep every browser pixel clipped to the phone glass. CEF paints
                // at device scale, so use the uploaded texture's real pixel size.
                context.enableScissor(x, y, x + w, y + h);
                try {
                    context.drawTexture(RenderPipelines.GUI_TEXTURED, texture.id(),
                            x, y, 0.0F, 0.0F, w, h,
                            texture.width(), texture.height());
                } finally {
                    context.disableScissor();
                }
                return;
            }
        }

        context.fill(x, y, x + w, y + h, 0xFF101A29);
        context.drawCenteredTextWithShadow(textRenderer, "Starting " + pageTitle() + "...",
                x + w / 2, y + h / 2 - 13, 0xFFFFFFFF);
        context.drawCenteredTextWithShadow(textRenderer, BrowserManager.getStatus(),
                x + w / 2, y + h / 2 + 7, 0xFFB6C8DF);
        context.drawCenteredTextWithShadow(textRenderer, "First start downloads the browser engine",
                x + w / 2, y + h / 2 + 26, 0xFF879AB4);
    }

    private boolean isBrowserPage() {
        return "tiktok".equals(page) || "youtube".equals(page);
    }

    private int browserLeft() {
        return screenX + 9;
    }

    private int browserTop() {
        return screenY + 64;
    }

    private int browserWidth() {
        return screenW - 18;
    }

    private int browserHeight() {
        return screenH - 80;
    }

    private boolean isInsideBrowser(double mouseX, double mouseY) {
        return mouseX >= browserLeft() && mouseX < browserLeft() + browserWidth()
                && mouseY >= browserTop() && mouseY < browserTop() + browserHeight();
    }

    private int browserPixelX(double mouseX) {
        return Math.max(0, Math.min(BrowserManager.VIEW_WIDTH - 1,
                (int) ((mouseX - browserLeft()) * BrowserManager.VIEW_WIDTH / browserWidth())));
    }

    private int browserPixelY(double mouseY) {
        return Math.max(0, Math.min(BrowserManager.VIEW_HEIGHT - 1,
                (int) ((mouseY - browserTop()) * BrowserManager.VIEW_HEIGHT / browserHeight())));
    }

    private int callBrowserPixelX(double mouseX) {
        int left = screenX + 8;
        int width = screenW - 16;
        return Math.max(0, Math.min(BrowserManager.CALL_VIEW_WIDTH - 1,
                (int) ((mouseX - left) * BrowserManager.CALL_VIEW_WIDTH / width)));
    }

    private int callBrowserPixelY(double mouseY) {
        int top = screenY + 117;
        int height = screenH - 187;
        return Math.max(0, Math.min(BrowserManager.CALL_VIEW_HEIGHT - 1,
                (int) ((mouseY - top) * BrowserManager.CALL_VIEW_HEIGHT / height)));
    }

    private boolean isInsideCallBrowser(double mouseX, double mouseY) {
        int left = screenX + 8;
        int top = screenY + 117;
        int right = left + screenW - 16;
        int bottom = top + screenH - 187;
        return mouseX >= left && mouseX < right && mouseY >= top && mouseY < bottom;
    }

    private static int toAwtKey(int key) {
        if (key >= GLFW.GLFW_KEY_A && key <= GLFW.GLFW_KEY_Z) return key;
        if (key >= GLFW.GLFW_KEY_0 && key <= GLFW.GLFW_KEY_9) return key;
        return switch (key) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> java.awt.event.KeyEvent.VK_ENTER;
            case GLFW.GLFW_KEY_BACKSPACE -> java.awt.event.KeyEvent.VK_BACK_SPACE;
            case GLFW.GLFW_KEY_TAB -> java.awt.event.KeyEvent.VK_TAB;
            case GLFW.GLFW_KEY_SPACE -> java.awt.event.KeyEvent.VK_SPACE;
            case GLFW.GLFW_KEY_DELETE -> java.awt.event.KeyEvent.VK_DELETE;
            case GLFW.GLFW_KEY_LEFT -> java.awt.event.KeyEvent.VK_LEFT;
            case GLFW.GLFW_KEY_RIGHT -> java.awt.event.KeyEvent.VK_RIGHT;
            case GLFW.GLFW_KEY_UP -> java.awt.event.KeyEvent.VK_UP;
            case GLFW.GLFW_KEY_DOWN -> java.awt.event.KeyEvent.VK_DOWN;
            case GLFW.GLFW_KEY_HOME -> java.awt.event.KeyEvent.VK_HOME;
            case GLFW.GLFW_KEY_END -> java.awt.event.KeyEvent.VK_END;
            case GLFW.GLFW_KEY_PAGE_UP -> java.awt.event.KeyEvent.VK_PAGE_UP;
            case GLFW.GLFW_KEY_PAGE_DOWN -> java.awt.event.KeyEvent.VK_PAGE_DOWN;
            case GLFW.GLFW_KEY_ESCAPE -> java.awt.event.KeyEvent.VK_ESCAPE;
            default -> -1;
        };
    }

    private void playUiClick() {
        // Sound playback is disabled until the correct 1.21.11 sound API is wired in.
    }

    private void drawPill(DrawContext context, String text, int x, int y,
                          int w, int h, int color) {
        context.fill(x, y, x + w, y + h, color);
        context.drawCenteredTextWithShadow(textRenderer, text,
                x + w / 2, y + (h - 8) / 2, 0xFFFFFFFF);
    }

    private void drawTetrisCell(DrawContext context, int x, int y, int size, int color) {
        context.fill(x + 1, y + 1, x + size - 1, y + size - 1, color);
        context.fill(x + 2, y + 2, x + size - 2, y + 3, 0x55FFFFFF);
    }

    private String pageTitle() {
        return switch (page) {
            case "messages" -> "Messages";
            case "contacts" -> "Contacts";
            case "calls" -> "Calls";
            case "active_call" -> "facetime".equals(selectedCallMode) ? "FaceTime" : "Voice Call";
            case "join_call" -> "Join Room";
            case "chat" -> "Message";
            case "gallery" -> "Gallery";
            case "camera" -> "Camera";
            case "music" -> "Music";
            case "settings" -> "Settings";
            case "accounts" -> "Manage Accounts";
            case "cases" -> "Cases";
            case "games" -> "Games";
            case "notes" -> "Notes";
            case "calendar" -> "Calendar";
            case "gram" -> "Gram";
            case "tiktok" -> "TikTok";
            case "youtube" -> "YouTube";
            default -> "Phone";
        };
    }

    private String worldLabel() {
        if (client.world == null) return "Offline";
        return client.isInSingleplayer() ? "Singleplayer" : "Multiplayer";
    }

    private List<String> onlinePlayers() {
        if (client.getNetworkHandler() == null) return List.of();
        return client.getNetworkHandler().getPlayerList().stream()
                .map(PlayerListEntry::getProfile)
                .map(profile -> profile.name())
                .filter(name -> client.player == null || !name.equalsIgnoreCase(
                        client.player.getName().getString()))
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }

    private static String trim(String text, int max) {
        return text.length() <= max ? text : text.substring(0, Math.max(0, max - 1)) + "…";
    }

    private void sendMessage() {
        if (composer == null || targetPlayer == null || client.getNetworkHandler() == null) return;
        String message = composer.getText().trim();
        if (message.isEmpty()) return;

        client.getNetworkHandler().sendChatCommand("msg " + targetPlayer + " " + message);
        MESSAGE_HISTORY.computeIfAbsent(targetPlayer, ignored -> new ArrayList<>())
                .add("You: " + message);
        composer.setText("");
    }

    private void captureScreenshot() {
        if (client == null) return;
        ScreenshotRecorder.saveScreenshot(client.runDirectory,
                client.getFramebuffer(), message -> {
                    if (client.player != null) {
                        client.player.sendMessage(Text.literal("Saved phone photo in screenshots/"), false);
                    }
                });
    }

    private void navigate(String nextPage) {
        client.setScreen(new PhoneScreen(nextPage, null));
    }

    private void endCall() {
        callMicAllowed = false;
        callCameraAllowed = false;
        selectedCallPlayers.clear();
        BrowserManager.stopCall();
        navigate("calls");
    }

    private void openChat(String playerName) {
        client.setScreen(new PhoneScreen("chat", playerName));
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        Click scaledClick = new Click(layoutX(click.x()), layoutY(click.y()), click.buttonInfo());
        if (super.mouseClicked(scaledClick, doubled)) return true;

        int mx = (int) scaledClick.x();
        int my = (int) scaledClick.y();
        if (click.button() != 0) return false;
        playUiClick();

        if ("lock".equals(page)) {
            navigate("home");
            return true;
        }

        // Back button.
        if (isBrowserPage()
                && mx >= screenX + screenW - 42 && mx <= screenX + screenW - 7
                && my >= screenY + 27 && my <= screenY + 58) {
            BrowserManager.reload(page);
            return true;
        }

        if (!"home".equals(page)
                && mx >= screenX + 5 && mx <= screenX + 66
                && my >= screenY + 27 && my <= screenY + 58) {
            if ("chat".equals(page)) navigate("messages");
            else if ("active_call".equals(page)) endCall();
            else navigate("home");
            return true;
        }

        // Home indicator.
        if (my >= screenY + screenH - 17
                && mx >= screenX + screenW / 2 - 36
                && mx <= screenX + screenW / 2 + 36) {
            if ("active_call".equals(page)) endCall();
            else navigate("home");
            return true;
        }

        if (isBrowserPage() && isInsideBrowser(mx, my)) {
            BrowserManager.mousePress(page, browserPixelX(mx), browserPixelY(my), click.button());
            return true;
        }

        if ("home".equals(page)) {
            int columns = 4;
            int tileW = (screenW - 12) / columns;
            int tileH = 70;
            int startX = screenX + 6;
            int startY = screenY + 83;
            if (my >= startY && my < startY + tileH * 4) {
                int col = (mx - startX) / tileW;
                int row = (my - startY) / tileH;
                int index = row * columns + col;
                if (col >= 0 && col < columns && row >= 0 && row < 4 && index < APPS.length) {
                    navigate(APPS[index].toLowerCase());
                    return true;
                }
            }
            int dockY = screenY + screenH - 47;
            if (my >= dockY && my <= dockY + 28) {
                if (mx < screenX + screenW / 3) navigate("calls");
                else if (mx < screenX + screenW * 2 / 3) navigate("messages");
                else navigate("camera");
                return true;
            }
        }

        if ("calls".equals(page)) {
            int half = (screenW - 30) / 2;
            int modeY = screenY + 84;
            if (my >= modeY && my <= modeY + 27) {
                if (mx >= screenX + 10 && mx <= screenX + 10 + half) {
                    callCameraAllowed = false;
                    selectedCallMode = "voice";
                    return true;
                }
                if (mx >= screenX + 20 + half && mx <= screenX + screenW - 10) {
                    selectedCallMode = "facetime";
                    return true;
                }
            }

            int accessY = screenY + 344;
            int accessHalf = (screenW - 34) / 2;
            if (my >= accessY && my <= accessY + 25) {
                if (mx >= screenX + 14 && mx <= screenX + 14 + accessHalf) {
                    callMicAllowed = !callMicAllowed;
                    return true;
                }
                if (mx >= screenX + 20 + accessHalf && mx <= screenX + screenW - 14) {
                    if ("facetime".equals(selectedCallMode)) {
                        callCameraAllowed = !callCameraAllowed;
                    }
                    return true;
                }
            }

            if (my >= screenY + 374 && my <= screenY + 400
                    && mx >= screenX + 14 && mx <= screenX + screenW - 14) {
                navigate("join_call");
                return true;
            }

            int startButtonY = screenY + screenH - 61;
            if (my >= startButtonY && my <= startButtonY + 30) {
                if (!selectedCallPlayers.isEmpty()) {
                    String roomMode = "voice".equals(selectedCallMode) ? "VOICE" : "FACETIME";
                    activeCallRoom = "MinecraftPhone-" + roomMode + "-"
                            + java.util.UUID.randomUUID().toString().replace("-", "");
                    BrowserManager.setCallPermissions(callMicAllowed, callCameraAllowed);
                    BrowserManager.startCall(activeCallRoom, selectedCallMode);
                    String roomMessage = "MinecraftPhone " + roomMode + " room code: " + activeCallRoom
                            + ". Open Phone > Calls > Join Room and enter this code.";
                    if (client.getNetworkHandler() != null) {
                        for (String playerName : selectedCallPlayers) {
                            client.getNetworkHandler().sendChatCommand("msg " + playerName + " " + roomMessage);
                        }
                    }
                    client.setScreen(new PhoneScreen("active_call", String.join(", ", selectedCallPlayers)));
                }
                return true;
            }

            List<String> names = onlinePlayers();
            int rowY = screenY + 159;
            int index = (my - rowY) / 29;
            if (my >= rowY && index >= 0 && index < Math.min(6, names.size())
                    && mx >= screenX + 8 && mx <= screenX + screenW - 8) {
                String name = names.get(index);
                if (selectedCallPlayers.contains(name)) {
                    selectedCallPlayers.remove(name);
                } else if (selectedCallPlayers.size() < 2) {
                    selectedCallPlayers.add(name);
                }
                return true;
            }
        }

        if ("join_call".equals(page)) {
            int accessHalf = (screenW - 34) / 2;
            int accessY = screenY + 203;
            if (my >= accessY && my <= accessY + 26) {
                if (mx >= screenX + 14 && mx <= screenX + 14 + accessHalf) {
                    callMicAllowed = !callMicAllowed;
                    return true;
                }
                if (mx >= screenX + 20 + accessHalf && mx <= screenX + screenW - 14) {
                    if ("facetime".equals(selectedCallMode)) {
                        callCameraAllowed = !callCameraAllowed;
                    }
                    return true;
                }
            }

            if (my >= screenY + 153 && my <= screenY + 182
                    && mx >= screenX + 14 && mx <= screenX + screenW - 14) {
                String room = callRoomBox == null ? "" : callRoomBox.getText().trim();
                room = room.replaceAll("[^A-Za-z0-9_-]", "");
                if (!room.isEmpty()) {
                    activeCallRoom = room;
                    String normalizedRoom = room.toUpperCase(java.util.Locale.ROOT);
                    if (normalizedRoom.startsWith("MINECRAFTPHONE-VOICE-")) {
                        selectedCallMode = "voice";
                        callCameraAllowed = false;
                    } else if (normalizedRoom.startsWith("MINECRAFTPHONE-FACETIME-")) {
                        selectedCallMode = "facetime";
                    }
                    BrowserManager.setCallPermissions(callMicAllowed, callCameraAllowed);
                    BrowserManager.startCall(activeCallRoom, selectedCallMode);
                    client.setScreen(new PhoneScreen("active_call", "Joined room"));
                } else if (client.player != null) {
                    client.player.sendMessage(Text.literal("Enter a call room code first."), true);
                }
                return true;
            }
        }

        if ("messages".equals(page) || "contacts".equals(page)) {
            List<String> names = onlinePlayers();
            int rowY = screenY + 97;
            int index = (my - rowY) / 34;
            if (index >= 0 && index < Math.min(8, names.size())
                    && my >= rowY && mx >= screenX + 8 && mx <= screenX + screenW - 8) {
                openChat(names.get(index));
                return true;
            }
        }

        if ("chat".equals(page)
                && mx >= screenX + screenW - 60
                && my >= screenY + screenH - 50
                && my <= screenY + screenH - 18) {
            sendMessage();
            return true;
        }

        if ("active_call".equals(page)) {
            if (my >= screenY + screenH - 62 && my <= screenY + screenH - 25) {
                endCall();
                return true;
            }
            int bx = screenX + 8;
            int by = screenY + 117;
            int bw = screenW - 16;
            int bh = screenH - 187;
            if (mx >= bx && mx < bx + bw && my >= by && my < by + bh) {
                BrowserManager.mousePress("call",
                        callBrowserPixelX(mx), callBrowserPixelY(my), click.button());
                return true;
            }
        }

        if ("camera".equals(page)
                && my >= screenY + screenH - 82 && my <= screenY + screenH - 45) {
            captureScreenshot();
            return true;
        }

        if ("music".equals(page)
                && my >= screenY + 210 && my <= screenY + 260) {
            musicPlaying = !musicPlaying;
            return true;
        }

        if ("accounts".equals(page)) {
            if (my >= screenY + 151 && my <= screenY + 181) {
                navigate("youtube");
                return true;
            }
            if (my >= screenY + 250 && my <= screenY + 280) {
                navigate("tiktok");
                return true;
            }
        }

        if ("settings".equals(page)) {
            if (my >= screenY + 201 && my <= screenY + 232) {
                navigate("accounts");
                return true;
            }
            if (my >= screenY + 105 && my <= screenY + 150) {
                selectedWallpaper = (selectedWallpaper + 1) % WALLPAPERS.length;
                return true;
            }
            if (my >= screenY + 152 && my <= screenY + 194) {
                selectedCase = (selectedCase + 1) % CASE_COLORS.length;
                return true;
            }
            if (my >= screenY + 245 && my <= screenY + 276) {
                PhoneClockSettings.cycleZone();
                return true;
            }
            if (my >= screenY + 285 && my <= screenY + 316) {
                PhoneClockSettings.toggleFormat();
                return true;
            }
            if (my >= screenY + 328 && my <= screenY + 354) {
                int half = (screenW - 34) / 2;
                if (mx < screenX + 17 + half) {
                    PhoneClockSettings.adjustMinutes(-60);
                } else {
                    PhoneClockSettings.adjustMinutes(60);
                }
                return true;
            }
            if (my >= screenY + 363 && my <= screenY + 390) {
                PhoneClockSettings.resetOffset();
                return true;
            }
        }

        if ("cases".equals(page)) {
            for (int i = 0; i < CASE_COLORS.length; i++) {
                int col = i % 2;
                int row = i / 2;
                int x = screenX + 15 + col * (screenW / 2);
                int y = screenY + 112 + row * 77;
                if (mx >= x && mx <= x + 76 && my >= y && my <= y + 62) {
                    selectedCase = i;
                    return true;
                }
            }
        }

        if ("games".equals(page)) {
            int mid = screenX + screenW / 2;
            if (mx < mid) tetris.move(-1, 0);
            else tetris.move(1, 0);
            return true;
        }

        return false;
    }

    @Override
    public boolean mouseReleased(Click click) {
        Click scaledClick = new Click(layoutX(click.x()), layoutY(click.y()), click.buttonInfo());
        if (isBrowserPage()) {
            BrowserManager.mouseRelease(page, browserPixelX(scaledClick.x()),
                    browserPixelY(scaledClick.y()), scaledClick.button());
            return true;
        }
        if ("active_call".equals(page)) {
            BrowserManager.mouseRelease("call", callBrowserPixelX(scaledClick.x()),
                    callBrowserPixelY(scaledClick.y()), scaledClick.button());
            return true;
        }
        return super.mouseReleased(scaledClick);
    }

    @Override
    public boolean mouseDragged(Click click, double offsetX, double offsetY) {
        Click scaledClick = new Click(layoutX(click.x()), layoutY(click.y()), click.buttonInfo());
        if (isBrowserPage()) {
            BrowserManager.mouseDrag(page, browserPixelX(scaledClick.x()),
                    browserPixelY(scaledClick.y()), scaledClick.button());
            return true;
        }
        if ("active_call".equals(page)) {
            BrowserManager.mouseDrag("call", callBrowserPixelX(scaledClick.x()),
                    callBrowserPixelY(scaledClick.y()), scaledClick.button());
            return true;
        }
        return super.mouseDragged(scaledClick, offsetX / layoutScale, offsetY / layoutScale);
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        double scaledX = layoutX(mouseX);
        double scaledY = layoutY(mouseY);
        if (isBrowserPage() && isInsideBrowser(scaledX, scaledY)) {
            BrowserManager.mouseMove(page, browserPixelX(scaledX), browserPixelY(scaledY));
        } else if ("active_call".equals(page) && isInsideCallBrowser(scaledX, scaledY)) {
            BrowserManager.mouseMove("call", callBrowserPixelX(scaledX), callBrowserPixelY(scaledY));
        }
        super.mouseMoved(scaledX, scaledY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        double scaledX = layoutX(mouseX);
        double scaledY = layoutY(mouseY);
        if (isBrowserPage() && isInsideBrowser(scaledX, scaledY)) {
            BrowserManager.mouseScroll(page, browserPixelX(scaledX), browserPixelY(scaledY), verticalAmount);
            return true;
        }
        if ("active_call".equals(page) && isInsideCallBrowser(scaledX, scaledY)) {
            BrowserManager.mouseScroll("call", callBrowserPixelX(scaledX),
                    callBrowserPixelY(scaledY), verticalAmount);
            return true;
        }
        return super.mouseScrolled(scaledX, scaledY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean charTyped(CharInput input) {
        if (isBrowserPage()) {
            BrowserManager.typeCharacter(page, input.codepoint());
            return true;
        }
        if ("active_call".equals(page)) {
            BrowserManager.typeCharacter("call", input.codepoint());
            return true;
        }
        return super.charTyped(input);
    }

    @Override
    public void removed() {
        if (isBrowserPage()) {
            BrowserManager.setVisible(page, false);
        }
        if ("active_call".equals(page)) {
            callMicAllowed = false;
            callCameraAllowed = false;
            BrowserManager.stopCall();
        }
        if ("camera".equals(page)) {
            PhoneCameraPreview.setActive(false);
        }
        super.removed();
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        int key = input.key();
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if ("home".equals(page) || "lock".equals(page)) {
                close();
            } else if ("chat".equals(page)) {
                navigate("messages");
            } else if ("active_call".equals(page)) {
                endCall();
            } else {
                navigate("home");
            }
            return true;
        }

        if ("chat".equals(page) && key == GLFW.GLFW_KEY_ENTER) {
            sendMessage();
            return true;
        }

        if (isBrowserPage()) {
            int awtKey = toAwtKey(key);
            if (awtKey != -1) {
                BrowserManager.keyPress(page, awtKey, 0);
            }
            return true;
        }

        if ("active_call".equals(page)) {
            int awtKey = toAwtKey(key);
            if (awtKey != -1) {
                BrowserManager.keyPress("call", awtKey, 0);
            }
            return true;
        }

        if ("games".equals(page) && tetris != null) {
            if (key == GLFW.GLFW_KEY_LEFT) tetris.move(-1, 0);
            else if (key == GLFW.GLFW_KEY_RIGHT) tetris.move(1, 0);
            else if (key == GLFW.GLFW_KEY_DOWN) tetris.move(0, 1);
            else if (key == GLFW.GLFW_KEY_SPACE) tetris.rotate();
            else if (key == GLFW.GLFW_KEY_R) tetris.reset();
            else return super.keyPressed(input);
            return true;
        }

        return super.keyPressed(input);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private static final class TetrisGame {
        private static final int WIDTH = 10;
        private static final int HEIGHT = 16;

        private static final int[][][] PIECES = {
                {{0, 1}, {1, 1}, {2, 1}, {3, 1}},
                {{1, 0}, {2, 0}, {1, 1}, {2, 1}},
                {{1, 0}, {0, 1}, {1, 1}, {2, 1}},
                {{0, 0}, {0, 1}, {1, 1}, {2, 1}},
                {{2, 0}, {0, 1}, {1, 1}, {2, 1}},
                {{1, 0}, {2, 0}, {0, 1}, {1, 1}},
                {{0, 0}, {1, 0}, {1, 1}, {2, 1}}
        };

        private final int[][] board = new int[HEIGHT][WIDTH];
        private int[][] active;
        private int x;
        private int y;
        private int color;
        private int score;
        private int ticks;
        private boolean gameOver;

        private TetrisGame() {
            reset();
        }

        private void reset() {
            for (int row = 0; row < HEIGHT; row++) {
                java.util.Arrays.fill(board[row], 0);
            }
            score = 0;
            ticks = 0;
            gameOver = false;
            spawn();
        }

        private void spawn() {
            int[][] piece = PIECES[ThreadLocalRandom.current().nextInt(PIECES.length)];
            active = new int[piece.length][2];
            for (int i = 0; i < piece.length; i++) {
                active[i] = piece[i].clone();
            }
            x = 3;
            y = 0;
            color = 0xFF000000 | ThreadLocalRandom.current().nextInt(0xFFFFFF);
            if (collides(x, y, active)) {
                gameOver = true;
            }
        }

        private void tick() {
            if (gameOver) return;
            ticks++;
            if (ticks % 16 == 0 && !move(0, 1)) {
                lockPiece();
            }
        }

        private boolean move(int dx, int dy) {
            if (gameOver || collides(x + dx, y + dy, active)) return false;
            x += dx;
            y += dy;
            return true;
        }

        private void rotate() {
            if (gameOver) return;
            int[][] rotated = new int[active.length][2];
            for (int i = 0; i < active.length; i++) {
                rotated[i][0] = 3 - active[i][1];
                rotated[i][1] = active[i][0];
            }
            if (!collides(x, y, rotated)) active = rotated;
        }

        private boolean collides(int testX, int testY, int[][] piece) {
            for (int[] part : piece) {
                int px = testX + part[0];
                int py = testY + part[1];
                if (px < 0 || px >= WIDTH || py >= HEIGHT) return true;
                if (py >= 0 && board[py][px] != 0) return true;
            }
            return false;
        }

        private void lockPiece() {
            for (int[] part : active) {
                int px = x + part[0];
                int py = y + part[1];
                if (py < 0) {
                    gameOver = true;
                    return;
                }
                if (py < HEIGHT && px >= 0 && px < WIDTH) {
                    board[py][px] = color;
                }
            }
            clearRows();
            spawn();
        }

        private void clearRows() {
            int cleared = 0;
            for (int row = HEIGHT - 1; row >= 0; row--) {
                boolean full = true;
                for (int col = 0; col < WIDTH; col++) {
                    if (board[row][col] == 0) {
                        full = false;
                        break;
                    }
                }
                if (full) {
                    for (int y = row; y > 0; y--) {
                        System.arraycopy(board[y - 1], 0, board[y], 0, WIDTH);
                    }
                    java.util.Arrays.fill(board[0], 0);
                    cleared++;
                    row++;
                }
            }
            score += cleared * 100;
        }
    }
}
