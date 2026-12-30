package com.itamio.aicitizens.script;

import com.itamio.aicitizens.citizen.CitizenManager;
import com.itamio.aicitizens.citizen.CitizenPlayer;
import com.itamio.aicitizens.config.AiCitizensConfig;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Parses and executes the citizen script command language (used by /aic script and the AI programmer). */
public final class CitizenCommandService {
    private CitizenCommandService() {
    }

    /**
     * Executes one command line against the citizen. Must be called on the server
     * thread. Returns a future completed when the command finishes (queries and
     * chat complete almost immediately; walk/dig/place/collect complete when done).
     * "stop" and "script" complete immediately.
     */
    public static CompletableFuture<String> executeAsync(CitizenPlayer citizen, String rawLine) {
        CompletableFuture<String> immediate = new CompletableFuture<String>();
        String line = rawLine == null ? "" : rawLine.trim();
        while (line.startsWith("/")) {
            line = line.substring(1).trim();
        }
        if (line.isEmpty()) {
            immediate.complete("error: empty command");
            return immediate;
        }
        EntityPlayerMP player = citizen == null ? null : citizen.entity;
        if (player == null || player.isDead || !player.isEntityAlive()) {
            immediate.complete("error: citizen is offline");
            return immediate;
        }
        if (citizen.scriptRunner == null) {
            citizen.scriptRunner = new CitizenScriptRunner();
        }
        String cmd = ScriptParser.commandName(line);
        String rest = ScriptParser.commandRest(line);
        if ("stop".equals(cmd) || "clear".equals(cmd) || "halt".equals(cmd)) {
            int cleared = citizen.scriptRunner.clear();
            immediate.complete("stopped: cleared " + cleared + " step(s)");
            return immediate;
        }
        if ("script".equals(cmd) || "program".equals(cmd)) {
            if (rest.isEmpty()) {
                immediate.complete("error: script needs commands separated by ';'");
                return immediate;
            }
            List<String> steps = ScriptParser.splitScript(rest);
            int queued = 0;
            String firstError = null;
            for (String stepLine : steps) {
                try {
                    CitizenTask task = parseTask(citizen, stepLine);
                    citizen.scriptRunner.enqueue(task);
                    queued++;
                } catch (Throwable failure) {
                    if (firstError == null) {
                        firstError = failure.getMessage();
                    }
                }
            }
            if (queued == 0) {
                immediate.complete("error: no valid steps (" + (firstError == null ? "empty" : firstError) + ")");
                return immediate;
            }
            immediate.complete("queued " + queued + " step(s)" + (firstError == null ? "" : " (skipped invalid: " + firstError + ")"));
            return immediate;
        }
        try {
            CitizenTask task = parseTask(citizen, line);
            return citizen.scriptRunner.enqueue(task);
        } catch (Throwable failure) {
            immediate.complete("error: " + message(failure));
            return immediate;
        }
    }

    /**
     * Schedules a command on the server thread and waits (on the caller's AI
     * thread) for its result up to timeoutMillis. Never call on the server thread.
     */
    public static String executeBlocking(MinecraftServer server, CitizenPlayer citizen, String rawLine, long timeoutMillis) {
        final CompletableFuture<String> out = new CompletableFuture<String>();
        final String name = citizen == null ? "" : citizen.name;
        server.addScheduledTask(new Runnable() {
            @Override
            public void run() {
                try {
                    CitizenPlayer live = CitizenManager.instance().get(name);
                    if (live == null) {
                        live = citizen;
                    }
                    CompletableFuture<String> future = executeAsync(live, rawLine);
                    future.whenComplete((result, error) -> {
                        if (error != null) {
                            out.completeExceptionally(error);
                        } else {
                            out.complete(result);
                        }
                    });
                } catch (Throwable failure) {
                    out.completeExceptionally(failure);
                }
            }
        });
        try {
            return out.get(Math.max(1000L, timeoutMillis), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            return "timeout: still running after " + (timeoutMillis / 1000L) + "s (use status or stop)";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "error: interrupted while waiting";
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            return "error: " + message(cause);
        }
    }

    /** Builds the task for one script command; throws IllegalArgumentException with a usage message when invalid. */
    public static CitizenTask parseTask(CitizenPlayer citizen, String line) {
        String cmd = ScriptParser.commandName(line);
        String rest = ScriptParser.commandRest(line);
        if ("walk".equals(cmd) || "goto".equals(cmd) || "walkto".equals(cmd) || "moveto".equals(cmd) || "move".equals(cmd)) {
            String[] a = tokens(rest, 3, "walk <x> <y> <z>");
            return new CitizenTasks.WalkTask(parseDouble(a[0], "x"), parseDouble(a[1], "y"), parseDouble(a[2], "z"));
        }
        if ("digfromto".equals(cmd) || "digbox".equals(cmd) || "mine".equals(cmd) || "digarea".equals(cmd) || "minearea".equals(cmd)) {
            String[] a = tokens(rest, 6, "digfromto <x1> <y1> <z1> <x2> <y2> <z2> [block_id]");
            int x1 = parseInt(a[0], "x1");
            int y1 = parseInt(a[1], "y1");
            int z1 = parseInt(a[2], "z1");
            int x2 = parseInt(a[3], "x2");
            int y2 = parseInt(a[4], "y2");
            int z2 = parseInt(a[5], "z2");
            String filter = a.length > 6 ? a[6] : null;
            long dx = Math.abs((long) x2 - x1) + 1L;
            long dy = Math.abs((long) y2 - y1) + 1L;
            long dz = Math.abs((long) z2 - z1) + 1L;
            long volume;
            try {
                volume = Math.multiplyExact(Math.multiplyExact(dx, dy), dz);
            } catch (ArithmeticException overflow) {
                throw new IllegalArgumentException("area too large");
            }
            if (volume > AiCitizensConfig.maxScriptDigVolume) {
                throw new IllegalArgumentException("area too large (" + volume + " blocks, max " + AiCitizensConfig.maxScriptDigVolume + ")");
            }
            return new CitizenTasks.DigBoxTask(x1, y1, z1, x2, y2, z2, filter);
        }
        if ("dig".equals(cmd) || "digblock".equals(cmd) || "mineblock".equals(cmd)) {
            String[] a = tokens(rest, 3, "dig <x> <y> <z>");
            int x = parseInt(a[0], "x");
            int y = parseInt(a[1], "y");
            int z = parseInt(a[2], "z");
            return new CitizenTasks.DigBoxTask(x, y, z, x, y, z, null);
        }
        if ("place".equals(cmd) || "placeblock".equals(cmd)) {
            String[] a = tokens(rest, 3, "place <x> <y> <z> [block_id]");
            int x = parseInt(a[0], "x");
            int y = parseInt(a[1], "y");
            int z = parseInt(a[2], "z");
            String filter = a.length > 3 ? a[3] : null;
            return new CitizenTasks.PlaceTask(x, y, z, filter);
        }
        if ("collect".equals(cmd) || "pickup".equals(cmd) || "pick".equals(cmd)) {
            return new CitizenTasks.CollectTask();
        }
        if ("wait".equals(cmd) || "sleep".equals(cmd)) {
            String[] a = tokens(rest, 1, "wait <ticks>");
            int ticks = parseInt(a[0], "ticks");
            if (ticks < 1 || ticks > 200000) {
                throw new IllegalArgumentException("wait ticks out of range (1..200000)");
            }
            return new CitizenTasks.WaitTask(ticks);
        }
        if ("say".equals(cmd) || "chat".equals(cmd)) {
            if (rest.isEmpty()) {
                throw new IllegalArgumentException("say <message>");
            }
            return new CitizenTasks.SayTask(rest);
        }
        if ("inventory".equals(cmd) || "inv".equals(cmd) || "listinventory".equals(cmd) || "list".equals(cmd)) {
            return new CitizenTasks.InventoryTask();
        }
        if ("besttool".equals(cmd) || "selecttool".equals(cmd) || "equipbest".equals(cmd) || "usetool".equals(cmd) || "tool".equals(cmd)) {
            String[] a = tokens(rest, 1, "besttool <block_id>");
            return new CitizenTasks.BestToolTask(a[0]);
        }
        if ("pos".equals(cmd) || "position".equals(cmd) || "where".equals(cmd)) {
            return new CitizenTasks.PositionTask();
        }
        if ("status".equals(cmd)) {
            return new CitizenTasks.StatusTask();
        }
        throw new IllegalArgumentException("unknown command '" + cmd + "'");
    }

    private static String[] tokens(String rest, int minimum, String usage) {
        if (rest == null || rest.trim().isEmpty()) {
            throw new IllegalArgumentException("usage: " + usage);
        }
        String[] parts = rest.trim().split("\\s+");
        if (parts.length < minimum) {
            throw new IllegalArgumentException("usage: " + usage);
        }
        return parts;
    }

    private static int parseInt(String value, String label) {
        try {
            return Integer.parseInt(value.trim());
        } catch (Throwable failure) {
            throw new IllegalArgumentException(label + " must be an integer, got '" + value + "'");
        }
    }

    private static double parseDouble(String value, String label) {
        try {
            double parsed = Double.parseDouble(value.trim());
            if (Double.isNaN(parsed) || Double.isInfinite(parsed)) {
                throw new IllegalArgumentException(label + " must be a finite number");
            }
            return parsed;
        } catch (IllegalArgumentException failure) {
            if (failure.getMessage() != null && failure.getMessage().startsWith(label)) {
                throw failure;
            }
            throw new IllegalArgumentException(label + " must be a number, got '" + value + "'");
        }
    }

    private static String message(Throwable failure) {
        String text = failure == null ? "unknown error" : failure.getMessage();
        return text == null || text.trim().isEmpty() ? String.valueOf(failure) : text.toLowerCase(Locale.ROOT).startsWith("error") ? text : text;
    }
}
