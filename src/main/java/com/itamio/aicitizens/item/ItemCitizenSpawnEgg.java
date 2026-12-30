package com.itamio.aicitizens.item;

import com.itamio.aicitizens.citizen.CitizenManager;
import com.itamio.aicitizens.citizen.CitizenPlayer;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.World;

/**
 * Use on a block to spawn an AI citizen at that exact block; the citizen's
 * spawn point (home) is set to the spot where it was spawned and survives
 * restarts and deaths. Citizens spawned this way start idle and wait for
 * /aic ai or @name chat instructions.
 */
public final class ItemCitizenSpawnEgg extends Item {
    @Override
    public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
        if (world == null || player == null) {
            return new ActionResult<ItemStack>(EnumActionResult.PASS, player == null ? ItemStack.EMPTY : player.getHeldItem(hand));
        }
        if (world.isRemote) {
            return new ActionResult<ItemStack>(EnumActionResult.SUCCESS, player.getHeldItem(hand));
        }
        if (!(player instanceof EntityPlayerMP)) {
            return new ActionResult<ItemStack>(EnumActionResult.PASS, ItemStack.EMPTY);
        }
        EntityPlayerMP mp = (EntityPlayerMP) player;
        ItemStack stack = mp.getHeldItem(hand);
        if (stack == null || stack.isEmpty() || stack.getItem() != ItemBank.SPAWN_EGG) {
            return new ActionResult<ItemStack>(EnumActionResult.PASS, stack == null ? ItemStack.EMPTY : stack);
        }
        Vec3d eye = mp.getPositionEyes(1.0F);
        Vec3d look = mp.getLookVec();
        Vec3d end = eye.add(look.scale(6.0D));
        RayTraceResult hit = world.rayTraceBlocks(eye, end, false, true, false);
        if (hit == null || hit.typeOfHit != RayTraceResult.Type.BLOCK || hit.getBlockPos() == null || hit.sideHit == null) {
            mp.sendMessage(new TextComponentString("\u00a7c[Ai Citizens] Aim at a block to spawn a citizen there."));
            return new ActionResult<ItemStack>(EnumActionResult.FAIL, stack);
        }
        BlockPos clicked = hit.getBlockPos().offset(hit.sideHit);
        MinecraftServer server = mp.getServer();
        if (server == null) {
            return new ActionResult<ItemStack>(EnumActionResult.PASS, stack);
        }
        try {
            CitizenPlayer citizen = CitizenManager.instance().spawnFromEgg(server, mp, clicked);
            if (!mp.capabilities.isCreativeMode) {
                stack.shrink(1);
            }
            mp.sendMessage(new TextComponentString("\u00a7a[Ai Citizens] Spawned \u00a7f" + citizen.name
                    + "\u00a7a at (" + (int) Math.floor(citizen.spawnX) + ", " + (int) Math.floor(citizen.spawnY)
                    + ", " + (int) Math.floor(citizen.spawnZ) + "). Its spawn point is set there."));
            mp.sendMessage(new TextComponentString("\u00a77Program it with \u00a7f/aic ai " + citizen.name
                    + " <what to do>\u00a77 or chat \u00a7f@" + citizen.name + " <what to do>"));
            return new ActionResult<ItemStack>(EnumActionResult.SUCCESS, stack);
        } catch (Throwable failure) {
            mp.sendMessage(new TextComponentString("\u00a7c[Ai Citizens] Could not spawn citizen: " + failure.getMessage()));
            return new ActionResult<ItemStack>(EnumActionResult.FAIL, stack);
        }
    }
}
