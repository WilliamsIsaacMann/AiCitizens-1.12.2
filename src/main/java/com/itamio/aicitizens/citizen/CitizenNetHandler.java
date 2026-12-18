package com.itamio.aicitizens.citizen;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.NetworkManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.ITextComponent;

/** Play handler that never times out and never writes to a socket. */
public final class CitizenNetHandler extends NetHandlerPlayServer {
    public CitizenNetHandler(MinecraftServer server, NetworkManager manager, EntityPlayerMP player) {
        super(server, manager, player);
    }

    @Override
    public void update() {
        // No keepalive / timeout: the citizen is ticked through the normal player list.
    }

    @Override
    public void onDisconnect(ITextComponent reason) {
        // Lifecycle is controlled by the mod.
    }
}
