package com.itamio.aicitizens.citizen;

import com.itamio.aicitizens.generalization.BehaviorProfile;
import com.itamio.aicitizens.script.CitizenScriptRunner;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.PlayerInteractionManager;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameType;
import net.minecraft.world.WorldServer;

import java.nio.charset.StandardCharsets;
import java.util.Random;
import java.util.UUID;

/**
 * One AI citizen: a real server-side player entity joined through a stub local
 * connection, so it appears in the tab list and is ticked like a normal player.
 */
public final class CitizenPlayer {
    public final String name;
    public final UUID uuid;
    public EntityPlayerMP entity;
    public CitizenNetworkManager connection;
    public CitizenNetHandler handler;
    public BehaviorProfile profile;
    public long seed;
    public Random random;
    public CitizenBrain brain;
    public CitizenScriptRunner scriptRunner;
    public String skinValue = "";
    public String skinSignature = "";
    public int respawnTicks;

    /** Where this citizen was spawned (its personal spawn point). */
    public int spawnDim;
    public double spawnX;
    public double spawnY;
    public double spawnZ;
    /** Name of the player who bought/spawned it (may be empty for profile spawns). */
    public String owner = "";
    /** True for citizens spawned from a spawn egg (they can be restored without a profile file). */
    public boolean eggSpawned;

    private CitizenPlayer(String name, UUID uuid, BehaviorProfile profile, long seed) {
        this.name = name;
        this.uuid = uuid;
        this.profile = profile;
        this.seed = seed;
        this.random = new Random(seed);
    }

    /** Legacy spawn: uses the profile's home as the citizen's spawn point. */
    public static CitizenPlayer spawn(MinecraftServer server, String name, BehaviorProfile profile,
                                      long seed, String skinValue, String skinSignature) throws Exception {
        double x = profile.home == null ? server.getWorld(0).getSpawnPoint().getX() + 0.5D : profile.home.x;
        double y = profile.home == null ? server.getWorld(0).getSpawnPoint().getY() + 1.0D : profile.home.y;
        double z = profile.home == null ? server.getWorld(0).getSpawnPoint().getZ() + 0.5D : profile.home.z;
        int dim = profile.home == null ? 0 : profile.home.dim;
        return spawn(server, name, profile, seed, skinValue, skinSignature, dim, x, y, z);
    }

    /** Spawns at an explicit spawn point (used by the spawn egg and roster restore). */
    public static CitizenPlayer spawn(MinecraftServer server, String name, BehaviorProfile profile,
                                      long seed, String skinValue, String skinSignature,
                                      int spawnDim, double spawnX, double spawnY, double spawnZ) throws Exception {
        if (name == null || !name.matches("[A-Za-z0-9_]{3,16}")) {
            throw new IllegalArgumentException("Invalid citizen name: " + name);
        }
        if (server.getPlayerList().getPlayerByUsername(name) != null) {
            throw new IllegalStateException("A player named " + name + " is already online");
        }
        UUID uuid = UUID.nameUUIDFromBytes(("AiCitizens:" + name).getBytes(StandardCharsets.UTF_8));
        GameProfile gameProfile = new GameProfile(uuid, name);
        if (skinValue != null && !skinValue.isEmpty()) {
            gameProfile.getProperties().put("textures", new Property("textures", skinValue,
                    skinSignature == null || skinSignature.isEmpty() ? null : skinSignature));
        }

        WorldServer world = server.getWorld(spawnDim);
        if (world == null) {
            world = server.getWorld(0);
            spawnDim = 0;
        }
        BlockPos safe = safePos(world, new BlockPos(spawnX, spawnY, spawnZ));

        CitizenPlayer citizen = new CitizenPlayer(name, uuid, profile, seed);
        citizen.skinValue = skinValue == null ? "" : skinValue;
        citizen.skinSignature = skinSignature == null ? "" : skinSignature;
        citizen.spawnDim = spawnDim;
        citizen.spawnX = spawnX;
        citizen.spawnY = spawnY;
        citizen.spawnZ = spawnZ;
        citizen.entity = new EntityPlayerMP(server, world, gameProfile, new PlayerInteractionManager(world));
        // Do not call setPositionAndUpdate before join: it sends through a not-yet-assigned connection.
        citizen.entity.setLocationAndAngles(safe.getX() + 0.5D, safe.getY(), safe.getZ() + 0.5D, 0.0F, 0.0F);
        citizen.connection = new CitizenNetworkManager();
        citizen.handler = new CitizenNetHandler(server, citizen.connection, citizen.entity);

        // Forge-patched join path: adds the player, fires login events and broadcasts the tab entry.
        server.getPlayerList().initializeConnectionToPlayer(citizen.connection, citizen.entity, citizen.handler);
        citizen.entity.setGameType(GameType.SURVIVAL);
        citizen.entity.setHealth(20.0F);
        citizen.entity.getFoodStats().setFoodLevel(20);
        // Record the personal spawn point on the player entity too (vanilla spawn-point NBT).
        try {
            citizen.entity.setSpawnPoint(new BlockPos((int) Math.floor(spawnX), (int) Math.floor(spawnY), (int) Math.floor(spawnZ)), false);
            citizen.entity.setSpawnDimension(Integer.valueOf(spawnDim));
        } catch (Throwable ignored) {
        }
        citizen.scriptRunner = new CitizenScriptRunner();
        citizen.brain = new CitizenBrain(citizen);
        return citizen;
    }

    /** Respawn/dimension changes can replace the EntityPlayerMP instance; follow the live one. */
    public void rewire(MinecraftServer server) {
        EntityPlayerMP live = server.getPlayerList().getPlayerByUsername(name);
        if (live != null && live != entity) {
            entity = live;
            if (live.connection instanceof CitizenNetHandler) {
                handler = (CitizenNetHandler) live.connection;
            }
        }
    }

    public boolean isOnline() {
        return entity != null && !entity.isDead && entity.isEntityAlive();
    }

    /** Finds a standing position near the requested spawn: free feet and solid ground below. */
    public static BlockPos safePos(WorldServer world, BlockPos requested) {
        BlockPos pos = new BlockPos(requested.getX(), Math.max(1, Math.min(254, requested.getY())), requested.getZ());
        for (int i = 0; i < 20 && !world.isAirBlock(pos); i++) {
            pos = pos.up();
        }
        for (int i = 0; i < 20 && world.isAirBlock(pos.down()) && pos.getY() > 1; i++) {
            pos = pos.down();
        }
        return pos;
    }
}
