package com.itamio.aicitizens.generalization;

import com.itamio.aicitizens.AiCitizensMod;
import com.itamio.aicitizens.ai.AiClient;
import com.itamio.aicitizens.ai.AiPrompts;
import com.itamio.aicitizens.citizen.NameGenerator;
import com.itamio.aicitizens.config.AiCitizensConfig;
import com.itamio.aicitizens.recording.RecordingData;
import com.itamio.aicitizens.recording.RecordingManager;
import com.itamio.aicitizens.recording.RecordingSummarizer;
import com.itamio.aicitizens.util.JsonFiles;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.TextComponentString;

import java.io.File;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Orchestrates recording -> behavior profile: builds the prompt, calls the model
 * off-thread, validates the reply and always falls back to the local generalizer.
 */
public final class Generalizer {
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "AiCitizens-Generalizer");
        thread.setDaemon(true);
        return thread;
    });

    private Generalizer() {
    }

    public static void generalize(MinecraftServer server, ICommandSender sender, String recordingId, String descriptionOverride) {
        RecordingData data = RecordingManager.load(server, recordingId);
        if (data == null) {
            sender.sendMessage(new TextComponentString("\u00a7c[Ai Citizens] No recording named " + recordingId + "."));
            return;
        }
        String description = descriptionOverride == null || descriptionOverride.trim().isEmpty()
                ? data.description : descriptionOverride.trim();
        if (description == null || description.trim().isEmpty()) {
            description = "generalize what I did";
        }
        Set<String> taken = new HashSet<String>(Arrays.asList(server.getPlayerList().getOnlinePlayerNames()));
        sender.sendMessage(new TextComponentString("\u00a7b[Ai Citizens] \u00a77Generalizing recording \u00a7f" + recordingId + "\u00a77..."));

        final String finalDescription = description;
        EXEC.submit(() -> {
            BehaviorProfile profile = null;
            String source;
            try {
                if (AiCitizensConfig.hasApiKey()) {
                    try {
                        profile = fromAi(server, data, finalDescription, taken);
                        source = "AI (" + AiCitizensConfig.resolveModel() + ")";
                    } catch (Throwable failure) {
                        source = "local fallback (" + AiClient.sanitize(failure.getMessage(), AiCitizensConfig.resolveApiKey()) + ")";
                    }
                } else {
                    source = "local (no API key configured)";
                }
                if (profile == null) {
                    profile = LocalGeneralizer.derive(data, finalDescription, uniqueProfileId(server, LocalGeneralizer.nameFrom(finalDescription)),
                            new Random());
                }
                if (profile.namePool == null || profile.namePool.isEmpty()) {
                    profile.namePool = NameGenerator.pool(new Random(), taken, 8);
                }
                File file = new File(RecordingManager.profilesDir(server), profile.id + ".json");
                JsonFiles.write(file, profile);
                notify(server, sender, "\u00a7a[Ai Citizens] Saved profile \u00a7f" + profile.id + "\u00a7a via " + source
                        + ". Spawn it with \u00a7f/aic spawn " + profile.id);
            } catch (Throwable failure) {
                AiCitizensMod.logger.error("Generalization failed", failure);
                notify(server, sender, "\u00a7c[Ai Citizens] Generalization failed: "
                        + AiClient.sanitize(failure.getMessage(), AiCitizensConfig.resolveApiKey()));
            }
        });
    }

    private static BehaviorProfile fromAi(MinecraftServer server, RecordingData data, String description, Set<String> taken) throws Exception {
        RecordingSummarizer.Summary summary = RecordingSummarizer.summarize(data);
        String snapshot = data.snapshot == null ? "{}" : JsonFiles.GSON.toJson(data.snapshot);
        AiClient client = new AiClient(AiCitizensConfig.resolveBaseUrl(), AiCitizensConfig.resolveApiKey(),
                AiCitizensConfig.resolveModel(), AiCitizensConfig.timeoutSeconds * 1000);
        String reply = client.chat(AiPrompts.system(), AiPrompts.user(description, summary.toJson(), snapshot,
                AiCitizensConfig.maxRegionVolume));
        String json = AiClient.extractJsonObject(reply);
        if (json == null) {
            throw new IllegalStateException("model reply contained no JSON object");
        }
        BehaviorProfile profile = BehaviorProfile.fromJson(json);
        if (profile == null) {
            throw new IllegalStateException("model JSON could not be parsed into a profile");
        }
        profile.id = uniqueProfileId(server, profile.name == null || profile.name.isEmpty()
                ? LocalGeneralizer.nameFrom(description) : profile.name);
        profile.owner = data.owner;
        if (profile.createdAt == null || profile.createdAt.isEmpty()) {
            profile.createdAt = Instant.now().toString();
        }
        if (profile.home == null) {
            profile.home = new BehaviorProfile.Location(data.startX, data.startY, data.startZ, data.dim);
        }
        List<String> warnings = profile.repair(AiCitizensConfig.maxRegionVolume);
        List<String> errors = profile.validate(AiCitizensConfig.maxRegionVolume);
        if (!errors.isEmpty()) {
            throw new IllegalStateException("profile validation: " + errors);
        }
        if (!warnings.isEmpty()) {
            AiCitizensMod.logger.info("Profile repairs for {}: {}", profile.id, warnings);
        }
        if (profile.namePool.isEmpty()) {
            profile.namePool = NameGenerator.pool(new Random(), taken, 8);
        }
        return profile;
    }

    public static String uniqueProfileId(MinecraftServer server, String base) {
        String slug = (base == null ? "profile" : base).toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (slug.isEmpty()) {
            slug = "profile";
        }
        if (slug.length() > 40) {
            slug = slug.substring(0, 40);
        }
        File dir = RecordingManager.profilesDir(server);
        String candidate = slug;
        int suffix = 2;
        while (new File(dir, candidate + ".json").isFile()) {
            candidate = slug + "_" + suffix++;
        }
        return candidate;
    }

    public static BehaviorProfile loadProfile(MinecraftServer server, String id) {
        if (id == null || !id.matches("[a-z0-9_-]+")) {
            return null;
        }
        File file = new File(RecordingManager.profilesDir(server), id + ".json");
        if (!file.isFile()) {
            return null;
        }
        try {
            return JsonFiles.read(file, BehaviorProfile.class);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static List<String> listProfiles(MinecraftServer server) {
        List<String> ids = new ArrayList<String>();
        File[] files = RecordingManager.profilesDir(server).listFiles();
        if (files == null) {
            return ids;
        }
        for (File file : files) {
            if (file.isFile() && file.getName().endsWith(".json")) {
                ids.add(file.getName().substring(0, file.getName().length() - 5));
            }
        }
        ids.sort(String::compareTo);
        return ids;
    }

    private static void notify(MinecraftServer server, ICommandSender sender, String text) {
        server.addScheduledTask(() -> sender.sendMessage(new TextComponentString(text)));
    }
}
