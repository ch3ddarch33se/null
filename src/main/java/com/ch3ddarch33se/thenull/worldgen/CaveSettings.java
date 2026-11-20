package com.ch3ddarch33se.thenull.worldgen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Cave tuning from {@code config/thenull-caves.json}, read once per launch
 * and validated at mod initialization. Changing it affects only chunks
 * generated afterwards, so existing worlds will show seams.
 */
public record CaveSettings(double cavernScale, double wallLichen, double floorLichen) {
    public static final CaveSettings DEFAULT = new CaveSettings(1.12, 0.55, 0.20);
    private static final String FILE_NAME = "thenull-caves.json";
    private static CaveSettings loaded;

    public CaveSettings {
        if (!Double.isFinite(cavernScale) || cavernScale < .7 || cavernScale > 1.25
            || !Double.isFinite(wallLichen) || wallLichen < 0 || wallLichen > 1
            || !Double.isFinite(floorLichen) || floorLichen < 0 || floorLichen > 1) {
            throw new IllegalArgumentException("Cavern scale must be 0.7..1.25; lichen densities 0..1");
        }
    }

    public static synchronized CaveSettings load() {
        if (loaded != null) return loaded;
        var file = FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
        if (!Files.exists(file)) return loaded = DEFAULT;
        try (var reader = Files.newBufferedReader(file)) {
            JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
            return loaded = new CaveSettings(
                number(json, "cavern_scale", DEFAULT.cavernScale),
                number(json, "wall_lichen", DEFAULT.wallLichen),
                number(json, "floor_lichen", DEFAULT.floorLichen));
        } catch (Exception error) {
            throw new IllegalStateException("Invalid " + file + ": " + error.getMessage(), error);
        }
    }

    private static double number(JsonObject json, String key, double fallback) {
        return json.has(key) ? json.get(key).getAsDouble() : fallback;
    }
}
