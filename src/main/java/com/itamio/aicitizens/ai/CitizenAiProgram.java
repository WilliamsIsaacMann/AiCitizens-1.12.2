package com.itamio.aicitizens.ai;

import com.itamio.aicitizens.AiCitizensMod;
import com.itamio.aicitizens.citizen.CitizenManager;
import com.itamio.aicitizens.citizen.CitizenPlayer;
import com.itamio.aicitizens.config.AiCitizensConfig;
import com.itamio.aicitizens.script.CitizenCommandService;
import com.itamio.aicitizens.script.CitizenInventory;
import com.itamio.aicitizens.script.PosExpander;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.TextComponentString;

import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The AI programmer: takes a natural-language instruction from a player, runs
 * an AITask-style text JSON agent loop ({"command":"..."} / {"done":true,...})
 * off-thread, executes each command on the citizen through CitizenCommandService
 * and feeds the results back to the model until it reports done.
 */
public final class CitizenAiProgram {
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "AiCitizens-Programmer");
        thread.setDaemon(true);
        return thread;
    });
    private static final Set<String> BUSY = Collections.synchronizedSet(new HashSet<String>());

    private CitizenAiProgram() {
    }

    public static boolean isBusy(CitizenPlayer citizen) {
        return citizen != null && BUSY.contains(citizen.name.toLowerCase(Locale.ROOT));
    }

    /**
     * Starts an AI session for a citizen. Must be called on the server thread.
     * Returns false if the citizen is missing, busy, or the instruction is empty.
     */
    public static boolean start(MinecraftServer server, EntityPlayerMP issuer, CitizenPlayer citizen, String instruction) {
        if (server == null || issuer == null || citizen == null || citizen.entity == null) {
            return false;
        }
        if (instruction == null || instruction.trim().isEmpty()) {
            return false;
        }
        final String key = citizen.name.toLowerCase(Locale.ROOT);
        if (!BUSY.add(key)) {
            return false;
        }
        // Server-side fallback for a literal $pos (e.g. typed by a non-mod client or console).
        String text = PosExpander.expand(instruction.trim(),
                (int) Math.floor(issuer.posX), (int) Math.floor(issuer.posY), (int) Math.floor(issuer.posZ));
        final String finalInstruction = text;
        final String context = buildContext(citizen, issuer);
        EXEC.submit(() -> {
            try {
                runSession(server, issuer, citizen, finalInstruction, context);
            } catch (Throwable failure) {
                AiCitizensMod.logger.warn("AI session for {} failed: {}", citizen.name, failure.toString());
                notifyIssuer(server, issuer, "\u00a7c[AI] " + citizen.name + " error: "
                        + AiClient.sanitize(failure.getMessage(), AiCitizensConfig.resolveApiKey()));
            } finally {
                BUSY.remove(key);
            }
        });
        return true;
    }

    private static String buildContext(CitizenPlayer citizen, EntityPlayerMP issuer) {
        EntityPlayerMP entity = citizen.entity;
        String inventory = entity == null ? "offline" : CitizenInventory.describe(entity);
        String task = citizen.scriptRunner == null ? "idle"
                : (citizen.scriptRunner.currentName() + " (queued " + citizen.scriptRunner.queuedCount() + ")");
        String position = entity == null ? "offline"
                : "(" + (int) Math.floor(entity.posX) + ", " + (int) Math.floor(entity.posY) + ", " + (int) Math.floor(entity.posZ) + ")";
        return "CITIZEN: name=" + citizen.name
                + ", position=" + position
                + ", dimension=" + (entity == null ? "?" : String.valueOf(entity.dimension))
                + ", health=" + (entity == null ? "?" : String.valueOf((int) entity.getHealth()))
                + ", owner=" + (citizen.owner == null || citizen.owner.isEmpty() ? "unknown" : citizen.owner)
                + ", spawn=(" + (int) Math.floor(citizen.spawnX) + ", " + (int) Math.floor(citizen.spawnY) + ", " + (int) Math.floor(citizen.spawnZ) + ") dim=" + citizen.spawnDim
                + ", current_task=" + task
                + ", inventory=[" + inventory + "]\n"
                + "PLAYER: name=" + issuer.getName()
                + ", position=(" + (int) Math.floor(issuer.posX) + ", " + (int) Math.floor(issuer.posY) + ", " + (int) Math.floor(issuer.posZ) + ")"
                + ", dimension=" + issuer.dimension;
    }

    private static void runSession(MinecraftServer server, EntityPlayerMP issuer, CitizenPlayer citizen,
                                   String instruction, String context) throws Exception {
        AiClient client = AiClient.fromConfig();
        JsonArray messages = new JsonArray();
        messages.add(message("system", CitizenPrompts.system()));
        messages.add(message("user", CitizenPrompts.userTask(context, instruction)));
        notifyIssuer(server, issuer, "\u00a7b[Ai Citizens] \u00a77" + citizen.name + " is thinking...");
        int maxSteps = AiCitizensConfig.aiMaxSteps;
        int step = 0;
        int invalidReplies = 0;
        while (maxSteps <= 0 || step < maxSteps) {
            if (step > 0 && citizen.entity == null) {
                notifyIssuer(server, issuer, "\u00a7c[AI] " + citizen.name + " is no longer online.");
                return;
            }
            step++;
            JsonObject response = client.chat(messages, null);
            String content = AiClient.extractText(response);
            if (content == null || content.trim().isEmpty()) {
                notifyIssuer(server, issuer, "\u00a7c[AI] " + citizen.name + ": empty reply from model (" + AiCitizensConfig.resolveModel() + ")");
                return;
            }
            messages.add(message("assistant", content));
            AgentAction action = AgentAction.parse(content);
            if (action == null) {
                invalidReplies++;
                if (invalidReplies >= 3) {
                    notifyIssuer(server, issuer, "\u00a7c[AI] " + citizen.name + ": the model keeps replying without a JSON action, stopping.");
                    return;
                }
                messages.add(message("user", "Invalid reply. Answer with exactly one JSON object: {\"command\":\"<one command line>\"} to act, or {\"done\":true,\"summary\":\"...\"} when finished."));
                continue;
            }
            invalidReplies = 0;
            if (action.command != null) {
                notifyIssuer(server, issuer, "\u00a77[AI] \u00a7e" + citizen.name + " \u00a7f> " + action.command);
                long timeout = Math.max(10, AiCitizensConfig.aiTaskTimeoutSeconds) * 1000L;
                String result = CitizenCommandService.executeBlocking(server, citizen, action.command, timeout);
                AiCitizensMod.logger.info("AI {} command '{}' -> {}", citizen.name, action.command, shorten(result, 400));
                if (AiCitizensConfig.showToolResults) {
                    notifyIssuer(server, issuer, "\u00a78  -> " + shorten(result, 240));
                }
                messages.add(message("user", "TOOL RESULT: " + result));
                if (!action.done) {
                    continue;
                }
            }
            String summary = action.summary == null || action.summary.trim().isEmpty() ? "done" : action.summary.trim();
            notifyIssuer(server, issuer, "\u00a7b[AI] \u00a7f" + citizen.name + ": " + summary);
            AiCitizensMod.logger.info("AI {} done: {}", citizen.name, summary);
            return;
        }
        notifyIssuer(server, issuer, "\u00a7e[AI] " + citizen.name + " stopped after " + maxSteps + " steps.");
    }

    private static JsonObject message(String role, String content) {
        JsonObject message = new JsonObject();
        message.addProperty("role", role);
        message.addProperty("content", content == null ? "" : content);
        return message;
    }

    private static void notifyIssuer(MinecraftServer server, EntityPlayerMP issuer, String text) {
        try {
            server.addScheduledTask(() -> {
                try {
                    issuer.sendMessage(new TextComponentString(text));
                } catch (Throwable ignored) {
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static String shorten(String value, int max) {
        if (value == null) {
            return "";
        }
        String oneLine = value.replace('\n', ' ').trim();
        return oneLine.length() > max ? oneLine.substring(0, max) + "..." : oneLine;
    }
}
