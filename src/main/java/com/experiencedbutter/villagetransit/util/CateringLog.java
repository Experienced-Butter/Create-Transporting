package com.experiencedbutter.villagetransit.util;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.config.VTConfig;
import net.neoforged.fml.loading.FMLPaths;

import java.time.format.DateTimeFormatter;

/**
 * Catering record logger. Each category is enabled by its own {@code debug.*} config option; enabled records are
 * written to the main log and (when {@code debug.separateCateringLogFile} is on) appended to a dedicated file in
 * the game's logs folder (default {@code logs/create_village_transit.log}).
 */
public final class CateringLog {

    private static final Object LOCK = new Object();
    private static final DateTimeFormatter TIMESTAMP_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static java.io.BufferedWriter writer;
    private static boolean headerWritten;

    private CateringLog() {
    }

    public static void feeding(String message) {
        emit("FEED", VTConfig.debugLogCateringFeeding(), message);
    }

    public static void refill(String message) {
        emit("REFILL", VTConfig.debugLogCateringRefill(), message);
    }

    public static void conversion(String message) {
        emit("CONVERT", VTConfig.debugLogCateringConversion(), message);
    }

    /** Writes a session header to the dedicated file so the file exists even before the first event. */
    public static void sessionStart() {
        if (!VTConfig.debugCateringSeparateLog()) {
            return;
        }
        writeToFile("---- session start (feeding=" + VTConfig.debugLogCateringFeeding()
                + " refill=" + VTConfig.debugLogCateringRefill()
                + " conversion=" + VTConfig.debugLogCateringConversion() + ") ----");
    }

    private static void emit(String category, boolean enabled, String message) {
        if (!enabled) {
            return;
        }
        String line = "[" + category + "] " + message;
        if (VTConfig.debugCateringSeparateLog()) {
            writeToFile(line);
        } else {
            try {
                CreateVillageTransit.LOGGER.info("[catering] {}", line);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void writeToFile(String line) {
        if (!VTConfig.debugCateringSeparateLog()) {
            return;
        }
        synchronized (LOCK) {
            try {
                if (writer == null) {
                    java.nio.file.Path dir = FMLPaths.GAMEDIR.get().resolve("logs");
                    java.nio.file.Files.createDirectories(dir);
                    java.nio.file.Path file = dir.resolve(safeFileName(VTConfig.debugCateringLogFileName()));
                    writer = java.nio.file.Files.newBufferedWriter(file, java.nio.charset.StandardCharsets.UTF_8,
                            java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
                }
                if (!headerWritten) {
                    headerWritten = true;
                    writer.write("==== Create: Village Transit catering log "
                            + java.time.LocalDateTime.now().format(TIMESTAMP_FORMAT) + " ====");
                    writer.newLine();
                }
                writer.write("[" + java.time.LocalDateTime.now().format(TIMESTAMP_FORMAT) + "] " + line);
                writer.newLine();
                writer.flush();
            } catch (Throwable ignored) {
            }
        }
    }

    private static String safeFileName(String name) {
        if (name == null) {
            return "create_village_transit.log";
        }
        String cleaned = name.replaceAll("[^a-zA-Z0-9._-]", "_");
        return cleaned.isEmpty() ? "create_village_transit.log" : cleaned;
    }

    /** Flushes and closes the dedicated file (called when a server stops). */
    public static void close() {
        synchronized (LOCK) {
            try {
                if (writer != null) {
                    writer.flush();
                    writer.close();
                }
            } catch (Throwable ignored) {
            }
            writer = null;
            headerWritten = false;
        }
    }
}
