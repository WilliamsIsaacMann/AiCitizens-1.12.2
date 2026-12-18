package com.itamio.aicitizens.citizen;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.EnumPacketDirection;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.util.text.ITextComponent;

import java.net.InetSocketAddress;
import java.net.SocketAddress;

/**
 * Local packet-sinking connection: lets a citizen join the server as a real
 * EntityPlayerMP without a TCP client. Adapted from the proven AiPlayers 1.12.2 path.
 */
public final class CitizenNetworkManager extends NetworkManager {
    private EmbeddedChannel embedded;

    public CitizenNetworkManager() throws Exception {
        super(EnumPacketDirection.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel();
        this.embedded = channel;
        channel.pipeline().addLast("aicitizens_sink", this);
        channelActive(channel.pipeline().context(this));
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) throws Exception {
        super.channelActive(ctx);
    }

    @Override
    public void sendPacket(Packet<?> packet) {
        // No real client: outbound packets are intentionally discarded.
    }

    @Override
    public void sendPacket(Packet<?> packet,
                           io.netty.util.concurrent.GenericFutureListener<? extends io.netty.util.concurrent.Future<? super Void>> listener,
                           io.netty.util.concurrent.GenericFutureListener<? extends io.netty.util.concurrent.Future<? super Void>>... listeners) {
        // Discard; never complete listeners that expect a socket write.
    }

    @Override
    public void closeChannel(ITextComponent message) {
        // Lifecycle is controlled by /aic, not by a socket.
    }

    @Override
    public boolean isLocalChannel() {
        return true;
    }

    @Override
    public SocketAddress getRemoteAddress() {
        return new InetSocketAddress("127.0.0.1", 0);
    }

    /** Closes the local channel so the server can shut down cleanly. */
    public void shutdown() {
        try {
            if (embedded != null) {
                embedded.close();
            }
        } catch (Exception ignored) {
        }
    }
}
