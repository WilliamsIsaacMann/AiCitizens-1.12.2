package com.itamio.aicitizens.chat;

import com.itamio.aicitizens.ai.CitizenAiProgram;
import com.itamio.aicitizens.citizen.CitizenManager;
import com.itamio.aicitizens.citizen.CitizenPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.text.TextComponentString;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/** Handles `@citizen <instruction>` chat addressing (and the long-chat packet path). */
public final class CitizenChatEvents {
    @SubscribeEvent
    public void onServerChat(ServerChatEvent event) {
        if (event == null || event.getPlayer() == null) {
            return;
        }
        try {
            handleChatMessage(event.getPlayer(), event.getMessage());
        } catch (Throwable ignored) {
        }
    }

    /** Returns true when the message was addressed to a citizen. */
    public static boolean handleChatMessage(EntityPlayerMP player, String rawMessage) {
        if (player == null || rawMessage == null) {
            return false;
        }
        String trimmed = rawMessage.trim();
        if (trimmed.length() < 3 || !trimmed.startsWith("@")) {
            return false;
        }
        int space = trimmed.indexOf(' ');
        if (space < 2) {
            return false;
        }
        String name = trimmed.substring(1, space);
        String instruction = trimmed.substring(space + 1).trim();
        if (instruction.isEmpty()) {
            return false;
        }
        CitizenPlayer citizen = CitizenManager.instance().find(name);
        if (citizen == null) {
            return false;
        }
        if (CitizenAiProgram.isBusy(citizen)) {
            player.sendMessage(new TextComponentString("\u00a7c[Ai Citizens] " + citizen.name + " is already running an AI task."));
            return true;
        }
        boolean started = CitizenAiProgram.start(player.getServer(), player, citizen, instruction);
        if (!started) {
            player.sendMessage(new TextComponentString("\u00a7c[Ai Citizens] Could not start an AI task for " + citizen.name + "."));
        }
        return started;
    }
}
