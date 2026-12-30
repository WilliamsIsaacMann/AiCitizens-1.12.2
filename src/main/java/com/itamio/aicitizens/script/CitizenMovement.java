package com.itamio.aicitizens.script;

import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.MoverType;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.math.BlockPos;

/** Shared server-side walking and looking helpers for script tasks. */
public final class CitizenMovement {
    private CitizenMovement() {
    }

    /** Direct server-side walk toward a horizontal point; jumps or sidesteps when blocked. */
    public static boolean moveToward(EntityPlayerMP player, double x, double z) {
        double dx = x - player.posX;
        double dz = z - player.posZ;
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance < 0.9D) {
            return true;
        }
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        player.rotationYaw = yaw;
        player.setRotationYawHead(yaw);

        BlockPos ahead = new BlockPos(x, player.posY, z);
        IBlockState state = player.world.getBlockState(ahead);
        if (state.getMaterial() == Material.LAVA
                || player.world.getBlockState(ahead.up()).getMaterial() == Material.LAVA) {
            return false;
        }

        double step = Math.min(0.23D, distance);
        double beforeX = player.posX;
        double beforeZ = player.posZ;
        player.move(MoverType.PLAYER, dx / distance * step, 0.0D, dz / distance * step);
        double moved = Math.abs(player.posX - beforeX) + Math.abs(player.posZ - beforeZ);
        if (moved < step * 0.15D) {
            if (player.onGround) {
                player.motionY = 0.42D;
            } else {
                player.move(MoverType.PLAYER, -dz / distance * step * 0.8D, 0.0D, dx / distance * step * 0.8D);
            }
        }
        return distance < 2.0D;
    }

    public static void lookAt(EntityPlayerMP player, BlockPos pos) {
        double dx = pos.getX() + 0.5D - player.posX;
        double dy = pos.getY() + 0.5D - (player.posY + player.getEyeHeight());
        double dz = pos.getZ() + 0.5D - player.posZ;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        player.rotationYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        player.rotationPitch = (float) (-Math.toDegrees(Math.atan2(dy, horizontal)));
        player.setRotationYawHead(player.rotationYaw);
    }

    public static double distanceSq(EntityPlayerMP player, BlockPos pos) {
        double dx = pos.getX() + 0.5D - player.posX;
        double dy = pos.getY() + 0.5D - player.posY;
        double dz = pos.getZ() + 0.5D - player.posZ;
        return dx * dx + dy * dy + dz * dz;
    }
}
