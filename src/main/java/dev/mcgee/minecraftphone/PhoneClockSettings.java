package dev.mcgee.minecraftphone;

import net.minecraft.client.MinecraftClient;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Properties;

/** Persistent clock preferences shown by the phone UI. */
public final class PhoneClockSettings {
    private static final String[] ZONES = {
            "SYSTEM", "America/New_York", "America/Chicago",
            "America/Denver", "America/Los_Angeles", "UTC"
    };
    private static boolean use24Hour = true;
    private static int zoneIndex;
    private static long offsetMinutes;
    private static boolean loaded;

    private PhoneClockSettings() {}

    private static synchronized void load() {
        if (loaded) return;
        loaded = true;
        File file = settingsFile();
        if (!file.isFile()) return;
        Properties properties = new Properties();
        try (FileInputStream input = new FileInputStream(file)) {
            properties.load(input);
            use24Hour = Boolean.parseBoolean(properties.getProperty("clock.24hour", "true"));
            String zone = properties.getProperty("clock.zone", "SYSTEM");
            for (int i = 0; i < ZONES.length; i++) {
                if (ZONES[i].equals(zone)) zoneIndex = i;
            }
            offsetMinutes = Long.parseLong(properties.getProperty("clock.offsetMinutes", "0"));
        } catch (Exception ignored) {
        }
    }

    private static File settingsFile() {
        File directory = new File(MinecraftClient.getInstance().runDirectory, "minecraftphone");
        if (!directory.exists()) directory.mkdirs();
        return new File(directory, "phone-settings.properties");
    }

    private static ZoneId zone() {
        String value = ZONES[zoneIndex];
        return "SYSTEM".equals(value) ? ZoneId.systemDefault() : ZoneId.of(value);
    }

    public static synchronized String time() {
        load();
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern(use24Hour ? "HH:mm" : "h:mm a");
        return ZonedDateTime.now(zone()).plusMinutes(offsetMinutes).format(formatter);
    }

    public static synchronized String date() {
        load();
        return ZonedDateTime.now(zone()).plusMinutes(offsetMinutes)
                .format(DateTimeFormatter.ofPattern("EEEE, MMMM d"));
    }

    public static synchronized String zoneLabel() {
        load();
        return "SYSTEM".equals(ZONES[zoneIndex]) ? "Device time zone" : ZONES[zoneIndex];
    }

    public static synchronized String formatLabel() {
        load();
        return use24Hour ? "24-hour clock" : "12-hour clock";
    }

    public static synchronized void cycleZone() {
        load();
        zoneIndex = (zoneIndex + 1) % ZONES.length;
        save();
    }

    public static synchronized void toggleFormat() {
        load();
        use24Hour = !use24Hour;
        save();
    }

    public static synchronized String offsetLabel() {
        load();
        if (offsetMinutes == 0) return "Device time";
        long hours = offsetMinutes / 60;
        long minutes = Math.abs(offsetMinutes % 60);
        String sign = offsetMinutes > 0 ? "+" : "-";
        return sign + Math.abs(hours) + "h " + minutes + "m";
    }

    public static synchronized void adjustMinutes(long delta) {
        load();
        offsetMinutes = Math.max(-7L * 24L * 60L,
                Math.min(7L * 24L * 60L, offsetMinutes + delta));
        save();
    }

    public static synchronized void resetOffset() {
        load();
        offsetMinutes = 0;
        save();
    }

    private static void save() {
        Properties properties = new Properties();
        properties.setProperty("clock.24hour", Boolean.toString(use24Hour));
        properties.setProperty("clock.zone", ZONES[zoneIndex]);
        properties.setProperty("clock.offsetMinutes", Long.toString(offsetMinutes));
        try (FileOutputStream output = new FileOutputStream(settingsFile())) {
            properties.store(output, "Minecraft Phone settings");
        } catch (Exception ignored) {
        }
    }
}
