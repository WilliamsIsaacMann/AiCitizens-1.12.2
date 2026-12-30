package com.itamio.aicitizens.citizen;

import com.itamio.aicitizens.AiCitizensMod;
import com.itamio.aicitizens.config.AiCitizensConfig;
import com.itamio.aicitizens.generalization.BehaviorProfile;
import com.itamio.aicitizens.generalization.Generalizer;
import com.itamio.aicitizens.recording.RecordingManager;
import com.itamio.aicitizens.util.JsonFiles;
import com.mojang.authlib.properties.Property;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.io.File;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** Owns citizen lifecycles, the persistent roster and per-tick behavior execution. */
public final class CitizenManager {
    private static final CitizenManager INSTANCE = new CitizenManager();

    private final Map<String, CitizenPlayer> citizens = new LinkedHashMap<String, CitizenPlayer>();
    private File rosterFile;
    private boolean restorePending;
    private long ticks;

    private CitizenManager() {
    }

    public static CitizenManager instance() {
        return INSTANCE;
    }

    /** Persisted identity of one citizen (behavior lives in its profile file). */
    public static final class CitizenRecord {
        public String name = "";
        public String profileId = "";
        public long seed;
        public boolean enabled = true;
        public String created = "";
        public String skinValue = "";
        public String skinSignature = "";
        public String owner = "";
        public boolean eggSpawned;
        public int homeDim;
        public double homeX;
        public double homeY;
        public double homeZ;
    }

    public synchronized void requestRestore() {
        restorePending = true;
        ticks = 0;
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }
        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (server == null) {
            return;
        }
        ticks++;
        if (restorePending && ticks >= 100) {
            restorePending = false;
            loadRoster(server);
        }
        List<CitizenPlayer> snapshot;
        synchronized (this) {
            if (citizens.isEmpty()) {
                return;
            }
            snapshot = new ArrayList<CitizenPlayer>(citizens.values());
        }
        for (CitizenPlayer citizen : snapshot) {
            try {
                tickCitizen(server, citizen);
            } catch (Throwable failure) {
                AiCitizensMod.logger.warn("Citizen {} tick failed: {}", citizen.name, failure.toString());
            }
        }
        if (ticks % 1200 == 0) {
            synchronized (this) {
                if (!citizens.isEmpty()) {
                    saveRoster(server);
                }
            }
        }
    }

    private void tickCitizen(MinecraftServer server, CitizenPlayer citizen) {
        if (citizen.entity == null) {
            return;
        }
        if (citizen.entity.isDead || !citizen.entity.isEntityAlive()) {
            if (citizen.respawnTicks <= 0) {
                citizen.respawnTicks = 100;
            }
            citizen.respawnTicks--;
            if (citizen.respawnTicks <= 0) {
                respawn(server, citizen);
            }
            return;
        }
        citizen.rewire(server);
        // A stub connection is not registered with NetworkSystem, so nobody calls
        // NetHandlerPlayServer.update() for it. That update is the half of the vanilla
        // player tick that runs EntityPlayerMP.onUpdateEntity() (collision/item pickup).
        if (citizen.handler != null) {
            citizen.handler.update();
        }
        if (citizen.brain != null) {
            citizen.brain.tick();
        }
    }

    private synchronized void respawn(MinecraftServer server, CitizenPlayer citizen) {
        String name = citizen.name;
        BehaviorProfile profile = citizen.profile;
        long seed = citizen.seed;
        String skinValue = citizen.skinValue;
        String skinSignature = citizen.skinSignature;
        int spawnDim = citizen.spawnDim;
        double spawnX = citizen.spawnX;
        double spawnY = citizen.spawnY;
        double spawnZ = citizen.spawnZ;
        String owner = citizen.owner;
        boolean eggSpawned = citizen.eggSpawned;
        AiCitizensMod.logger.info("Respawning citizen {} at its spawn point ({}, {}, {}) dim {}",
                name, spawnX, spawnY, spawnZ, spawnDim);
        stop(server, name, false);
        try {
            spawnAt(server, name, profile, seed, skinValue, skinSignature, false,
                    spawnDim, spawnX, spawnY, spawnZ, owner, eggSpawned);
        } catch (Throwable failure) {
            AiCitizensMod.logger.warn("Could not respawn citizen {}: {}", name, failure.toString());
        }
        saveRoster(server);
    }

    /** Legacy spawn: the citizen's spawn point is the profile's home. */
    public synchronized CitizenPlayer spawn(MinecraftServer server, String name, BehaviorProfile profile,
                                            long seed, String skinValue, String skinSignature, boolean save) throws Exception {
        if (profile == null) {
            throw new IllegalArgumentException("Behavior profile required");
        }
        WorldServer world = server.getWorld(profile.home == null ? 0 : profile.home.dim);
        if (world == null) {
            world = server.getWorld(0);
        }
        double x = profile.home == null ? world.getSpawnPoint().getX() + 0.5D : profile.home.x;
        double y = profile.home == null ? world.getSpawnPoint().getY() + 1.0D : profile.home.y;
        double z = profile.home == null ? world.getSpawnPoint().getZ() + 0.5D : profile.home.z;
        int dim = profile.home == null ? 0 : profile.home.dim;
        return spawnAt(server, name, profile, seed, skinValue, skinSignature, save, dim, x, y, z, "", false);
    }

    /** Spawns a citizen at an explicit spawn point. */
    public synchronized CitizenPlayer spawnAt(MinecraftServer server, String name, BehaviorProfile profile,
                                              long seed, String skinValue, String skinSignature, boolean save,
                                              int spawnDim, double spawnX, double spawnY, double spawnZ,
                                              String ownerName, boolean eggSpawned) throws Exception {
        if (profile == null) {
            throw new IllegalArgumentException("Behavior profile required");
        }
        CitizenPlayer existing = citizens.get(name);
        if (existing != null) {
            if (existing.isOnline()) {
                return existing;
            }
            stop(server, name, false);
        }
        if (citizens.size() >= AiCitizensConfig.maxCitizens) {
            throw new IllegalStateException("Citizen limit reached (" + AiCitizensConfig.maxCitizens + ")");
        }
        // The personal spawn point is also the behavior's home (return_home goals walk back here).
        profile.home = new BehaviorProfile.Location(spawnX, spawnY, spawnZ, spawnDim);
        CitizenPlayer citizen = CitizenPlayer.spawn(server, name, profile, seed, skinValue, skinSignature,
                spawnDim, spawnX, spawnY, spawnZ);
        citizen.owner = ownerName == null ? "" : ownerName;
        citizen.eggSpawned = eggSpawned;
        citizens.put(name, citizen);
        AiCitizensMod.logger.info("Spawned citizen {} at ({}, {}, {}) dim {} running profile {} (egg={})",
                name, spawnX, spawnY, spawnZ, spawnDim, profile.id, eggSpawned);
        if (save) {
            saveRoster(server);
        }
        return citizen;
    }

    /** Spawns a citizen from a Citizen Spawn Egg: spawn point is the clicked block, idle until programmed. */
    public synchronized CitizenPlayer spawnFromEgg(MinecraftServer server, EntityPlayerMP owner, BlockPos clicked) throws Exception {
        if (owner == null || clicked == null) {
            throw new IllegalArgumentException("Owner and block position required");
        }
        int dim = owner.dimension;
        WorldServer world = server.getWorld(dim);
        if (world == null) {
            world = server.getWorld(0);
            dim = 0;
        }
        BlockPos safe = CitizenPlayer.safePos(world, clicked);
        Set<String> taken = new HashSet<String>(Arrays.asList(server.getPlayerList().getOnlinePlayerNames()));
        taken.addAll(names());
        String name = NameGenerator.next(new Random(), taken);
        if (name == null) {
            throw new IllegalStateException("No free natural name available");
        }
        double sx = safe.getX() + 0.5D;
        double sy = safe.getY();
        double sz = safe.getZ() + 0.5D;
        BehaviorProfile profile = idleProfile("egg_" + name.toLowerCase(Locale.ROOT), sx, sy, sz, dim);
        Property textures = AiCitizensConfig.copyOwnerSkin ? SkinHelper.texturesOf(owner) : null;
        long seed = new Random().nextLong();
        return spawnAt(server, name, profile, seed, SkinHelper.valueOf(textures), SkinHelper.signatureOf(textures),
                true, dim, sx, sy, sz, owner.getName(), true);
    }

    /** Idle behavior profile for a spawn-egg citizen (no profile file needed). */
    public static BehaviorProfile idleProfile(String id, double x, double y, double z, int dim) {
        BehaviorProfile profile = new BehaviorProfile();
        profile.id = id == null || id.isEmpty() ? "idle" : id;
        profile.name = "Idle";
        profile.description = "Idle citizen waiting for AI or script instructions.";
        profile.createdAt = Instant.now().toString();
        profile.notes = "Created by a Citizen Spawn Egg.";
        profile.home = new BehaviorProfile.Location(x, y, z, dim);
        profile.regions.add(new BehaviorProfile.Region("home_area",
                (int) Math.floor(x) - 16, Math.max(0, (int) Math.floor(y) - 16), (int) Math.floor(z) - 16,
                (int) Math.floor(x) + 16, Math.min(255, (int) Math.floor(y) + 16), (int) Math.floor(z) + 16, dim));
        profile.goals.add(new BehaviorProfile.Goal("wait", "", null, 1, 1, 0.0D));
        profile.namePool = new ArrayList<String>();
        profile.pauseTicksMin = 20;
        profile.pauseTicksMax = 60;
        profile.variation = 0.0D;
        return profile;
    }

    public synchronized void stop(MinecraftServer server, String name, boolean save) {
        CitizenPlayer citizen = citizens.remove(name);
        if (citizen == null) {
            return;
        }
        if (citizen.scriptRunner != null) {
            citizen.scriptRunner.clear();
        }
        EntityPlayerMP entity = citizen.entity;
        if (entity != null) {
            try {
                server.getPlayerList().playerLoggedOut(entity);
            } catch (Throwable ignored) {
            }
            try {
                entity.world.removeEntity(entity);
            } catch (Throwable ignored) {
            }
            try {
                if (citizen.connection != null) {
                    citizen.connection.shutdown();
                }
            } catch (Throwable ignored) {
            }
        }
        if (save) {
            saveRoster(server);
        }
        AiCitizensMod.logger.info("Stopped citizen {}", name);
    }

    public synchronized void stopAll(MinecraftServer server) {
        for (String name : new ArrayList<String>(citizens.keySet())) {
            stop(server, name, false);
        }
    }

    public synchronized void onServerStopping(MinecraftServer server) {
        saveRoster(server);
        stopAll(server);
    }

    public synchronized boolean isCitizen(EntityPlayerMP player) {
        if (player == null) {
            return false;
        }
        return player.connection instanceof CitizenNetHandler || citizens.containsKey(player.getName());
    }

    public synchronized CitizenPlayer get(String name) {
        return citizens.get(name);
    }

    /** Case-insensitive lookup (used by @name chat addressing). */
    public synchronized CitizenPlayer find(String name) {
        if (name == null) {
            return null;
        }
        CitizenPlayer exact = citizens.get(name);
        if (exact != null) {
            return exact;
        }
        for (CitizenPlayer citizen : citizens.values()) {
            if (citizen.name.equalsIgnoreCase(name)) {
                return citizen;
            }
        }
        return null;
    }

    public synchronized List<String> names() {
        return new ArrayList<String>(citizens.keySet());
    }

    public synchronized int count() {
        return citizens.size();
    }

    public synchronized String status() {
        if (citizens.isEmpty()) {
            return "no citizens active";
        }
        StringBuilder out = new StringBuilder();
        for (CitizenPlayer citizen : citizens.values()) {
            EntityPlayerMP player = citizen.entity;
            out.append(citizen.name).append(" profile=").append(citizen.profile == null ? "?" : citizen.profile.id);
            if (player != null) {
                out.append(" pos=(").append((int) player.posX).append(',').append((int) player.posY)
                        .append(',').append((int) player.posZ).append(") dim=").append(player.dimension)
                        .append(" hp=").append((int) player.getHealth());
            }
            out.append(" spawn=(").append((int) citizen.spawnX).append(',').append((int) citizen.spawnY)
                    .append(',').append((int) citizen.spawnZ).append(") dim=").append(citizen.spawnDim);
            if (citizen.scriptRunner != null && citizen.scriptRunner.isBusy()) {
                out.append(" task=").append(citizen.scriptRunner.currentName())
                        .append(" queued=").append(citizen.scriptRunner.queuedCount());
            }
            if (citizen.brain != null) {
                out.append(" state=").append(citizen.brain.stateName());
            }
            out.append("; ");
        }
        return out.toString();
    }

    private File roster(MinecraftServer server) {
        if (rosterFile == null) {
            rosterFile = new File(RecordingManager.worldData(server), "citizens.json");
        }
        return rosterFile;
    }

    public synchronized void saveRoster(MinecraftServer server) {
        List<CitizenRecord> records = new ArrayList<CitizenRecord>();
        for (CitizenPlayer citizen : citizens.values()) {
            if (citizen.profile == null) {
                continue;
            }
            CitizenRecord record = new CitizenRecord();
            record.name = citizen.name;
            record.profileId = citizen.profile.id;
            record.seed = citizen.seed;
            record.enabled = true;
            record.created = Instant.now().toString();
            record.skinValue = citizen.skinValue;
            record.skinSignature = citizen.skinSignature;
            record.owner = citizen.owner == null ? "" : citizen.owner;
            record.eggSpawned = citizen.eggSpawned;
            record.homeDim = citizen.spawnDim;
            record.homeX = citizen.spawnX;
            record.homeY = citizen.spawnY;
            record.homeZ = citizen.spawnZ;
            records.add(record);
        }
        try {
            JsonFiles.write(roster(server), records);
        } catch (Throwable failure) {
            AiCitizensMod.logger.warn("Could not save citizen roster: {}", failure.toString());
        }
    }

    public synchronized void loadRoster(MinecraftServer server) {
        File file = roster(server);
        if (!file.isFile() || !citizens.isEmpty()) {
            return;
        }
        try {
            CitizenRecord[] records = JsonFiles.read(file, CitizenRecord[].class);
            if (records == null) {
                return;
            }
            for (CitizenRecord record : records) {
                if (record == null || record.name == null || !record.enabled) {
                    continue;
                }
                if (server.getPlayerList().getPlayerByUsername(record.name) != null) {
                    AiCitizensMod.logger.info("Skipping citizen {}: name is already online", record.name);
                    continue;
                }
                BehaviorProfile profile = Generalizer.loadProfile(server, record.profileId);
                double sx = record.homeX;
                double sy = record.homeY;
                double sz = record.homeZ;
                int sdim = record.homeDim;
                if (sy <= 0.0D && profile != null && profile.home != null) {
                    sx = profile.home.x;
                    sy = profile.home.y;
                    sz = profile.home.z;
                    sdim = profile.home.dim;
                }
                if (profile == null) {
                    if (!record.eggSpawned) {
                        AiCitizensMod.logger.info("Skipping citizen {}: profile {} not found", record.name, record.profileId);
                        continue;
                    }
                    profile = idleProfile(record.profileId == null || record.profileId.isEmpty() ? "idle" : record.profileId,
                            sx, sy, sz, sdim);
                }
                try {
                    spawnAt(server, record.name, profile, record.seed, record.skinValue, record.skinSignature, false,
                            sdim, sx, sy, sz, record.owner, record.eggSpawned);
                } catch (Throwable failure) {
                    AiCitizensMod.logger.warn("Could not restore citizen {}: {}", record.name, failure.toString());
                }
            }
            AiCitizensMod.logger.info("Citizen roster restored: {}", names());
        } catch (Throwable failure) {
            AiCitizensMod.logger.warn("Could not read citizen roster: {}", failure.toString());
        }
    }
}
