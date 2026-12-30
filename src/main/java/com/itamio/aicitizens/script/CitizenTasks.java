package com.itamio.aicitizens.script;

import com.itamio.aicitizens.AiCitizensMod;
import com.itamio.aicitizens.citizen.CitizenPlayer;
import com.itamio.aicitizens.config.AiCitizensConfig;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** All scripted citizen tasks. Each task runs inside CitizenScriptRunner once per server tick. */
public final class CitizenTasks {
    private CitizenTasks() {
    }

    static String number(double value) {
        if (!Double.isNaN(value) && !Double.isInfinite(value) && value == Math.rint(value)) {
            return String.valueOf((long) value);
        }
        return String.format(Locale.ROOT, "%.2f", value);
    }

    static String coords(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    static String coords(Entity entity) {
        return number(entity.posX) + " " + number(entity.posY) + " " + number(entity.posZ);
    }

    private abstract static class Base implements CitizenTask {
        private final String name;
        protected boolean done;
        protected String result = "";
        protected int age;
        protected final int maxAge;

        Base(String name, int maxAge) {
            this.name = name;
            this.maxAge = maxAge;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public final void tick(CitizenPlayer citizen, EntityPlayerMP player) {
            if (done) {
                return;
            }
            age++;
            try {
                step(citizen, player);
            } catch (Throwable failure) {
                AiCitizensMod.logger.warn("Citizen task {} failed: {}", name, failure.toString());
                fail("error: " + failure.getClass().getSimpleName() + ": " + failure.getMessage());
            }
            if (!done && maxAge > 0 && age > maxAge) {
                fail("timeout after " + (maxAge / 20) + "s");
            }
        }

        protected abstract void step(CitizenPlayer citizen, EntityPlayerMP player);

        protected void finish(String value) {
            done = true;
            result = value == null ? "" : value;
        }

        protected void fail(String reason) {
            finish(reason);
        }

        @Override
        public boolean isDone() {
            return done;
        }

        @Override
        public String result() {
            return result;
        }

        @Override
        public void cancel(String reason) {
            done = true;
            result = reason == null ? "cancelled" : reason;
        }
    }

    // ---------------- walk ----------------

    public static final class WalkTask extends Base {
        private final double x;
        private final double y;
        private final double z;
        private int stuck;
        private double lastX;
        private double lastZ;

        public WalkTask(double x, double y, double z) {
            super("walk", 20 * 120);
            this.x = x;
            this.y = y;
            this.z = z;
        }

        @Override
        protected void step(CitizenPlayer citizen, EntityPlayerMP player) {
            double dx = x - player.posX;
            double dz = z - player.posZ;
            double horizontal = Math.sqrt(dx * dx + dz * dz);
            if (lastX == 0.0D && lastZ == 0.0D) {
                lastX = player.posX;
                lastZ = player.posZ;
            }
            if (horizontal < 0.9D && y - player.posY <= 1.2D) {
                finish("arrived at (" + number(player.posX) + ", " + number(player.posY) + ", " + number(player.posZ) + ")");
                return;
            }
            if (horizontal < 1.4D && y - player.posY > 1.2D && player.onGround) {
                player.motionY = 0.42D;
            }
            if (horizontal >= 0.9D) {
                CitizenMovement.moveToward(player, x, z);
            }
            if (Math.abs(player.posX - lastX) + Math.abs(player.posZ - lastZ) < 0.01D) {
                stuck++;
            } else {
                stuck = 0;
            }
            lastX = player.posX;
            lastZ = player.posZ;
            if (stuck > 200) {
                fail("stuck trying to reach (" + number(x) + ", " + number(y) + ", " + number(z) + ") at (" + coords(player) + ")");
            }
        }
    }

    // ---------------- dig from -> to ----------------

    public static final class DigBoxTask extends Base {
        private final int minX;
        private final int minY;
        private final int minZ;
        private final int maxX;
        private final int maxY;
        private final int maxZ;
        private final String filter;
        private List<BlockPos> targets;
        private int index;
        private int mined;
        private int skipped;
        private boolean collecting;
        private int collectTicks;

        public DigBoxTask(int x1, int y1, int z1, int x2, int y2, int z2, String filter) {
            super("digfromto", 20 * 1200);
            this.minX = Math.min(x1, x2);
            this.minY = Math.min(y1, y2);
            this.minZ = Math.min(z1, z2);
            this.maxX = Math.max(x1, x2);
            this.maxY = Math.max(y1, y2);
            this.maxZ = Math.max(z1, z2);
            String f = filter == null ? null : filter.trim();
            this.filter = f == null || f.isEmpty() || "all".equalsIgnoreCase(f) || "*".equals(f) ? null : f;
        }

        @Override
        protected void step(CitizenPlayer citizen, EntityPlayerMP player) {
            if (targets == null) {
                if (!buildTargets(player)) {
                    return;
                }
            }
            if (collecting) {
                stepCollect(player);
                return;
            }
            int actions = 0;
            while (actions < 3 && !done) {
                BlockPos target = nextTarget(player);
                if (target == null) {
                    startCollecting(player);
                    return;
                }
                double distSq = CitizenMovement.distanceSq(player, target);
                if (distSq > 20.25D) {
                    double dx = target.getX() + 0.5D - player.posX;
                    double dz = target.getZ() + 0.5D - player.posZ;
                    double horizontal = Math.sqrt(dx * dx + dz * dz);
                    double above = target.getY() + 0.5D - player.posY;
                    boolean unreachableHigh = above > 4.2D && horizontal < 1.6D;
                    boolean unreachableLow = above < -5.5D && horizontal < 1.6D;
                    if (unreachableHigh || unreachableLow) {
                        index++;
                        skipped++;
                        continue;
                    }
                    CitizenMovement.moveToward(player, target.getX() + 0.5D, target.getZ() + 0.5D);
                    return;
                }
                IBlockState before = player.world.getBlockState(target);
                CitizenMovement.lookAt(player, target);
                int slot = CitizenInventory.bestToolSlot(player, before);
                if (slot >= 0) {
                    CitizenInventory.equipSlot(player, slot);
                }
                player.interactionManager.tryHarvestBlock(target);
                IBlockState after = player.world.getBlockState(target);
                if (after.getBlock() != before.getBlock()) {
                    mined++;
                } else {
                    skipped++;
                }
                index++;
                actions++;
            }
        }

        private boolean buildTargets(EntityPlayerMP player) {
            long dx = (long) maxX - minX + 1;
            long dy = (long) maxY - minY + 1;
            long dz = (long) maxZ - minZ + 1;
            long volume = dx * dy * dz;
            if (volume <= 0 || volume > AiCitizensConfig.maxScriptDigVolume) {
                fail("area too large (" + volume + " blocks, max " + AiCitizensConfig.maxScriptDigVolume + ")");
                return false;
            }
            final double px = player.posX;
            final double py = player.posY;
            final double pz = player.posZ;
            List<BlockPos> positions = new ArrayList<BlockPos>((int) volume);
            for (int x = minX; x <= maxX; x++) {
                for (int y = minY; y <= maxY; y++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        positions.add(new BlockPos(x, y, z));
                    }
                }
            }
            Collections.sort(positions, new Comparator<BlockPos>() {
                @Override
                public int compare(BlockPos a, BlockPos b) {
                    double da = (a.getX() + 0.5D - px) * (a.getX() + 0.5D - px)
                            + (a.getY() + 0.5D - py) * (a.getY() + 0.5D - py)
                            + (a.getZ() + 0.5D - pz) * (a.getZ() + 0.5D - pz);
                    double db = (b.getX() + 0.5D - px) * (b.getX() + 0.5D - px)
                            + (b.getY() + 0.5D - py) * (b.getY() + 0.5D - py)
                            + (b.getZ() + 0.5D - pz) * (b.getZ() + 0.5D - pz);
                    return Double.compare(da, db);
                }
            });
            targets = positions;
            index = 0;
            return true;
        }

        private BlockPos nextTarget(EntityPlayerMP player) {
            while (index < targets.size()) {
                BlockPos pos = targets.get(index);
                if (!player.world.isBlockLoaded(pos)) {
                    index++;
                    continue;
                }
                IBlockState state = player.world.getBlockState(pos);
                Block block = state.getBlock();
                if (block == Blocks.AIR || state.getMaterial().isLiquid()) {
                    index++;
                    continue;
                }
                if (player.world.getTileEntity(pos) != null) {
                    index++;
                    skipped++;
                    continue;
                }
                if (block.getBlockHardness(state, player.world, pos) < 0.0F) {
                    index++;
                    skipped++;
                    continue;
                }
                ResourceLocation name = block.getRegistryName();
                if (filter != null && (name == null || !ScriptParser.matchesBlockFilter(name.toString().toLowerCase(Locale.ROOT), filter))) {
                    index++;
                    continue;
                }
                return pos;
            }
            return null;
        }

        private void startCollecting(EntityPlayerMP player) {
            collecting = true;
            collectTicks = 0;
        }

        private void stepCollect(EntityPlayerMP player) {
            collectTicks++;
            EntityItem nearest = nearestItem(player, 8.0D);
            if (nearest == null) {
                if (collectTicks >= 2) {
                    finish("dug " + mined + " block(s)" + (skipped > 0 ? " (skipped " + skipped + ")" : ""));
                }
                return;
            }
            if (nearest.getDistanceSq(player) > 1.44D) {
                CitizenMovement.moveToward(player, nearest.posX, nearest.posZ);
            }
            if (collectTicks > 160) {
                finish("dug " + mined + " block(s)" + (skipped > 0 ? " (skipped " + skipped + ")" : ""));
            }
        }
    }

    // ---------------- collect ----------------

    public static final class CollectTask extends Base {
        public CollectTask() {
            super("collect", 20 * 60);
        }

        @Override
        protected void step(CitizenPlayer citizen, EntityPlayerMP player) {
            EntityItem nearest = nearestItem(player, 12.0D);
            if (nearest == null) {
                finish("no items nearby");
                return;
            }
            if (nearest.getDistanceSq(player) > 1.44D) {
                CitizenMovement.moveToward(player, nearest.posX, nearest.posZ);
            }
        }
    }

    static EntityItem nearestItem(EntityPlayerMP player, double radius) {
        EntityItem nearest = null;
        double best = radius * radius;
        for (Entity entity : player.world.getEntitiesWithinAABB(EntityItem.class, player.getEntityBoundingBox().grow(radius))) {
            if (!(entity instanceof EntityItem) || !entity.isEntityAlive()) {
                continue;
            }
            double distance = entity.getDistanceSq(player);
            if (distance < best) {
                best = distance;
                nearest = (EntityItem) entity;
            }
        }
        return nearest;
    }

    // ---------------- place ----------------

    public static final class PlaceTask extends Base {
        private final BlockPos target;
        private final String filter;
        private int attempts;

        public PlaceTask(int x, int y, int z, String filter) {
            super("place", 20 * 90);
            this.target = new BlockPos(x, y, z);
            String f = filter == null ? null : filter.trim();
            this.filter = f == null || f.isEmpty() || "any".equalsIgnoreCase(f) ? null : f;
        }

        @Override
        protected void step(CitizenPlayer citizen, EntityPlayerMP player) {
            if (!player.world.isBlockLoaded(target)) {
                fail("target chunk is not loaded");
                return;
            }
            IBlockState current = player.world.getBlockState(target);
            if (!player.world.isAirBlock(target) && !current.getMaterial().isReplaceable()) {
                finish("target already occupied");
                return;
            }
            if (CitizenMovement.distanceSq(player, target) > 20.25D) {
                CitizenMovement.moveToward(player, target.getX() + 0.5D, target.getZ() + 0.5D);
                return;
            }
            int slot = CitizenInventory.findBlockSlot(player, filter);
            if (slot < 0) {
                fail("no matching block in inventory");
                return;
            }
            CitizenInventory.equipSlot(player, slot);
            ItemStack stack = player.inventory.getStackInSlot(player.inventory.currentItem);
            if (stack == null || stack.isEmpty()) {
                fail("no block selected");
                return;
            }
            EnumFacing face = findSupportFace(player, target);
            if (face == null) {
                attempts++;
                if (attempts > 40) {
                    fail("no solid block to place against at " + coords(target));
                }
                return;
            }
            BlockPos support = target.offset(face.getOpposite());
            CitizenMovement.lookAt(player, support);
            try {
                player.interactionManager.processRightClickBlock(player, player.world, stack,
                        EnumHand.MAIN_HAND, support, face, 0.5F, 0.5F, 0.5F);
            } catch (Throwable ignored) {
            }
            attempts++;
            if (!player.world.isAirBlock(target)) {
                IBlockState placed = player.world.getBlockState(target);
                if (!placed.getMaterial().isReplaceable()) {
                    finish("placed " + placed.getBlock().getRegistryName() + " at (" + coords(target) + ")");
                    return;
                }
            }
            if (attempts > 60) {
                fail("could not place a block at (" + coords(target) + ")");
            }
        }

        private static EnumFacing findSupportFace(EntityPlayerMP player, BlockPos target) {
            for (EnumFacing face : EnumFacing.values()) {
                BlockPos support = target.offset(face.getOpposite());
                if (!player.world.isBlockLoaded(support)) {
                    continue;
                }
                IBlockState state = player.world.getBlockState(support);
                if (!player.world.isAirBlock(support) && !state.getMaterial().isLiquid()
                        && !state.getMaterial().isReplaceable()) {
                    return face;
                }
            }
            return null;
        }
    }

    // ---------------- wait ----------------

    public static final class WaitTask extends Base {
        private final int ticks;

        public WaitTask(int ticks) {
            super("wait", ticks + 40);
            this.ticks = Math.max(1, ticks);
        }

        @Override
        protected void step(CitizenPlayer citizen, EntityPlayerMP player) {
            if (age >= ticks) {
                finish("waited " + ticks + " ticks");
            }
        }
    }

    // ---------------- instant query/chat tasks ----------------

    public static final class SayTask extends Base {
        private final String message;

        public SayTask(String message) {
            super("say", 20);
            this.message = message;
        }

        @Override
        protected void step(CitizenPlayer citizen, EntityPlayerMP player) {
            MinecraftServer server = player.getServer();
            if (server == null) {
                fail("no server");
                return;
            }
            server.sendMessage(new TextComponentString("<" + citizen.name + "> " + message));
            AiCitizensMod.logger.info("Citizen {} says: {}", citizen.name, message);
            finish("said: " + message);
        }
    }

    public static final class InventoryTask extends Base {
        public InventoryTask() {
            super("inventory", 20);
        }

        @Override
        protected void step(CitizenPlayer citizen, EntityPlayerMP player) {
            finish(CitizenInventory.describe(player));
        }
    }

    public static final class BestToolTask extends Base {
        private final String blockId;

        public BestToolTask(String blockId) {
            super("besttool", 20);
            this.blockId = blockId;
        }

        @Override
        protected void step(CitizenPlayer citizen, EntityPlayerMP player) {
            String id = ScriptParser.normalizeBlockId(blockId);
            Block block = Block.getBlockFromName(id);
            if (block == null || block == Blocks.AIR) {
                fail("unknown block " + blockId);
                return;
            }
            IBlockState state = block.getDefaultState();
            int slot = CitizenInventory.bestToolSlot(player, state);
            if (slot < 0) {
                fail("no suitable tool for " + id + " in inventory");
                return;
            }
            CitizenInventory.equipSlot(player, slot);
            ItemStack tool = player.inventory.getStackInSlot(player.inventory.currentItem);
            finish("selected " + CitizenInventory.itemId(tool) + " (slot " + player.inventory.currentItem
                    + ", speed " + number(CitizenInventory.toolSpeed(tool, state)) + ") for " + id);
        }
    }

    public static final class PositionTask extends Base {
        public PositionTask() {
            super("pos", 20);
        }

        @Override
        protected void step(CitizenPlayer citizen, EntityPlayerMP player) {
            finish("position=(" + coords(player) + ") dim=" + player.dimension
                    + " yaw=" + number(player.rotationYaw) + " pitch=" + number(player.rotationPitch));
        }
    }

    public static final class StatusTask extends Base {
        public StatusTask() {
            super("status", 20);
        }

        @Override
        protected void step(CitizenPlayer citizen, EntityPlayerMP player) {
            String current = citizen.scriptRunner == null ? "none" : citizen.scriptRunner.currentName();
            int queued = citizen.scriptRunner == null ? 0 : citizen.scriptRunner.queuedCount();
            String goal = citizen.brain == null ? "none" : citizen.brain.stateName();
            finish("current_task=" + current + " queued=" + queued + " profile_state=" + goal
                    + " health=" + number(player.getHealth()) + " position=(" + coords(player) + ")");
        }
    }
}
