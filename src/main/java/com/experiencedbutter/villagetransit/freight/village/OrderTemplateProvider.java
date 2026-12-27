package com.experiencedbutter.villagetransit.freight.village;

import java.util.List;

/**
 * Strategy that supplies the order templates for a village profile.
 *
 * <p>The default implementation is {@link DefaultOrderTemplates}. Custom
 * implementations can add modded professions, biomes or items; the generator
 * still applies its own safety filters on top of whatever is returned:</p>
 * <ul>
 *   <li>profession-scoped templates are ignored when the profile has 0 of that
 *       profession; biome-scoped templates are ignored when the profile's
 *       biome differs;</li>
 *   <li>entries whose item id is not in the {@link FreightCatalog} are dropped
 *       (unknown items never enter an order);</li>
 *   <li>an item that ends up sold by a generated supply order is removed from
 *       every demand pool, so a village never buys and sells the same item.</li>
 * </ul>
 *
 * <p>Implementations may therefore return either an already filtered list
 * (like {@link DefaultOrderTemplates}) or a broad list of all templates.</p>
 */
public interface OrderTemplateProvider {

    /** Templates describing what the village produces and can sell (kind {@link OrderKind#VILLAGE_SUPPLY}). */
    List<TradeTemplate> supplyTemplates(VillageEconomicProfile profile);

    /** Templates describing what the village needs and buys (kind {@link OrderKind#VILLAGE_PURCHASE}). */
    List<TradeTemplate> demandTemplates(VillageEconomicProfile profile);
}
