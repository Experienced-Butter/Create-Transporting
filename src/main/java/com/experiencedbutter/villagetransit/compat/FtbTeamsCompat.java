package com.experiencedbutter.villagetransit.compat;

import net.neoforged.fml.ModList;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;

/**
 * Optional FTB Teams bridge (reflection only, no hard dependency). Every entry point degrades
 * to "no team" when FTB Teams is absent or its API differs from the probed version.
 */
public final class FtbTeamsCompat {

    private static final String API_CLASS = "dev.ftb.mods.ftbteams.api.FTBTeamsAPI";

    private FtbTeamsCompat() {
    }

    public static boolean available() {
        try {
            return ModList.get() != null && ModList.get().isLoaded("ftbteams");
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Returns the player's team id, or an empty string when unavailable/unlinked. */
    public static String teamId(UUID playerId) {
        if (playerId == null || !available()) {
            return "";
        }
        try {
            Class<?> apiClass = Class.forName(API_CLASS);
            Object api = apiClass.getMethod("api").invoke(null);
            Object manager = apiClass.getMethod("getManager").invoke(api);
            if (manager == null) {
                return "";
            }
            Object result = invokeLookup(manager, playerId);
            Object team = result;
            if (result instanceof Optional<?> optional) {
                if (optional.isEmpty()) {
                    return "";
                }
                team = optional.get();
            }
            if (team == null) {
                return "";
            }
            Method getId = team.getClass().getMethod("getId");
            Object id = getId.invoke(team);
            return id == null ? "" : String.valueOf(id);
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static Object invokeLookup(Object manager, UUID playerId) throws Exception {
        for (String name : new String[]{"getTeamForPlayerID", "getPlayerTeamForPlayerID"}) {
            try {
                Method method = manager.getClass().getMethod(name, UUID.class);
                return method.invoke(manager, playerId);
            } catch (NoSuchMethodException ignored) {
                // try next known API spelling
            }
        }
        return null;
    }

    public static boolean sameTeam(UUID a, UUID b) {
        String teamA = teamId(a);
        if (teamA.isEmpty()) {
            return false;
        }
        return teamA.equals(teamId(b));
    }
}
