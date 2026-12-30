package com.itamio.aicitizens.client;

import com.itamio.aicitizens.script.PosExpander;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraftforge.client.event.ClientChatEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * Client-side `$pos` shorthand: while typing in the chat bar, `$pos ` (typed
 * "$pos" then space) is replaced with the player's current block coordinates.
 * A ClientChatEvent fallback replaces any bare `$pos` left at send time.
 */
@SideOnly(Side.CLIENT)
public final class ClientPosExpander {
    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event == null || event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.player == null) {
            return;
        }
        GuiScreen screen = mc.currentScreen;
        if (!(screen instanceof GuiChat)) {
            return;
        }
        GuiTextField field = findInputField(screen);
        if (field == null) {
            return;
        }
        String text = field.getText();
        if (text == null || text.indexOf('$') < 0) {
            return;
        }
        String replaced = PosExpander.expandTrailingSpace(text,
                (int) Math.floor(mc.player.posX), (int) Math.floor(mc.player.posY), (int) Math.floor(mc.player.posZ));
        if (!replaced.equals(text)) {
            int cursor = field.getCursorPosition();
            int diff = replaced.length() - text.length();
            field.setText(replaced);
            try {
                field.setCursorPosition(Math.max(0, Math.min(replaced.length(), cursor + diff)));
            } catch (Throwable ignored) {
            }
        }
    }

    @SubscribeEvent
    public void onClientChat(ClientChatEvent event) {
        if (event == null || event.getMessage() == null || event.getMessage().indexOf('$') < 0) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.player == null) {
            return;
        }
        String expanded = PosExpander.expand(event.getMessage(),
                (int) Math.floor(mc.player.posX), (int) Math.floor(mc.player.posY), (int) Math.floor(mc.player.posZ));
        if (!expanded.equals(event.getMessage())) {
            event.setMessage(expanded);
        }
    }

    private static GuiTextField findInputField(GuiScreen screen) {
        Class<?> type = screen.getClass();
        while (type != null && type != Object.class) {
            try {
                for (Field field : type.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers())) {
                        continue;
                    }
                    if (GuiTextField.class.isAssignableFrom(field.getType())) {
                        field.setAccessible(true);
                        Object value = field.get(screen);
                        if (value instanceof GuiTextField) {
                            return (GuiTextField) value;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            type = type.getSuperclass();
        }
        return null;
    }
}
