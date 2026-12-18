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
        // NetHandlerPlayServer.update() normally drives EntityPlayerMP.onUpdateEntity(),
        // which is where the vanilla player collision loop (item pickup) lives. The world
        // tick calls EntityPlayerMP.onUpdate(), NOT onUpdateEntity(), so a fake player
        // must still run this half itself. We skip the network position/keepalive checks.
        this.player.onUpdateEntity();
    }

    @Override
    public void onDisconnect(ITextComponent reason) {
        // Lifecycle is controlled by the mod.
    }
}
