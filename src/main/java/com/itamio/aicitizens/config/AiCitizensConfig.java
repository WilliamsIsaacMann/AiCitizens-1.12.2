package com.itamio.aicitizens.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.itamio.aicitizens.ai.ProviderCatalog;
import com.itamio.aicitizens.ai.ProviderCatalog.Provider;
import com.itamio.aicitizens.ai.ProviderCatalog.WireFormat;
import net.minecraftforge.common.config.Configuration;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Forge config (`config/aicitizens.cfg`) plus environment fallbacks for the API key. */
public final class AiCitizensConfig {
    public static final String GO_URL = "https://opencode.ai/inference/go/openai/v1";
    public static final String ZEN_URL = "https://opencode.ai/zen/v1";
    public static final String DEFAULT_BASE_URL = GO_URL;
    /** Free OpenCode Go default model. */
    public static final String DEFAULT_MODEL = "beam-contributor";
    /** Model id used by Ai Citizens 1.0.0; migrated automatically. */
    public static final String LEGACY_DEFAULT_MODEL = "subq-savant-1.4-free";

    public static Configuration config;

    public static String apiKey = "";
    public static String provider = "opencode-go";
    /** Empty = the selected provider preset's URL. Non-empty overrides it (custom providers). */
    public static String baseUrl = "";
    public static String model = DEFAULT_MODEL;
    public static String reasoningEffort = "high";
    public static int timeoutSeconds = 120;
    public static int permissionLevel = 0;
    public static int maxCitizens = 12;
    public static int protectRadius = 8;
    public static int movementSampleTicks = 10;
    public static int snapshotRadius = 24;
    public static int maxRegionVolume = 4_000_000;
    public static int maxRecordingEvents = 250_000;
    public static boolean copyOwnerSkin = true;
    public static double variationMultiplier = 1.0D;
    public static boolean debug = false;

    // --- AI citizen programmer ---
    public static int aiMaxSteps = 30;
    public static int aiTaskTimeoutSeconds = 180;
    public static boolean showToolResults = false;

    // --- economy + scripts ---
    public static float spawnEggPrice = 6000.0F;
    public static float startingMoney = 10000.0F;
    public static int maxScriptDigVolume = 64_000;
    public static int maxPromptLength = 8000;

    private static final String AI = "ai";
    private static final String GENERAL = "general";
    private static final String CITIZENS = "citizens";
    private static final String RECORDING = "recording";
    private static final String PROGRAMMER = "programmer";
    private static final String ECONOMY = "economy";

    private AiCitizensConfig() {
    }

    public static void load(File file) {
        config = new Configuration(file);
        config.load();
        apiKey = config.getString("apiKey", AI, "",
                "API key for the endpoint. Empty = AICITIZENS_API_KEY / OPENCODE_API_KEY / OPENCODE_ZEN_API_KEY env var, then the opencode account on this machine, then the public free-tier key. Never commit a key.");
        provider = config.getString("provider", AI, "opencode-go",
                "Provider id from the built-in catalog (opencode-go, opencode, zen, openai, anthropic, google, deepseek, zai, zhipuai, cline-pass, groq, mistral, xai, moonshotai, openrouter, ollama-cloud, ollama-local, lmstudio) or custom. The free OpenCode Go default is beam-contributor.");
        baseUrl = config.getString("baseUrl", AI, "",
                "Base URL override. Empty = the selected provider's built-in URL. Used for custom providers.");
        // Migrate the old 1.0.x defaults (stored the go URL and the old model as explicit values).
        if (GO_URL.equals(baseUrl) || ZEN_URL.equals(baseUrl)) {
            baseUrl = "";
            config.get(AI, "baseUrl", "").set("");
        }
        model = config.getString("model", AI, DEFAULT_MODEL,
                "Model id sent to the endpoint. Free OpenCode Go default: beam-contributor.");
        if (LEGACY_DEFAULT_MODEL.equals(model) || LEGACY_DEFAULT_MODEL.equals(model.trim())) {
            model = DEFAULT_MODEL;
            config.get(AI, "model", DEFAULT_MODEL).set(model);
        }
        reasoningEffort = config.getString("reasoningEffort", AI, "high",
                "reasoning_effort sent when the endpoint supports it. Empty = do not send.");
        timeoutSeconds = config.getInt("timeoutSeconds", AI, 120, 10, 600, "HTTP timeout for AI requests.");
        permissionLevel = config.getInt("permissionLevel", GENERAL, 0, 0, 4, "Permission level required for /aic commands.");
        maxPromptLength = config.getInt("maxPromptLength", GENERAL, 8000, 100, 32000, "Longest chat message / prompt accepted.");
        maxCitizens = config.getInt("maxCitizens", CITIZENS, 12, 1, 64, "Maximum simultaneously spawned citizens.");
        protectRadius = config.getInt("protectRadius", CITIZENS, 8, 0, 64,
                "Autonomous profile citizens will not break blocks this close to a real (non-citizen) player. Explicit AI/script commands may dig near the player.");
        variationMultiplier = config.getFloat("variationMultiplier", CITIZENS, 1.0F, 0.0F, 3.0F,
                "Scales all behavior variation. 0 = exact replay, 1 = the profile's own variation.");
        copyOwnerSkin = config.getBoolean("copyOwnerSkin", CITIZENS, true,
                "Copy the spawning player's skin texture onto a new citizen.");
        movementSampleTicks = config.getInt("movementSampleTicks", RECORDING, 10, 1, 100, "Ticks between movement samples while recording.");
        snapshotRadius = config.getInt("snapshotRadius", RECORDING, 24, 4, 64,
                "Horizontal radius of the world snapshot captured when a recording stops.");
        maxRegionVolume = config.getInt("maxRegionVolume", RECORDING, 4_000_000, 1000, 50_000_000,
                "Largest allowed work region (in blocks) that a generalized profile may reference.");
        maxRecordingEvents = config.getInt("maxRecordingEvents", RECORDING, 250_000, 1000, 5_000_000,
                "Safety cap on events kept in one recording.");
        aiMaxSteps = config.getInt("aiMaxSteps", PROGRAMMER, 30, 0, 1000,
                "Maximum model turns for one /aic ai instruction. 0 = unlimited.");
        aiTaskTimeoutSeconds = config.getInt("aiTaskTimeoutSeconds", PROGRAMMER, 180, 10, 3600,
                "How long the AI waits for one citizen command (walk/dig/place...) before it gets a timeout result.");
        showToolResults = config.getBoolean("showToolResults", PROGRAMMER, false,
                "Show a one-line command result to the player after each AI command.");
        spawnEggPrice = config.getFloat("spawnEggPrice", ECONOMY, 6000.0F, 0.0F, 1_000_000.0F,
                "Price of one Citizen Spawn Egg when the built-in wallet is used (with the Shop mod the Shop price engine decides).");
        startingMoney = config.getFloat("startingMoney", ECONOMY, 10000.0F, 0.0F, 100_000_000.0F,
                "Starting balance in the built-in wallet when the Shop mod is not installed.");
        maxScriptDigVolume = config.getInt("maxScriptDigVolume", PROGRAMMER, 64_000, 1000, 1_000_000,
                "Largest block volume one digfromto/dig command may cover.");
        debug = config.getBoolean("debug", GENERAL, false, "Verbose logging.");
        if (config.hasChanged()) {
            config.save();
        }
    }

    /** The provider preset for the current provider id (never null; unknown ids map to custom). */
    public static Provider providerPreset() {
        return ProviderCatalog.get(provider);
    }

    /** The wire format used to speak to the current provider (custom follows the base URL heuristics). */
    public static WireFormat wireFormat() {
        return wireFormatFor(provider, resolveBaseUrl());
    }

    public static WireFormat wireFormatFor(String providerId, String url) {
        Provider preset = ProviderCatalog.get(providerId);
        if (ProviderCatalog.CUSTOM_ID.equals(preset.id)) {
            return guessWireFormat(url);
        }
        return preset.wire;
    }

    private static WireFormat guessWireFormat(String url) {
        String lower = url == null ? "" : url.toLowerCase();
        if (lower.contains("anthropic") || lower.contains("/messages")) {
            return WireFormat.ANTHROPIC;
        }
        if (lower.contains("generativelanguage") || lower.contains("gemini") || lower.contains(":generatecontent")) {
            return WireFormat.GEMINI;
        }
        return WireFormat.OPENAI;
    }

    /**
     * Resolves the key in order: config, AICITIZENS_API_KEY, OPENCODE_API_KEY,
     * OPENCODE_ZEN_API_KEY, the opencode CLI account file, then the public free tier.
     */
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
        String account = readOpencodeAccountKey();
        if (account != null && !account.isEmpty()) {
            return account;
        }
        return "public";
    }

    public static boolean hasApiKey() {
        return !"public".equals(resolveApiKey());
    }

    private static String readOpencodeAccountKey() {
        try {
            String home = System.getProperty("user.home", "");
            String os = System.getProperty("os.name", "").toLowerCase();
            String[] candidates;
            if (os.contains("win")) {
                String appData = System.getenv("APPDATA");
                candidates = new String[] {(appData == null ? home : appData) + "/opencode/auth.json"};
            } else if (os.contains("mac")) {
                candidates = new String[] {home + "/Library/Application Support/opencode/auth.json", home + "/.local/share/opencode/auth.json"};
            } else {
                String dataHome = System.getenv("XDG_DATA_HOME");
                candidates = new String[] {(dataHome == null ? home + "/.local/share" : dataHome) + "/opencode/auth.json"};
            }
            for (String candidate : candidates) {
                File file = new File(candidate);
                if (!file.isFile()) {
                    continue;
                }
                JsonObject root = new JsonParser().parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)).getAsJsonObject();
                if (root.has("opencode-go") && root.get("opencode-go").isJsonObject()) {
                    JsonObject entry = root.getAsJsonObject("opencode-go");
                    if (entry.has("key") && !entry.get("key").isJsonNull()) {
                        return entry.get("key").getAsString();
                    }
                }
                if (root.has("opencode") && root.get("opencode").isJsonObject()) {
                    JsonObject entry = root.getAsJsonObject("opencode");
                    if (entry.has("key") && !entry.get("key").isJsonNull()) {
                        return entry.get("key").getAsString();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static String resolveBaseUrl() {
        String override = baseUrl == null ? "" : baseUrl.trim();
        if (!override.isEmpty()) {
            return override;
        }
        Provider preset = providerPreset();
        if (preset.baseUrl != null && !preset.baseUrl.trim().isEmpty()) {
            return preset.baseUrl.trim();
        }
        if ("zen".equals(provider)) {
            return ZEN_URL;
        }
        return DEFAULT_BASE_URL;
    }

    public static String resolveModel() {
        String value = model == null ? "" : model.trim();
        if (!value.isEmpty()) {
            return value;
        }
        String preset = providerPreset().defaultModel;
        return preset == null ? "" : preset;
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
            case "provider":
                provider = value == null || value.trim().isEmpty() ? "opencode-go" : value.trim();
                if (!ProviderCatalog.exists(provider)) {
                    provider = ProviderCatalog.CUSTOM_ID;
                }
                config.get(AI, "provider", "opencode-go").set(provider);
                break;
            case "baseUrl":
                baseUrl = value == null ? "" : value.trim();
                config.get(AI, "baseUrl", "").set(baseUrl);
                break;
            case "model":
                model = value == null ? "" : value.trim();
                config.get(AI, "model", DEFAULT_MODEL).set(model);
                break;
            case "reasoningEffort":
                reasoningEffort = value == null ? "" : value.trim();
                config.get(AI, "reasoningEffort", "high").set(reasoningEffort);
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
