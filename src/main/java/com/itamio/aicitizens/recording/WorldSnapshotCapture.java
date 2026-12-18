package com.itamio.aicitizens.recording;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.Locale;

/** Captures a bounded, semantic summary of the blocks/entities around a recording. */
public final class WorldSnapshotCapture {
    private WorldSnapshotCapture() {
    }

    public static WorldSnapshot capture(EntityPlayerMP player, int radius) {
        WorldSnapshot snapshot = new WorldSnapshot();
        World world = player.world;
        int originX = (int) Math.floor(player.posX);
        int originY = (int) Math.floor(player.posY);
        int originZ = (int) Math.floor(player.posZ);
        snapshot.dim = player.dimension;
        snapshot.originX = originX;
        snapshot.originY = originY;
        snapshot.originZ = originZ;
        snapshot.radius = radius;
        snapshot.minY = Math.max(0, originY - 16);
        snapshot.maxY = Math.min(255, originY + 16);

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int y = snapshot.minY; y <= snapshot.maxY; y++) {
                    pos.setPos(originX + dx, y, originZ + dz);
                    if (!world.isBlockLoaded(pos)) {
                        continue;
                    }
                    IBlockState state = world.getBlockState(pos);
                    Block block = state.getBlock();
                    if (block == Blocks.AIR) {
                        continue;
                    }
                    String name = String.valueOf(block.getRegistryName());
                    snapshot.blockCounts.merge(name, 1, Integer::sum);
                    if (isNotable(name) && snapshot.notable.size() < 400) {
                        snapshot.notable.add(name + "@" + pos.getX() + "," + pos.getY() + "," + pos.getZ());
                    }
                }
            }
        }

        for (Entity entity : world.getEntitiesWithinAABBExcludingEntity(player,
                player.getEntityBoundingBox().grow(radius))) {
            String name = entity.getClass().getSimpleName();
            snapshot.entities.merge(name, 1, Integer::sum);
        }
        return snapshot;
    }

    private static boolean isNotable(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.contains("ore") || lower.contains("log") || lower.contains("chest")
                || lower.contains("furnace") || lower.contains("crafting_table") || lower.contains("water")
                || lower.contains("lava") || lower.contains("door") || lower.contains("bed")
                || lower.contains("anvil") || lower.contains("enchanting") || lower.contains("brewing")
                || lower.contains("spawner") || lower.contains("obsidian") || lower.contains("quartz")
                || lower.contains("glowstone") || lower.contains("diamond") || lower.contains("emerald");
    }
}
