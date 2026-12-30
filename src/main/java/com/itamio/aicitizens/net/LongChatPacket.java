package com.itamio.aicitizens.net;

import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;

/** Client -> server packet carrying chat/command text longer than the vanilla 100-char limit. */
public class LongChatPacket implements IMessage {
    private String text;

    public LongChatPacket() {
    }

    public LongChatPacket(String text) {
        this.text = text;
    }

    public String getText() {
        return this.text;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.text = ByteBufUtils.readUTF8String(buf);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        ByteBufUtils.writeUTF8String(buf, this.text == null ? "" : this.text);
    }
}
