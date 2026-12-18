package com.itamio.aicitizens.generalization;

import com.google.gson.Gson;
import com.itamio.aicitizens.citizen.NameGenerator;
import com.itamio.aicitizens.util.JsonFiles;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The reusable, recording-independent behavior recipe produced by the generalizer.
 * The LLM proposes it, Java validates it, the citizen brain executes it.
 * Pure data (Gson + JDK only) so it is unit-testable without Minecraft.
 */
public final class BehaviorProfile {
    public static final String SCHEMA_VERSION = "1";

    public String schemaVersion = SCHEMA_VERSION;
    public String id = "";
    public String name = "";
    public String description = "";
    public String owner = "";
    public String createdAt = "";
    public String notes = "";

    public Location home = new Location();
    public List<Region> regions = new ArrayList<Region>();
    public List<Goal> goals = new ArrayList<Goal>();
    public List<String> namePool = new ArrayList<String>();

    public int pauseTicksMin = 20;
    public int pauseTicksMax = 120;
    /** Global variation multiplier, 0 = exact replay, 1 = maximum bounded variation. */
    public double variation = 0.2D;

    public static final Set<String> ALLOWED_GOALS = new LinkedHashSet<String>(Arrays.asList(
            "mine", "collect", "patrol", "return_home", "place", "wait"));

    private static final Pattern ID_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9_-]{0,63}$");
    private static final Pattern BLOCK_PATTERN = Pattern.compile("^[a-z0-9_.-]+:[a-z0-9_./-]+(\\*)?$");

    public static final class Location {
        public double x = 0;
        public double y = 64;
        public double z = 0;
        public int dim = 0;

        public Location() {
        }

        public Location(double x, double y, double z, int dim) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.dim = dim;
        }
    }

    public static final class Region {
        public String name = "area";
        public int minX, minY, minZ;
        public int maxX, maxY, maxZ;
        public int dim = 0;

        public Region() {
        }

        public Region(String name, int minX, int minY, int minZ, int maxX, int maxY, int maxZ, int dim) {
            this.name = name;
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxY = maxY;
            this.maxZ = maxZ;
            this.dim = dim;
            normalize();
        }

        public void normalize() {
            if (minX > maxX) { int t = minX; minX = maxX; maxX = t; }
            if (minY > maxY) { int t = minY; minY = maxY; maxY = t; }
            if (minZ > maxZ) { int t = minZ; minZ = maxZ; maxZ = t; }
        }

        public long volume() {
            normalize();
            long dx = (long) maxX - minX + 1;
            long dy = (long) maxY - minY + 1;
            long dz = (long) maxZ - minZ + 1;
            return Math.max(0, dx) * Math.max(0, dy) * Math.max(0, dz);
        }

        public boolean contains(int x, int y, int z) {
            return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
        }

        public int centerX() {
            return (int) (((long) minX + maxX) / 2);
        }

        public int centerY() {
            return (int) (((long) minY + maxY) / 2);
        }

        public int centerZ() {
            return (int) (((long) minZ + maxZ) / 2);
        }

        public double centerDistanceSq(double x, double z) {
            double dx = x - centerX();
            double dz = z - centerZ();
            return dx * dx + dz * dz;
        }

        public Region copy() {
            return new Region(name, minX, minY, minZ, maxX, maxY, maxZ, dim);
        }
    }

    public static final class Goal {
        public String type = "wait";
        public String region = "";
        public List<String> targets = new ArrayList<String>();
        public int countPerCycle = 16;
        public int weight = 1;
        public double variation = 0.25D;

        public Goal() {
        }

        public Goal(String type, String region, List<String> targets, int countPerCycle, int weight, double variation) {
            this.type = type;
            this.region = region == null ? "" : region;
            this.targets = targets == null ? new ArrayList<String>() : new ArrayList<String>(targets);
            this.countPerCycle = countPerCycle;
            this.weight = weight;
            this.variation = variation;
        }

        public Goal copy() {
            return new Goal(type, region, targets, countPerCycle, weight, variation);
        }
    }

    /** Weighted random choice used by the citizen brain to vary its routine. */
    public Goal pickGoal(Random random) {
        int total = 0;
        for (Goal goal : goals) {
            total += Math.max(1, goal.weight);
        }
        if (total <= 0) {
            return null;
        }
        int roll = random.nextInt(total);
        for (Goal goal : goals) {
            roll -= Math.max(1, goal.weight);
            if (roll < 0) {
                return goal;
            }
        }
        return goals.get(goals.size() - 1);
    }

    public Region region(String name) {
        if (name == null) {
            return null;
        }
        for (Region region : regions) {
            if (name.equalsIgnoreCase(region.name)) {
                return region;
            }
        }
        return null;
    }

    public List<String> validate(int maxRegionVolume) {
        List<String> errors = new ArrayList<String>();
        if (!SCHEMA_VERSION.equals(schemaVersion)) {
            errors.add("unsupported schemaVersion " + schemaVersion);
        }
        if (id == null || !ID_PATTERN.matcher(id).matches()) {
            errors.add("invalid id");
        }
        if (name == null || name.trim().isEmpty() || name.length() > 80) {
            errors.add("invalid name");
        }
        if (home == null) {
            errors.add("missing home");
        } else if (!finite(home.x) || !finite(home.y) || !finite(home.z)
                || Math.abs(home.x) > 30000000 || Math.abs(home.z) > 30000000 || home.y < 0 || home.y > 255) {
            errors.add("home out of range");
        }
        if (regions == null || regions.isEmpty()) {
            errors.add("no regions");
        } else if (regions.size() > 32) {
            errors.add("too many regions");
        } else {
            Set<String> names = new HashSet<String>();
            for (Region region : regions) {
                if (region == null) {
                    errors.add("null region");
                    continue;
                }
                region.normalize();
                if (region.name == null || region.name.trim().isEmpty()) {
                    errors.add("region without name");
                } else if (!names.add(region.name.toLowerCase(Locale.ROOT))) {
                    errors.add("duplicate region " + region.name);
                }
                long volume = region.volume();
                if (volume <= 0) {
                    errors.add("empty region " + region.name);
                } else if (volume > maxRegionVolume) {
                    errors.add("region too large " + region.name + " (" + volume + ")");
                }
                if (Math.abs(region.minX) > 30000000 || Math.abs(region.maxX) > 30000000
                        || Math.abs(region.minZ) > 30000000 || Math.abs(region.maxZ) > 30000000
                        || region.minY < 0 || region.maxY > 255) {
                    errors.add("region out of range " + region.name);
                }
            }
        }
        if (goals == null || goals.isEmpty()) {
            errors.add("no goals");
        } else if (goals.size() > 32) {
            errors.add("too many goals");
        } else {
            for (Goal goal : goals) {
                if (goal == null || !ALLOWED_GOALS.contains(goal.type)) {
                    errors.add("bad goal type");
                    continue;
                }
                boolean needsRegion = "mine".equals(goal.type) || "place".equals(goal.type) || "patrol".equals(goal.type);
                if (needsRegion && region(goal.region) == null) {
                    errors.add("goal references missing region " + goal.region);
                }
                if (("mine".equals(goal.type) || "place".equals(goal.type)) && (goal.targets == null || goal.targets.isEmpty())) {
                    errors.add("goal without targets");
                }
                if (goal.targets != null) {
                    for (String target : goal.targets) {
                        if (target == null || !BLOCK_PATTERN.matcher(target.toLowerCase(Locale.ROOT)).matches()) {
                            errors.add("bad target " + target);
                        }
                    }
                }
                if (goal.countPerCycle < 1 || goal.countPerCycle > 4096) {
                    errors.add("goal count out of range");
                }
                if (goal.weight < 1 || goal.weight > 100) {
                    errors.add("goal weight out of range");
                }
                if (goal.variation < 0 || goal.variation > 1) {
                    errors.add("goal variation out of range");
                }
            }
        }
        if (namePool == null) {
            errors.add("namePool missing");
        } else {
            for (String candidate : namePool) {
                if (!NameGenerator.isNatural(candidate)) {
                    errors.add("unnatural name " + candidate);
                }
            }
        }
        if (pauseTicksMin < 0 || pauseTicksMax < pauseTicksMin || pauseTicksMax > 20000) {
            errors.add("pause range invalid");
        }
        if (variation < 0 || variation > 1) {
            errors.add("variation out of range");
        }
        return errors;
    }

    /**
     * Clamps/drops model output into a safe executable shape and returns what was
     * repaired. Always run before validate() on AI output.
     */
    public List<String> repair(int maxRegionVolume) {
        List<String> warnings = new ArrayList<String>();
        if (schemaVersion == null || !SCHEMA_VERSION.equals(schemaVersion)) {
            schemaVersion = SCHEMA_VERSION;
        }
        if (id == null || !ID_PATTERN.matcher(id).matches()) {
            id = slugify(name == null || name.isEmpty() ? "learned_behavior" : name);
            warnings.add("replaced id with " + id);
        }
        if (name == null || name.trim().isEmpty()) {
            name = "Learned Behavior";
            warnings.add("defaulted name");
        }
        if (name.length() > 80) {
            name = name.substring(0, 80);
        }
        if (home == null) {
            home = new Location();
            warnings.add("defaulted home");
        }
        home.x = clamp(home.x, -30000000, 30000000);
        home.z = clamp(home.z, -30000000, 30000000);
        home.y = clamp(home.y, 0, 255);

        if (regions == null) {
            regions = new ArrayList<Region>();
        }
        List<Region> keptRegions = new ArrayList<Region>();
        Set<String> regionNames = new HashSet<String>();
        for (Region region : regions) {
            if (region == null) {
                continue;
            }
            region.normalize();
            region.minX = (int) clamp(region.minX, -30000000, 30000000);
            region.maxX = (int) clamp(region.maxX, -30000000, 30000000);
            region.minZ = (int) clamp(region.minZ, -30000000, 30000000);
            region.maxZ = (int) clamp(region.maxZ, -30000000, 30000000);
            region.minY = (int) clamp(region.minY, 0, 255);
            region.maxY = (int) clamp(region.maxY, 0, 255);
            region.normalize();
            if (region.volume() <= 0) {
                warnings.add("dropped empty region");
                continue;
            }
            if (region.volume() > maxRegionVolume) {
                warnings.add("dropped oversized region " + region.name + " (" + region.volume() + ")");
                continue;
            }
            String base = region.name == null || region.name.trim().isEmpty() ? "area" : region.name.trim();
            String unique = base;
            int suffix = 2;
            while (!regionNames.add(unique.toLowerCase(Locale.ROOT))) {
                unique = base + "_" + suffix++;
            }
            region.name = unique;
            keptRegions.add(region);
            if (keptRegions.size() >= 32) {
                break;
            }
        }
        if (keptRegions.isEmpty()) {
            Region around = new Region("home_area",
                    (int) home.x - 16, 0, (int) home.z - 16,
                    (int) home.x + 16, 255, (int) home.z + 16, home.dim);
            keptRegions.add(around);
            warnings.add("created home_area region");
        }
        regions = keptRegions;

        if (goals == null) {
            goals = new ArrayList<Goal>();
        }
        List<Goal> keptGoals = new ArrayList<Goal>();
        for (Goal goal : goals) {
            if (goal == null || goal.type == null || !ALLOWED_GOALS.contains(goal.type.toLowerCase(Locale.ROOT))) {
                warnings.add("dropped unknown goal");
                continue;
            }
            goal.type = goal.type.toLowerCase(Locale.ROOT);
            if (("mine".equals(goal.type) || "place".equals(goal.type) || "patrol".equals(goal.type))
                    && region(goal.region) == null) {
                goal.region = regions.get(0).name;
                warnings.add("remapped goal region to " + goal.region);
            }
            if (goal.targets != null) {
                List<String> valid = new ArrayList<String>();
                for (String target : goal.targets) {
                    if (target == null) {
                        continue;
                    }
                    String lower = target.trim().toLowerCase(Locale.ROOT);
                    if (BLOCK_PATTERN.matcher(lower).matches()) {
                        valid.add(lower);
                    } else {
                        warnings.add("dropped bad target " + target);
                    }
                }
                goal.targets = valid;
            }
            if (("mine".equals(goal.type) || "place".equals(goal.type)) && goal.targets.isEmpty()) {
                warnings.add("dropped targetless " + goal.type + " goal");
                continue;
            }
            goal.countPerCycle = (int) clamp(goal.countPerCycle, 1, 4096);
            goal.weight = (int) clamp(goal.weight, 1, 100);
            goal.variation = clamp(goal.variation, 0, 1);
            keptGoals.add(goal);
            if (keptGoals.size() >= 32) {
                break;
            }
        }
        if (keptGoals.isEmpty()) {
            List<String> fallbackTargets = new ArrayList<String>();
            fallbackTargets.add("minecraft:stone");
            keptGoals.add(new Goal("mine", regions.get(0).name, fallbackTargets, 8, 1, 0.2D));
            keptGoals.add(new Goal("return_home", "", null, 1, 1, 0.1D));
            warnings.add("created fallback goals");
        }
        goals = keptGoals;

        if (namePool == null) {
            namePool = new ArrayList<String>();
        }
        List<String> cleanNames = new ArrayList<String>();
        for (String candidate : namePool) {
            if (NameGenerator.isNatural(candidate) && !cleanNames.contains(candidate)) {
                cleanNames.add(candidate);
            }
            if (cleanNames.size() >= 32) {
                break;
            }
        }
        namePool = cleanNames;

        pauseTicksMin = (int) clamp(pauseTicksMin, 0, 20000);
        pauseTicksMax = (int) clamp(pauseTicksMax, pauseTicksMin, 20000);
        variation = clamp(variation, 0, 1);
        return warnings;
    }

    public String toJson() {
        return JsonFiles.GSON.toJson(this);
    }

    public static BehaviorProfile fromJson(String json) {
        return JsonFiles.GSON.fromJson(json, BehaviorProfile.class);
    }

    private static boolean finite(double value) {
        return !Double.isNaN(value) && !Double.isInfinite(value);
    }

    private static double clamp(double value, double min, double max) {
        if (Double.isNaN(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static String slugify(String value) {
        String slug = value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (slug.isEmpty()) {
            slug = "profile";
        }
        if (slug.length() > 48) {
            slug = slug.substring(0, 48);
        }
        return slug;
    }
}
