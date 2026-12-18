package com.itamio.aicitizens.recording;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.player.PlayerPickupXpEvent;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.List;

/** Forge event bridge: every observed action of a recording player becomes a compact event. */
public final class RecorderEvents {

    private static EntityPlayerMP recording(Entity entity) {
        if (!(entity instanceof EntityPlayerMP)) {
            return null;
        }
        EntityPlayerMP player = (EntityPlayerMP) entity;
        return RecordingManager.isRecording(player.getUniqueID()) ? player : null;
    }

    private static RecordedEvent base(String type, EntityPlayerMP player) {
        RecordedEvent event = RecordedEvent.at(type, player.world.getTotalWorldTime(), player.dimension,
                player.posX, player.posY, player.posZ);
        event.yaw = player.rotationYaw;
        event.pitch = player.rotationPitch;
        return event;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onBreak(BlockEvent.BreakEvent event) {
        EntityPlayerMP player = recording(event.getPlayer());
        if (player == null) {
            return;
        }
        RecordedEvent recorded = RecordedEvent.at("break", player.world.getTotalWorldTime(), player.dimension,
                event.getPos().getX() + 0.5D, event.getPos().getY() + 0.5D, event.getPos().getZ() + 0.5D);
        Block block = event.getState().getBlock();
        recorded.block = String.valueOf(block.getRegistryName());
        ItemStack held = player.getHeldItemMainhand();
        recorded.detail = held.isEmpty() ? "hand" : String.valueOf(held.getItem().getRegistryName());
        RecordingManager.record(player, recorded);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDrops(BlockEvent.HarvestDropsEvent event) {
        EntityPlayerMP player = recording(event.getHarvester());
        if (player == null) {
            return;
        }
        RecordedEvent recorded = RecordedEvent.at("drops", player.world.getTotalWorldTime(), player.dimension,
                event.getPos().getX() + 0.5D, event.getPos().getY() + 0.5D, event.getPos().getZ() + 0.5D);
        recorded.block = String.valueOf(event.getState().getBlock().getRegistryName());
        StringBuilder drops = new StringBuilder();
        for (ItemStack stack : event.getDrops()) {
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            if (drops.length() > 0) {
                drops.append(", ");
            }
            drops.append(stack.getItem().getRegistryName()).append(" x").append(stack.getCount());
        }
        recorded.detail = drops.toString();
        RecordingManager.record(player, recorded);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event instanceof BlockEvent.EntityMultiPlaceEvent) {
            return; // handled by onMultiPlace with every affected position
        }
        EntityPlayerMP player = recording(event.getEntity());
        if (player == null) {
            return;
        }
        RecordedEvent recorded = RecordedEvent.at("place", player.world.getTotalWorldTime(), player.dimension,
                event.getPos().getX() + 0.5D, event.getPos().getY() + 0.5D, event.getPos().getZ() + 0.5D);
        recorded.block = String.valueOf(event.getPlacedBlock().getBlock().getRegistryName());
        RecordingManager.record(player, recorded);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onMultiPlace(BlockEvent.EntityMultiPlaceEvent event) {
        EntityPlayerMP player = recording(event.getEntity());
        if (player == null) {
            return;
        }
        List<BlockSnapshot> snapshots = event.getReplacedBlockSnapshots();
        for (BlockSnapshot snapshot : snapshots) {
            BlockPos pos = snapshot.getPos();
            RecordedEvent recorded = RecordedEvent.at("place", player.world.getTotalWorldTime(), player.dimension,
                    pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
            net.minecraft.block.state.IBlockState placed = snapshot.getCurrentBlock();
            if (placed == null) {
                placed = snapshot.getReplacedBlock();
            }
            recorded.block = placed == null ? "unknown" : String.valueOf(placed.getBlock().getRegistryName());
            RecordingManager.record(player, recorded);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        EntityPlayerMP player = recording(event.getEntityPlayer());
        if (player == null) {
            return;
        }
        RecordedEvent recorded = RecordedEvent.at("interact", player.world.getTotalWorldTime(), player.dimension,
                event.getPos().getX() + 0.5D, event.getPos().getY() + 0.5D, event.getPos().getZ() + 0.5D);
        recorded.block = String.valueOf(player.world.getBlockState(event.getPos()).getBlock().getRegistryName());
        recorded.detail = "right_click_block " + itemName(event.getItemStack()) + " face=" + event.getFace();
        RecordingManager.record(player, recorded);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        EntityPlayerMP player = recording(event.getEntityPlayer());
        if (player == null) {
            return;
        }
        RecordedEvent recorded = base("use_item", player);
        recorded.item = itemName(event.getItemStack());
        RecordingManager.record(player, recorded);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        EntityPlayerMP player = recording(event.getEntityPlayer());
        if (player == null) {
            return;
        }
        RecordedEvent recorded = base("interact_entity", player);
        recorded.detail = String.valueOf(event.getTarget().getClass().getSimpleName());
        RecordingManager.record(player, recorded);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        EntityPlayerMP player = recording(event.getEntityPlayer());
        if (player == null) {
            return;
        }
        RecordedEvent recorded = RecordedEvent.at("hit_block", player.world.getTotalWorldTime(), player.dimension,
                event.getPos().getX() + 0.5D, event.getPos().getY() + 0.5D, event.getPos().getZ() + 0.5D);
        recorded.block = String.valueOf(player.world.getBlockState(event.getPos()).getBlock().getRegistryName());
        RecordingManager.record(player, recorded);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onItemPickup(EntityItemPickupEvent event) {
        EntityPlayerMP player = recording(event.getEntityPlayer());
        if (player == null) {
            return;
        }
        EntityItem entityItem = event.getItem();
        ItemStack stack = entityItem.getItem();
        RecordedEvent recorded = RecordedEvent.at("pickup", player.world.getTotalWorldTime(), player.dimension,
                entityItem.posX, entityItem.posY, entityItem.posZ);
        if (stack != null && !stack.isEmpty()) {
            recorded.item = String.valueOf(stack.getItem().getRegistryName());
            recorded.count = stack.getCount();
        }
        RecordingManager.record(player, recorded);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onXpPickup(PlayerPickupXpEvent event) {
        EntityPlayerMP player = recording(event.getEntityPlayer());
        if (player == null) {
            return;
        }
        RecordedEvent recorded = base("xp", player);
        recorded.detail = "xp_orb";
        RecordingManager.record(player, recorded);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onAttack(AttackEntityEvent event) {
        EntityPlayerMP player = recording(event.getEntityPlayer());
        if (player == null) {
            return;
        }
        RecordedEvent recorded = base("attack", player);
        recorded.detail = String.valueOf(event.getTarget().getClass().getSimpleName());
        RecordingManager.record(player, recorded);
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof EntityPlayerMP)) {
            return;
        }
        EntityPlayerMP player = (EntityPlayerMP) event.player;
        if (player.world.isRemote) {
            return;
        }
        RecordingManager.sampleMovement(player);
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.player instanceof EntityPlayerMP)) {
            return;
        }
        EntityPlayerMP player = (EntityPlayerMP) event.player;
        if (RecordingManager.isRecording(player.getUniqueID())) {
            try {
                RecordingManager.stop(player);
            } catch (Throwable ignored) {
            }
        }
    }

    private static String itemName(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return "empty";
        }
        return String.valueOf(stack.getItem().getRegistryName());
    }
}
