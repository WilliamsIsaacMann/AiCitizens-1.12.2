package com.itamio.aicitizens.generalization;

import com.itamio.aicitizens.citizen.NameGenerator;
import com.itamio.aicitizens.recording.RecordingData;
import com.itamio.aicitizens.recording.RecordingSummarizer;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Deterministic generalization used when no AI endpoint is configured (and as the
 * fallback when the model reply fails validation). Pure Java, unit-testable.
 */
public final class LocalGeneralizer {
    private LocalGeneralizer() {
    }

    public static BehaviorProfile derive(RecordingData data, String description, String profileId, Random random) {
        BehaviorProfile profile = new BehaviorProfile();
        profile.id = profileId;
        profile.owner = data == null ? "" : data.owner;
        profile.description = description == null ? "" : description.trim();
        profile.name = nameFrom(profile.description);
        profile.createdAt = Instant.now().toString();
        profile.notes = "Derived locally from the recording. Configure an AI endpoint for semantic generalization.";

        RecordingSummarizer.Summary summary = RecordingSummarizer.summarize(data);
        int dim = data == null ? 0 : data.dim;
        double startX = data == null ? 0 : data.startX;
        double startY = data == null ? 64 : data.startY;
        double startZ = data == null ? 0 : data.startZ;

        profile.home = new BehaviorProfile.Location(startX, startY, startZ, dim);

        int[] area = summary.workArea;
        BehaviorProfile.Region work = new BehaviorProfile.Region("work_area",
                area[0], area[1], area[2], area[3], area[4], area[5], dim);
        profile.regions.add(work);
        profile.regions.add(new BehaviorProfile.Region("home_area",
                (int) startX - 12, Math.max(0, (int) startY - 8), (int) startZ - 12,
                (int) startX + 12, Math.min(255, (int) startY + 8), (int) startZ + 12, dim));

        int totalMined = 0;
        for (Integer count : summary.blocksMined.values()) {
            totalMined += count == null ? 0 : count;
        }
        int perCycle = Math.max(8, Math.min(64, totalMined / 2));
        List<String> targets = new ArrayList<String>(summary.targetBlocks);
        if (targets.isEmpty()) {
            targets.add("minecraft:stone");
        }

        profile.goals.add(new BehaviorProfile.Goal("mine", work.name, targets, perCycle, 3, 0.25D));
        profile.goals.add(new BehaviorProfile.Goal("return_home", "", null, 1, 2, 0.1D));
        profile.goals.add(new BehaviorProfile.Goal("collect", "", null, 8, 1, 0.2D));

        profile.namePool = NameGenerator.pool(random == null ? new Random() : random, Collections.<String>emptySet(), 8);
        profile.pauseTicksMin = 20;
        profile.pauseTicksMax = 120;
        profile.variation = 0.25D;

        profile.repair(4_000_000);
        return profile;
    }

    /** "dug stone at the quarry" -> "Dug Stone At Quarry". */
    public static String nameFrom(String description) {
        if (description == null || description.trim().isEmpty()) {
            return "Learned Behavior";
        }
        String[] words = description.trim().split("\\s+");
        StringBuilder name = new StringBuilder();
        int used = 0;
        for (String word : words) {
            String clean = word.replaceAll("[^A-Za-z0-9]", "");
            if (clean.isEmpty()) {
                continue;
            }
            if (name.length() > 0) {
                name.append(' ');
            }
            name.append(Character.toUpperCase(clean.charAt(0)));
            if (clean.length() > 1) {
                name.append(clean.substring(1).toLowerCase(Locale.ROOT));
            }
            if (++used >= 5) {
                break;
            }
        }
        String result = name.length() == 0 ? "Learned Behavior" : name.toString();
        return result.length() > 48 ? result.substring(0, 48) : result;
    }
}
