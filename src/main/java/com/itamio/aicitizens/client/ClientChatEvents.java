package com.itamio.aicitizens.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.input.Keyboard;

/** Swaps the vanilla chat screen for the long-message version (same as AI Task). */
@SideOnly(Side.CLIENT)
public final class ClientChatEvents {
    @SubscribeEvent
    public void onGuiOpen(GuiOpenEvent event) {
        GuiScreen gui = event == null ? null : event.getGui();
        if (gui == null || gui instanceof GuiChatLong) {
            return;
        }
        // Take over vanilla chat AND AITask's long-chat screen (whichever GuiOpen
        // handler fires first) so $pos and @citizen work identically with both mods.
        boolean vanillaChat = gui.getClass() == GuiChat.class;
        boolean aiTaskLongChat = "com.itamio.aitask.client.GuiChatLong".equals(gui.getClass().getName());
        if (!vanillaChat && !aiTaskLongChat) {
            return;
        }
        String prefix = Keyboard.isKeyDown(Minecraft.getMinecraft().gameSettings.keyBindCommand.getKeyCode()) ? "/" : "";
        event.setGui(new GuiChatLong(prefix));
    }
}
