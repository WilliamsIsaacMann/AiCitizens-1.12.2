package com.itamio.aicitizens.script;

import com.itamio.aicitizens.AiCitizensMod;
import com.itamio.aicitizens.citizen.CitizenPlayer;
import net.minecraft.entity.player.EntityPlayerMP;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CompletableFuture;

/** Per-citizen FIFO script queue. Ticked once per server tick by CitizenBrain. */
public final class CitizenScriptRunner {
    private static final class Pending {
        final CitizenTask task;
        final CompletableFuture<String> future;

        Pending(CitizenTask task, CompletableFuture<String> future) {
            this.task = task;
            this.future = future;
        }
    }

    private final Deque<Pending> queue = new ArrayDeque<Pending>();
    private Pending current;

    public CompletableFuture<String> enqueue(CitizenTask task) {
        CompletableFuture<String> future = new CompletableFuture<String>();
        queue.addLast(new Pending(task, future));
        return future;
    }

    /** Returns true when the runner had work this tick (the profile brain pauses while scripts run). */
    public boolean tick(CitizenPlayer citizen, EntityPlayerMP player) {
        if (current == null) {
            current = queue.pollFirst();
            if (current == null) {
                return false;
            }
            AiCitizensMod.logger.info("Citizen {} task start: {}", citizen.name, current.task.name());
        }
        Pending running = current;
        try {
            running.task.tick(citizen, player);
        } catch (Throwable failure) {
            running.task.cancel("error: " + failure.getClass().getSimpleName() + ": " + failure.getMessage());
            AiCitizensMod.logger.warn("Citizen {} task {} crashed: {}", citizen.name, running.task.name(), failure.toString());
        }
        if (running.task.isDone()) {
            current = null;
            String result = running.task.result();
            AiCitizensMod.logger.info("Citizen {} task {} done: {}", citizen.name, running.task.name(), result);
            if (running.future != null && !running.future.isDone()) {
                running.future.complete(result);
            }
        }
        return true;
    }

    public boolean isBusy() {
        return current != null || !queue.isEmpty();
    }

    public String currentName() {
        return current == null ? "none" : current.task.name();
    }

    public int queuedCount() {
        return queue.size();
    }

    /** Cancels the running task and every queued task, returning how many were cleared. */
    public int clear() {
        int cleared = 0;
        if (current != null) {
            Pending running = current;
            current = null;
            running.task.cancel("cancelled");
            if (running.future != null && !running.future.isDone()) {
                running.future.complete("cancelled");
            }
            cleared++;
        }
        while (!queue.isEmpty()) {
            Pending pending = queue.pollFirst();
            pending.task.cancel("cancelled");
            if (pending.future != null && !pending.future.isDone()) {
                pending.future.complete("cancelled");
            }
            cleared++;
        }
        return cleared;
    }
}
