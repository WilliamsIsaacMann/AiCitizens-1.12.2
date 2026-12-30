package com.itamio.aicitizens.script;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import java.util.Locale;

/** Inventory inspection and best-tool selection for citizens. */
public final class CitizenInventory {
    private CitizenInventory() {
    }

    public static String itemId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return "empty";
        }
        ResourceLocation name = stack.getItem().getRegistryName();
        return name == null ? stack.getDisplayName() : name.toString();
    }

    /** Human/model readable inventory summary. */
    public static String describe(EntityPlayerMP player) {
        StringBuilder out = new StringBuilder();
        ItemStack selected = player.inventory.getStackInSlot(player.inventory.currentItem);
        out.append("selected_slot=").append(player.inventory.currentItem).append(" item=").append(itemId(selected));
        StringBuilder items = new StringBuilder();
        for (int slot = 0; slot <= 36; slot++) {
            if (slot == 36) {
                slot = 40; // offhand (armor slots 37-39 are skipped)
            }
            ItemStack stack = player.inventory.getStackInSlot(slot);
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            if (items.length() > 0) {
                items.append("; ");
            }
            items.append(slot).append('=').append(itemId(stack)).append(" x").append(stack.getCount());
            if (stack.isItemStackDamageable()) {
                items.append(" [dur ").append(stack.getMaxDamage() - stack.getItemDamage()).append('/').append(stack.getMaxDamage()).append(']');
            }
            if (items.length() > 1400) {
                items.append("; ...");
                break;
            }
        }
        if (items.length() == 0) {
            out.append("; inventory empty");
        } else {
            out.append("; ").append(items);
        }
        return out.toString();
    }

    /**
     * Returns the best inventory slot for mining this state: tools that can
     * harvest the block are preferred, then the highest destroy speed (> 1).
     * Returns -1 when no tool beats bare hands.
     */
    public static int bestToolSlot(EntityPlayerMP player, IBlockState state) {
        int bestSlot = -1;
        float bestScore = 0.0F;
        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = player.inventory.getStackInSlot(slot);
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            float speed;
            boolean harvest = false;
            try {
                speed = stack.getDestroySpeed(state);
                try {
                    harvest = stack.canHarvestBlock(state);
                } catch (Throwable ignored) {
                }
            } catch (Throwable ignored) {
                continue;
            }
            float score = (harvest ? 1000.0F : 0.0F) + speed;
            if (speed > 1.0F && score > bestScore) {
                bestScore = score;
                bestSlot = slot;
            }
        }
        return bestSlot;
    }

    public static float toolSpeed(ItemStack stack, IBlockState state) {
        try {
            return stack == null || stack.isEmpty() ? 1.0F : stack.getDestroySpeed(state);
        } catch (Throwable ignored) {
            return 1.0F;
        }
    }

    /** Makes the given inventory slot the held item, swapping it into the hotbar if needed. */
    public static boolean equipSlot(EntityPlayerMP player, int slot) {
        if (slot < 0 || slot >= 36) {
            return false;
        }
        if (slot < 9) {
            player.inventory.currentItem = slot;
            return true;
        }
        ItemStack moving = player.inventory.getStackInSlot(slot);
        if (moving == null || moving.isEmpty()) {
            return false;
        }
        int hotbar = player.inventory.currentItem;
        if (hotbar < 0 || hotbar > 8) {
            hotbar = 0;
        }
        ItemStack existing = player.inventory.getStackInSlot(hotbar);
        player.inventory.setInventorySlotContents(slot, existing == null ? ItemStack.EMPTY : existing);
        player.inventory.setInventorySlotContents(hotbar, moving);
        player.inventory.currentItem = hotbar;
        return true;
    }

    /** Finds a block item in the inventory matching the optional filter, or -1. */
    public static int findBlockSlot(EntityPlayerMP player, String filter) {
        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = player.inventory.getStackInSlot(slot);
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            Block block = Block.getBlockFromItem(stack.getItem());
            if (block == null || block == net.minecraft.init.Blocks.AIR) {
                continue;
            }
            ResourceLocation name = block.getRegistryName();
            if (name == null) {
                continue;
            }
            if (filter == null || filter.trim().isEmpty() || "any".equalsIgnoreCase(filter.trim())
                    || ScriptParser.matchesBlockFilter(name.toString().toLowerCase(Locale.ROOT), filter)) {
                return slot;
            }
        }
        return -1;
    }

    public static int blockCount(EntityPlayerMP player, String filter) {
        int total = 0;
        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = player.inventory.getStackInSlot(slot);
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            Block block = Block.getBlockFromItem(stack.getItem());
            if (block == null || block == net.minecraft.init.Blocks.AIR) {
                continue;
            }
            ResourceLocation name = block.getRegistryName();
            if (name == null) {
                continue;
            }
            if (filter == null || filter.trim().isEmpty() || "any".equalsIgnoreCase(filter.trim())
                    || ScriptParser.matchesBlockFilter(name.toString().toLowerCase(Locale.ROOT), filter)) {
                total += stack.getCount();
            }
        }
        return total;
    }
}
