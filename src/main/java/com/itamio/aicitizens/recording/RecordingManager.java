package com.itamio.aicitizens.recording;

import com.itamio.aicitizens.config.AiCitizensConfig;
import com.itamio.aicitizens.util.JsonFiles;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Owns live recording sessions: event intake, movement sampling, JSONL crash-safe
 * logging and final recording.json assembly (with world snapshot).
 */
public final class RecordingManager {
    private static final Map<UUID, Session> SESSIONS = new LinkedHashMap<UUID, Session>();
    private static final DateTimeFormatter ID_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private RecordingManager() {
    }

    public static final class Session {
        public final RecordingData data;
        public final EntityPlayerMP player;
        private final BufferedWriter writer;
        private long lastMoveTick;
        private double lastX;
        private double lastY;
        private double lastZ;
        private float lastYaw;
        private float lastPitch;
        private boolean truncated;

        private Session(RecordingData data, EntityPlayerMP player, BufferedWriter writer) {
            this.data = data;
            this.player = player;
            this.writer = writer;
            this.lastX = data.startX;
            this.lastY = data.startY;
            this.lastZ = data.startZ;
        }
    }

    public static File worldData(MinecraftServer server) {
        File worldDir = server.getWorld(0).getSaveHandler().getWorldDirectory();
        return new File(worldDir, "aicitizens");
    }

    public static File recordingsDir(MinecraftServer server) {
        return new File(worldData(server), "recordings");
    }

    public static File profilesDir(MinecraftServer server) {
        return new File(worldData(server), "profiles");
    }

    public static synchronized String start(EntityPlayerMP player, String description) throws IOException {
        UUID uuid = player.getUniqueID();
        if (SESSIONS.containsKey(uuid)) {
            throw new IllegalStateException("You are already recording. Use /aic record stop first.");
        }
        MinecraftServer server = player.world.getMinecraftServer();
        RecordingData data = new RecordingData();
        String owner = player.getName();
        data.id = LocalDateTime.now().format(ID_TIME) + "_" + owner.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "");
        data.owner = owner;
        data.description = description == null ? "" : description.trim();
        data.startedAt = System.currentTimeMillis();
        data.dim = player.dimension;
        data.startX = player.posX;
        data.startY = player.posY;
        data.startZ = player.posZ;

        File dir = new File(recordingsDir(server), data.id);
        if (!dir.mkdirs() && !dir.isDirectory()) {
            throw new IOException("Could not create recording directory " + dir);
        }
        BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                new FileOutputStream(new File(dir, "events.jsonl"), true), StandardCharsets.UTF_8));
        Session session = new Session(data, player, writer);
        session.lastMoveTick = player.world.getTotalWorldTime();
        SESSIONS.put(uuid, session);

        RecordedEvent start = RecordedEvent.at("start", player.world.getTotalWorldTime(), player.dimension,
                player.posX, player.posY, player.posZ);
        start.detail = data.description;
        write(session, start);
        return data.id;
    }

    public static synchronized RecordingData stop(EntityPlayerMP player) throws IOException {
        Session session = SESSIONS.remove(player.getUniqueID());
        if (session == null) {
            return null;
        }
        return finish(session);
    }

    private static RecordingData finish(Session session) throws IOException {
        MinecraftServer server = session.player.world.getMinecraftServer();
        session.data.endedAt = System.currentTimeMillis();
        try {
            session.data.snapshot = WorldSnapshotCapture.capture(session.player, AiCitizensConfig.snapshotRadius);
        } catch (Throwable ignored) {
            // A snapshot is helpful, never required.
        }
        try {
            write(session, RecordedEvent.at("stop", session.player.world.getTotalWorldTime(),
                    session.player.dimension, session.player.posX, session.player.posY, session.player.posZ));
        } catch (IOException ignored) {
        }
        session.writer.close();
        File dir = new File(recordingsDir(server), session.data.id);
        JsonFiles.write(new File(dir, "recording.json"), session.data);
        return session.data;
    }

    /** Records one event if the player has an active session. Never throws into the event bus. */
    public static synchronized void record(EntityPlayerMP player, RecordedEvent event) {
        Session session = SESSIONS.get(player.getUniqueID());
        if (session == null || event == null) {
            return;
        }
        if (session.data.events.size() >= AiCitizensConfig.maxRecordingEvents) {
            if (!session.truncated) {
                session.truncated = true;
                RecordedEvent note = RecordedEvent.at("truncated", event.tick, event.dim, event.x, event.y, event.z);
                note.detail = "maxRecordingEvents reached";
                try {
                    write(session, note);
                } catch (IOException ignored) {
                }
            }
            return;
        }
        try {
            write(session, event);
        } catch (IOException ignored) {
        }
    }

    private static void write(Session session, RecordedEvent event) throws IOException {
        session.data.events.add(event);
        session.writer.write(JsonFiles.GSON.toJson(event));
        session.writer.newLine();
        session.writer.flush();
    }

    /** Called from the server player tick: stores a compressed movement segment. */
    public static synchronized void sampleMovement(EntityPlayerMP player) {
        Session session = SESSIONS.get(player.getUniqueID());
        if (session == null) {
            return;
        }
        long tick = player.world.getTotalWorldTime();
        if (tick - session.lastMoveTick < AiCitizensConfig.movementSampleTicks) {
            return;
        }
        double dx = player.posX - session.lastX;
        double dy = player.posY - session.lastY;
        double dz = player.posZ - session.lastZ;
        float yawDelta = Math.abs(wrapDegrees(player.rotationYaw - session.lastYaw));
        float pitchDelta = Math.abs(player.rotationPitch - session.lastPitch);
        if (dx * dx + dy * dy + dz * dz < 2.25D && yawDelta < 20.0F && pitchDelta < 20.0F) {
            return;
        }
        RecordedEvent event = RecordedEvent.at("move", tick, player.dimension, player.posX, player.posY, player.posZ);
        event.yaw = player.rotationYaw;
        event.pitch = player.rotationPitch;
        StringBuilder detail = new StringBuilder();
        if (player.isSprinting()) {
            detail.append("sprint ");
        }
        if (player.isSneaking()) {
            detail.append("sneak ");
        }
        detail.append(player.onGround ? "ground" : "air");
        event.detail = detail.toString().trim();
        try {
            write(session, event);
        } catch (IOException ignored) {
        }
        session.lastMoveTick = tick;
        session.lastX = player.posX;
        session.lastY = player.posY;
        session.lastZ = player.posZ;
        session.lastYaw = player.rotationYaw;
        session.lastPitch = player.rotationPitch;
    }

    public static synchronized boolean isRecording(UUID uuid) {
        return SESSIONS.containsKey(uuid);
    }

    public static synchronized void onServerStopping() {
        List<Session> sessions = new ArrayList<Session>(SESSIONS.values());
        SESSIONS.clear();
        for (Session session : sessions) {
            try {
                finish(session);
            } catch (Throwable ignored) {
            }
        }
    }

    public static List<String> list(MinecraftServer server) {
        List<String> ids = new ArrayList<String>();
        File[] dirs = recordingsDir(server).listFiles();
        if (dirs == null) {
            return ids;
        }
        for (File dir : dirs) {
            if (dir.isDirectory() && new File(dir, "recording.json").isFile()) {
                ids.add(dir.getName());
            }
        }
        ids.sort((a, b) -> b.compareTo(a));
        return ids;
    }

    public static RecordingData load(MinecraftServer server, String id) {
        if (id == null || !id.matches("[A-Za-z0-9_.-]+")) {
            return null;
        }
        File file = new File(new File(recordingsDir(server), id), "recording.json");
        if (!file.isFile()) {
            return null;
        }
        try {
            return JsonFiles.read(file, RecordingData.class);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static float wrapDegrees(float value) {
        float wrapped = value % 360.0F;
        if (wrapped >= 180.0F) {
            wrapped -= 360.0F;
        }
        if (wrapped < -180.0F) {
            wrapped += 360.0F;
        }
        return wrapped;
    }
}
