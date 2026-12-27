package com.experiencedbutter.villagetransit.freight.village;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * A data-driven pool of items one village offers or needs.
 *
 * <p>A template is scoped by {@code profession} (applies when the village has
 * at least one villager of that profession), by {@code biome} (applies when
 * the village's {@link BiomeCategory} matches) or is {@code generic} (daily
 * demand applying to every village regardless of profession/biome). Templates
 * returned by {@link OrderTemplateProvider#supplyTemplates} use
 * {@link OrderKind#VILLAGE_SUPPLY}; templates returned by
 * {@link OrderTemplateProvider#demandTemplates} use
 * {@link OrderKind#VILLAGE_PURCHASE}.</p>
 *
 * @param id         stable template id (e.g. {@code profession:farmer:supply})
 * @param kind       {@link OrderKind#VILLAGE_SUPPLY} or {@link OrderKind#VILLAGE_PURCHASE}
 * @param profession profession scope, or {@code null} for biome / generic templates
 * @param biome      biome scope, or {@code null} for profession / generic templates
 * @param generic    true for generic daily-demand templates (no profession/biome scope)
 * @param weight     base selection weight {@code >= 1}; the generator multiplies it
 *                   by the profession headcount (capped) for profession templates
 * @param entries    non-empty item pool with distinct item ids
 */
public record TradeTemplate(
        String id,
        OrderKind kind,
        VillageProfession profession,
        BiomeCategory biome,
        boolean generic,
        int weight,
        List<TemplateEntry> entries
) {
    public TradeTemplate {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("template id must not be blank");
        }
        id = id.trim();
        Objects.requireNonNull(kind, "kind");
        if (kind == OrderKind.VILLAGE_TO_VILLAGE) {
            throw new IllegalArgumentException("templates describe one village's supply or demand; "
                    + "village-to-village orders are matched by the generator");
        }
        if (profession == null && biome == null && !generic) {
            throw new IllegalArgumentException("template must be scoped by profession, biome or generic");
        }
        if (weight < 1) {
            throw new IllegalArgumentException("weight must be >= 1");
        }
        if (entries == null || entries.isEmpty()) {
            throw new IllegalArgumentException("template needs at least one entry");
        }
        Set<String> seen = new HashSet<>();
        for (TemplateEntry entry : entries) {
            if (entry == null) {
                throw new IllegalArgumentException("entry must not be null");
            }
            if (!seen.add(entry.itemId())) {
                throw new IllegalArgumentException("duplicate template entry for " + entry.itemId());
            }
        }
        entries = List.copyOf(entries);
    }
}
