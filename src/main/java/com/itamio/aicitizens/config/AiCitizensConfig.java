package com.itamio.aicitizens.config;

import net.minecraftforge.common.config.Configuration;

import java.io.File;

/** Forge config (`config/aicitizens.cfg`) plus environment fallbacks for the API key. */
public final class AiCitizensConfig {
    public static final String DEFAULT_BASE_URL = "https://opencode.ai/inference/go/openai/v1";
    public static final String DEFAULT_MODEL = "subq-savant-1.4-free";

    public static Configuration config;

    public static String apiKey = "";
    public static String baseUrl = DEFAULT_BASE_URL;
    public static String model = DEFAULT_MODEL;
    public static int timeoutSeconds = 120;
    public static int permissionLevel = 2;
    public static int maxCitizens = 12;
    public static int protectRadius = 8;
    public static int movementSampleTicks = 10;
    public static int snapshotRadius = 24;
    public static int maxRegionVolume = 4_000_000;
    public static int maxRecordingEvents = 250_000;
    public static boolean copyOwnerSkin = true;
    public static double variationMultiplier = 1.0D;
    public static boolean debug = false;

    private static final String AI = "ai";
    private static final String GENERAL = "general";
    private static final String CITIZENS = "citizens";
    private static final String RECORDING = "recording";

    private AiCitizensConfig() {
    }

    public static void load(File file) {
        config = new Configuration(file);
        config.load();
        apiKey = config.getString("apiKey", AI, "",
                "API key for the OpenAI-compatible endpoint. Empty = AICITIZENS_API_KEY / OPENCODE_API_KEY / OPENCODE_ZEN_API_KEY env var. Never commit a key.");
        baseUrl = config.getString("baseUrl", AI, DEFAULT_BASE_URL,
                "OpenAI-compatible base URL (for example https://opencode.ai/inference/go/openai/v1, https://api.openai.com/v1, http://localhost:1234/v1).");
        model = config.getString("model", AI, DEFAULT_MODEL, "Model id sent to the endpoint.");
        timeoutSeconds = config.getInt("timeoutSeconds", AI, 120, 10, 600, "HTTP timeout for AI requests.");
        permissionLevel = config.getInt("permissionLevel", GENERAL, 2, 0, 4, "Permission level required for /aic commands.");
        maxCitizens = config.getInt("maxCitizens", CITIZENS, 12, 1, 64, "Maximum simultaneously spawned citizens.");
        protectRadius = config.getInt("protectRadius", CITIZENS, 8, 0, 64,
                "Citizens will not break blocks this close to a real (non-citizen) player.");
        variationMultiplier = config.getFloat("variationMultiplier", CITIZENS, 1.0F, 0.0F, 3.0F,
                "Scales all behavior variation. 0 = exact replay, 1 = the profile's own variation.");
        copyOwnerSkin = config.getBoolean("copyOwnerSkin", CITIZENS, true,
                "Copy the recording owner's skin texture onto citizens (falls back to the default skin).");
        movementSampleTicks = config.getInt("movementSampleTicks", RECORDING, 10, 1, 100, "Ticks between movement samples while recording.");
        snapshotRadius = config.getInt("snapshotRadius", RECORDING, 24, 4, 64,
                "Horizontal radius of the world snapshot captured when a recording stops.");
        maxRegionVolume = config.getInt("maxRegionVolume", RECORDING, 4_000_000, 1000, 50_000_000,
                "Largest allowed work region (in blocks) that a generalized profile may reference.");
        maxRecordingEvents = config.getInt("maxRecordingEvents", RECORDING, 250_000, 1000, 5_000_000,
                "Safety cap on events kept in one recording.");
        debug = config.getBoolean("debug", GENERAL, false, "Verbose logging.");
        if (config.hasChanged()) {
            config.save();
        }
    }

    public static String resolveApiKey() {
        if (apiKey != null && !apiKey.trim().isEmpty()) {
            return apiKey.trim();
        }
        for (String name : new String[] {"AICITIZENS_API_KEY", "OPENCODE_API_KEY", "OPENCODE_ZEN_API_KEY"}) {
            String value = System.getenv(name);
            if (value != null && !value.trim().isEmpty()) {
                return value.trim();
            }
        }
        return "";
    }

    public static boolean hasApiKey() {
        return !resolveApiKey().isEmpty();
    }

    public static String resolveBaseUrl() {
        return baseUrl == null || baseUrl.trim().isEmpty() ? DEFAULT_BASE_URL : baseUrl.trim();
    }

    public static String resolveModel() {
        return model == null || model.trim().isEmpty() ? DEFAULT_MODEL : model.trim();
    }

    /** Persists a single command-editable value. */
    public static void set(String key, String value) {
        if (config == null) {
            return;
        }
        switch (key) {
            case "apiKey":
                apiKey = value == null ? "" : value.trim();
                config.get(AI, "apiKey", "").set(apiKey);
                break;
            case "baseUrl":
                baseUrl = value == null ? "" : value.trim();
                config.get(AI, "baseUrl", DEFAULT_BASE_URL).set(baseUrl);
                break;
            case "model":
                model = value == null ? "" : value.trim();
                config.get(AI, "model", DEFAULT_MODEL).set(model);
                break;
            case "variationMultiplier":
                try {
                    variationMultiplier = Math.max(0.0D, Math.min(3.0D, Double.parseDouble(value)));
                    config.get(CITIZENS, "variationMultiplier", 1.0D).set(variationMultiplier);
                } catch (NumberFormatException ignored) {
                }
                break;
            default:
                return;
        }
        config.save();
    }
}
