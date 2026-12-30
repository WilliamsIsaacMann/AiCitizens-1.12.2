package com.itamio.aicitizens.client;

import com.itamio.aicitizens.AiCitizensMod;
import com.itamio.aicitizens.net.LongChatPacket;
import net.minecraft.client.gui.GuiChat;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * Chat screen without the vanilla length limits. Messages longer than the
 * vanilla 100 character server limit are sent through the mod's own packet.
 */
@SideOnly(Side.CLIENT)
public class GuiChatLong extends GuiChat {
    private static final int MAX_LENGTH = 32000;
    private static final int VANILLA_SAFE_LENGTH = 90;

    public GuiChatLong(String defaultText) {
        super(defaultText);
    }

    @Override
    public void initGui() {
        super.initGui();
        if (this.inputField != null) {
            this.inputField.setMaxStringLength(MAX_LENGTH);
        }
    }

    @Override
    public void sendChatMessage(String message) {
        if (message != null && message.length() > VANILLA_SAFE_LENGTH) {
            AiCitizensMod.NETWORK.sendToServer(new LongChatPacket(message));
        } else {
            super.sendChatMessage(message);
        }
    }
}
