package com.itamio.aicitizens.citizen;

import com.itamio.aicitizens.AiCitizensMod;
import com.itamio.aicitizens.config.AiCitizensConfig;
import com.itamio.aicitizens.generalization.BehaviorProfile;
import com.itamio.aicitizens.generalization.Generalizer;
import com.itamio.aicitizens.recording.RecordingManager;
import com.itamio.aicitizens.util.JsonFiles;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.io.File;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
        AiCitizensMod.logger.info("Respawning citizen {} after death", name);
        stop(server, name, false);
        try {
            spawn(server, name, profile, seed, skinValue, skinSignature, false);
        } catch (Throwable failure) {
            AiCitizensMod.logger.warn("Could not respawn citizen {}: {}", name, failure.toString());
        }
        saveRoster(server);
    }

    public synchronized CitizenPlayer spawn(MinecraftServer server, String name, BehaviorProfile profile,
                                            long seed, String skinValue, String skinSignature, boolean save) throws Exception {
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
        CitizenPlayer citizen = CitizenPlayer.spawn(server, name, profile, seed, skinValue, skinSignature);
        citizens.put(name, citizen);
        AiCitizensMod.logger.info("Spawned citizen {} at {} running profile {}",
                name, citizen.entity.getPosition(), profile.id);
        if (save) {
            saveRoster(server);
        }
        return citizen;
    }

    public synchronized void stop(MinecraftServer server, String name, boolean save) {
        CitizenPlayer citizen = citizens.remove(name);
        if (citizen == null) {
            return;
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
            record.homeDim = citizen.profile.home == null ? 0 : citizen.profile.home.dim;
            record.homeX = citizen.profile.home == null ? 0 : citizen.profile.home.x;
            record.homeY = citizen.profile.home == null ? 64 : citizen.profile.home.y;
            record.homeZ = citizen.profile.home == null ? 0 : citizen.profile.home.z;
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
                if (profile == null) {
                    AiCitizensMod.logger.info("Skipping citizen {}: profile {} not found", record.name, record.profileId);
                    continue;
                }
                try {
                    spawn(server, record.name, profile, record.seed, record.skinValue, record.skinSignature, false);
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
