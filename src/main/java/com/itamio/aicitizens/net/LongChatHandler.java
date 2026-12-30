package com.itamio.aicitizens.net;

import com.itamio.aicitizens.chat.CitizenChatEvents;
import com.itamio.aicitizens.config.AiCitizensConfig;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.text.TextComponentString;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * Receives chat messages longer than the vanilla limit. Slash-prefixed text is
 * executed as a command; other text is offered to @citizen AI addressing and
 * broadcast as normal chat.
 */
public class LongChatHandler implements IMessageHandler<LongChatPacket, IMessage> {
    @Override
    public IMessage onMessage(LongChatPacket message, MessageContext ctx) {
        final EntityPlayerMP player = ctx.getServerHandler().player;
        if (player == null) {
            return null;
        }
        final String text = message.getText();
        player.getServer().addScheduledTask(new Runnable() {
            @Override
            public void run() {
                handle(player, text);
            }
        });
        return null;
    }

    private static void handle(EntityPlayerMP player, String text) {
        String trimmed = text == null ? "" : text.trim();
        if (trimmed.isEmpty()) {
            return;
        }
        if (trimmed.length() > AiCitizensConfig.maxPromptLength) {
            player.sendMessage(new TextComponentString("\u00a7cMessage too long."));
            return;
        }
        if (trimmed.startsWith("/")) {
            player.getServer().getCommandManager().executeCommand(player, trimmed.substring(1));
        } else {
            try {
                CitizenChatEvents.handleChatMessage(player, trimmed);
            } catch (Throwable ignored) {
            }
            player.getServer().sendMessage(new TextComponentString("<" + player.getName() + "> " + trimmed));
        }
    }
}
