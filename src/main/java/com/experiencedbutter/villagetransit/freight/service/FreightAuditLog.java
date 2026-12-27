package com.experiencedbutter.villagetransit.freight.service;

import com.experiencedbutter.villagetransit.CreateVillageTransit;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.Instant;

/** Append-only independent audit log for freight wallet settlement events. */
public final class FreightAuditLog {

    public static final String FILE_NAME = "create_village_transit-freight-settlement.log";

    private FreightAuditLog() {
    }

    public static Path filePath() {
        return Paths.get("logs", FILE_NAME);
    }

    public static synchronized void write(String event, String details) {
        String line = Instant.now() + " | " + event + " | " + (details == null ? "" : details) + System.lineSeparator();
        try {
            Path path = filePath();
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            Files.writeString(path, line, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception e) {
            CreateVillageTransit.LOGGER.warn("[freight] failed to write settlement audit log: {}", e.getMessage());
        }
    }
}
