package com.itamio.aicitizens.citizen;

import com.itamio.aicitizens.AiCitizensMod;
import com.itamio.aicitizens.config.AiCitizensConfig;
import com.itamio.aicitizens.generalization.BehaviorProfile;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.entity.MoverType;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Deterministic state machine that executes one generalized behavior profile:
 * navigate -> find target -> mine (vanilla player path) -> collect -> return home,
 * with bounded, seeded variations. The LLM never drives individual actions.
 */
public final class CitizenBrain {
    private enum State {IDLE, MINE, COLLECT, PATROL, RETURN_HOME, PLACE, PAUSE}

    private static final int SCAN_BUDGET = 450;

    private final CitizenPlayer citizen;
    private State state = State.IDLE;
    private BehaviorProfile.Goal goal;
    private BehaviorProfile.Region region;
    private BlockPos target;
    private int minedThisGoal;
    private int goalTicks;
    private int noTargetTicks;
    private int pauseTicks;
    private int collectTicks;
    private int stuckTicks;
    private int lastProgress;
    private int pathWaypoints;
    private double lastX;
    private double lastZ;
    private final Set<Long> failedTargets = new HashSet<Long>();

    public CitizenBrain(CitizenPlayer citizen) {
        this.citizen = citizen;
        this.lastX = citizen.entity == null ? 0 : citizen.entity.posX;
        this.lastZ = citizen.entity == null ? 0 : citizen.entity.posZ;
    }

    public String stateName() {
        return state + (goal == null ? "" : ":" + goal.type);
    }

    public void tick() {
        EntityPlayerMP player = citizen.entity;
        if (player == null || player.isDead || !player.isEntityAlive() || player.world == null) {
            return;
        }
        // Programmed scripts (from the AI programmer or /aic script) run before the
        // profile state machine; while a script is active the profile brain pauses.
        if (citizen.scriptRunner != null && citizen.scriptRunner.tick(citizen, player)) {
            return;
        }
        if (pauseTicks > 0) {
            pauseTicks--;
            state = State.PAUSE;
            return;
        }
        if (goal == null) {
            chooseGoal();
            if (goal == null) {
                pauseTicks = 40;
                return;
            }
        }
        goalTicks++;
        try {
            switch (goal.type) {
                case "mine":
                    tickMine(player);
                    break;
                case "collect":
                    tickCollect(player);
                    break;
                case "patrol":
                    tickPatrol(player);
                    break;
                case "return_home":
                    tickReturnHome(player);
                    break;
                case "place":
                    tickPlace(player);
                    break;
                default:
                    completeGoal("wait");
                    break;
            }
        } catch (Throwable failure) {
            AiCitizensMod.logger.warn("Citizen {} action failed: {}", citizen.name, failure.toString());
            failGoal("error");
        }
        if (goal != null && goalTicks > timeoutFor(goal.type)) {
            failGoal("timeout");
        }
        trackStuck(player);
    }

    private void chooseGoal() {
        if (citizen.profile == null || citizen.profile.goals.isEmpty()) {
            return;
        }
        BehaviorProfile.Goal picked = citizen.profile.pickGoal(citizen.random);
        if (picked == null) {
            return;
        }
        goal = picked.copy();
        region = citizen.profile.region(goal.region);
        minedThisGoal = 0;
        goalTicks = 0;
        noTargetTicks = 0;
        collectTicks = 0;
        stuckTicks = 0;
        pathWaypoints = 0;
        target = null;
        // Seeded variation of the work amount (never below 1).
        double jitterRange = goal.countPerCycle * goal.variation * citizen.profile.variation
                * AiCitizensConfig.variationMultiplier * 0.5D;
        if (jitterRange > 0.5D) {
            int jitter = (int) Math.round((citizen.random.nextDouble() * 2.0D - 1.0D) * jitterRange);
            goal.countPerCycle = Math.max(1, goal.countPerCycle + jitter);
        }
        state = stateFor(goal.type);
    }

    private static State stateFor(String type) {
        switch (type) {
            case "mine":
                return State.MINE;
            case "collect":
                return State.COLLECT;
            case "patrol":
                return State.PATROL;
            case "return_home":
                return State.RETURN_HOME;
            case "place":
                return State.PLACE;
            default:
                return State.PAUSE;
        }
    }

    private static int timeoutFor(String type) {
        switch (type) {
            case "mine":
                return 20 * 60 * 5;
            case "return_home":
                return 20 * 60 * 2;
            case "collect":
                return 20 * 60;
            default:
                return 20 * 90;
        }
    }

    // ---------------- mining ----------------

    private void tickMine(EntityPlayerMP player) {
        state = State.MINE;
        if (region == null) {
            failGoal("missing region");
            return;
        }
        if (tryCollect(player)) {
            return;
        }
        if (!region.contains(player.getPosition().getX(), player.getPosition().getY(), player.getPosition().getZ())
                && region.centerDistanceSq(player.posX, player.posZ) > 48.0D * 48.0D) {
            moveToward(player, region.centerX() + 0.5D, region.centerZ() + 0.5D);
            return;
        }
        if (target == null || !isValidTarget(player, target)) {
            target = findTarget(player);
            if (target == null) {
                noTargetTicks++;
                if (noTargetTicks > 120) {
                    completeGoal("no targets left");
                }
                return;
            }
        }
        noTargetTicks = 0;
        double dx = target.getX() + 0.5D - player.posX;
        double dy = target.getY() + 0.5D - player.posY;
        double dz = target.getZ() + 0.5D - player.posZ;
        if (dx * dx + dy * dy + dz * dz > 20.25D) {
            double jitter = 1.5D * citizen.profile.variation * AiCitizensConfig.variationMultiplier;
            double aimX = target.getX() + 0.5D + (citizen.random.nextDouble() * 2 - 1) * jitter;
            double aimZ = target.getZ() + 0.5D + (citizen.random.nextDouble() * 2 - 1) * jitter;
            moveToward(player, aimX, aimZ);
            return;
        }
        lookAt(player, target);
        equipBestTool(player, player.world.getBlockState(target));
        IBlockState before = player.world.getBlockState(target);
        player.interactionManager.tryHarvestBlock(target);
        IBlockState after = player.world.getBlockState(target);
        if (after.getBlock() != before.getBlock() || after.getBlock() == Blocks.AIR) {
            minedThisGoal++;
            target = null;
        } else {
            failedTargets.add(target.toLong());
            target = null;
        }
        if (minedThisGoal >= goal.countPerCycle) {
            completeGoal("mined " + minedThisGoal);
        }
    }

    private BlockPos findTarget(EntityPlayerMP player) {
        int budget = SCAN_BUDGET;
        List<BlockPos> candidates = new ArrayList<BlockPos>();
        BlockPos nearest = null;
        double nearestDistance = Double.MAX_VALUE;

        // Local scan first: the citizen is usually already inside the work area.
        BlockPos origin = player.getPosition();
        Random localRandom = citizen.random;
        for (int i = 0; i < 250 && budget > 0; i++) {
            budget--;
            BlockPos pos = origin.add(localRandom.nextInt(25) - 12, localRandom.nextInt(13) - 6, localRandom.nextInt(25) - 12);
            if (!region.contains(pos.getX(), pos.getY(), pos.getZ())) {
                continue;
            }
            if (!isValidTarget(player, pos)) {
                continue;
            }
            double distance = distanceSq(player, pos);
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = pos;
            }
            if (candidates.size() < 16) {
                candidates.add(pos);
            }
        }

        // Random samples across the whole region catch far-away ore veins and large digs.
        int widthX = region.maxX - region.minX + 1;
        int widthY = region.maxY - region.minY + 1;
        int widthZ = region.maxZ - region.minZ + 1;
        Random random = citizen.random;
        for (int i = 0; i < 220 && budget > 0; i++) {
            budget--;
            BlockPos pos = new BlockPos(region.minX + random.nextInt(Math.max(1, widthX)),
                    region.minY + random.nextInt(Math.max(1, widthY)),
                    region.minZ + random.nextInt(Math.max(1, widthZ)));
            if (!isValidTarget(player, pos)) {
                continue;
            }
            double distance = distanceSq(player, pos);
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = pos;
            }
            if (candidates.size() < 16) {
                candidates.add(pos);
            }
        }

        double variation = (goal == null ? 0.2D : goal.variation) * citizen.profile.variation
                * AiCitizensConfig.variationMultiplier;
        if (nearest != null && !candidates.isEmpty() && variation > 0 && random.nextDouble() < Math.min(0.45D, variation)) {
            return candidates.get(random.nextInt(candidates.size()));
        }
        return nearest;
    }

    private boolean isValidTarget(EntityPlayerMP player, BlockPos pos) {
        if (pos == null || failedTargets.contains(pos.toLong())) {
            return false;
        }
        World world = player.world;
        if (!world.isBlockLoaded(pos)) {
            return false;
        }
        IBlockState state = world.getBlockState(pos);
        Block block = state.getBlock();
        if (block == Blocks.AIR || state.getMaterial().isLiquid()) {
            return false;
        }
        if (!matchesTarget(String.valueOf(block.getRegistryName()))) {
            return false;
        }
        if (state.getBlock().getBlockHardness(state, world, pos) < 0) {
            return false;
        }
        if (world.getTileEntity(pos) != null) {
            return false; // never tear down containers/machines
        }
        return !nearRealPlayer(player, pos);
    }

    private boolean matchesTarget(String registryName) {
        if (registryName == null || goal == null || goal.targets == null) {
            return false;
        }
        String name = registryName.toLowerCase(java.util.Locale.ROOT);
        for (String target : goal.targets) {
            if (target == null) {
                continue;
            }
            String wanted = target.toLowerCase(java.util.Locale.ROOT);
            if (wanted.endsWith("*")) {
                if (name.startsWith(wanted.substring(0, wanted.length() - 1))) {
                    return true;
                }
            } else if (name.equals(wanted)) {
                return true;
            }
        }
        return false;
    }

    private boolean nearRealPlayer(EntityPlayerMP self, BlockPos pos) {
        double radius = AiCitizensConfig.protectRadius;
        if (radius <= 0) {
            return false;
        }
        for (Entity other : self.world.playerEntities) {
            if (other == self) {
                continue;
            }
            if (other instanceof EntityPlayerMP && CitizenManager.instance().isCitizen((EntityPlayerMP) other)) {
                continue;
            }
            if (other.getDistanceSq(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) < radius * radius) {
                return true;
            }
        }
        return false;
    }

    private void equipBestTool(EntityPlayerMP player, IBlockState state) {
        int bestSlot = -1;
        float bestSpeed = 1.0F;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = player.inventory.getStackInSlot(i);
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            float speed = stack.getDestroySpeed(state);
            if (speed > bestSpeed) {
                bestSpeed = speed;
                bestSlot = i;
            }
        }
        if (bestSlot >= 0) {
            player.inventory.currentItem = bestSlot;
            return;
        }
        for (int i = 9; i < 36; i++) {
            ItemStack stack = player.inventory.getStackInSlot(i);
            if (stack == null || stack.isEmpty() || stack.getDestroySpeed(state) <= 1.0F) {
                continue;
            }
            ItemStack hotbar = player.inventory.getStackInSlot(0);
            player.inventory.setInventorySlotContents(i, hotbar);
            player.inventory.setInventorySlotContents(0, stack);
            player.inventory.currentItem = 0;
            return;
        }
    }

    // ---------------- collecting ----------------

    private boolean tryCollect(EntityPlayerMP player) {
        EntityItem nearest = null;
        double nearestDistance = 64.0D;
        for (Entity entity : player.world.getEntitiesWithinAABB(EntityItem.class,
                player.getEntityBoundingBox().grow(8.0D))) {
            if (!(entity instanceof EntityItem) || !entity.isEntityAlive()) {
                continue;
            }
            double distance = entity.getDistanceSq(player);
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = (EntityItem) entity;
            }
        }
        if (nearest == null) {
            collectTicks = 0;
            return false;
        }
        collectTicks++;
        if (collectTicks > 240) {
            return false; // give up on a stuck drop, keep working
        }
        if (nearestDistance > 1.2D) {
            moveToward(player, nearest.posX, nearest.posZ);
        }
        return true;
    }

    private void tickCollect(EntityPlayerMP player) {
        state = State.COLLECT;
        if (!tryCollect(player)) {
            noTargetTicks++;
            if (noTargetTicks > 60) {
                completeGoal("nothing to collect");
            }
        }
    }

    // ---------------- patrol / home / place ----------------

    private void tickPatrol(EntityPlayerMP player) {
        state = State.PATROL;
        if (region == null) {
            failGoal("missing patrol region");
            return;
        }
        if (target == null) {
            int x = region.minX + citizen.random.nextInt(Math.max(1, region.maxX - region.minX + 1));
            int z = region.minZ + citizen.random.nextInt(Math.max(1, region.maxZ - region.minZ + 1));
            target = new BlockPos(x, region.minY, z);
        }
        if (moveToward(player, target.getX() + 0.5D, target.getZ() + 0.5D)) {
            pathWaypoints++;
            target = null;
            if (pathWaypoints >= Math.max(1, goal.countPerCycle)) {
                completeGoal("patrolled");
            }
        }
    }

    private void tickReturnHome(EntityPlayerMP player) {
        state = State.RETURN_HOME;
        BehaviorProfile.Location home = citizen.profile.home;
        if (home == null) {
            completeGoal("no home");
            return;
        }
        if (player.dimension != home.dim) {
            completeGoal("home is in another dimension");
            return;
        }
        if (moveToward(player, home.x, home.z)) {
            completeGoal("home");
        }
    }

    private void tickPlace(EntityPlayerMP player) {
        state = State.PLACE;
        if (region == null) {
            failGoal("missing place region");
            return;
        }
        if (target == null) {
            target = findPlaceTarget(player);
            if (target == null) {
                noTargetTicks++;
                if (noTargetTicks > 100) {
                    completeGoal("no place targets");
                }
                return;
            }
        }
        double dx = target.getX() + 0.5D - player.posX;
        double dy = target.getY() + 0.5D - player.posY;
        double dz = target.getZ() + 0.5D - player.posZ;
        if (dx * dx + dy * dy + dz * dz > 20.25D) {
            moveToward(player, target.getX() + 0.5D, target.getZ() + 0.5D);
            return;
        }
        lookAt(player, target);
        int slot = blockSlot(player);
        if (slot < 0) {
            completeGoal("no blocks to place");
            return;
        }
        player.inventory.currentItem = slot;
        ItemStack stack = player.inventory.getStackInSlot(slot);
        player.interactionManager.processRightClickBlock(player, (WorldServer) player.world, stack, EnumHand.MAIN_HAND,
                target, EnumFacing.UP, 0.5F, 1.0F, 0.5F);
        minedThisGoal++;
        target = null;
        if (minedThisGoal >= goal.countPerCycle) {
            completeGoal("placed");
        }
    }

    private BlockPos findPlaceTarget(EntityPlayerMP player) {
        for (int i = 0; i < 120; i++) {
            int x = region.minX + citizen.random.nextInt(Math.max(1, region.maxX - region.minX + 1));
            int y = region.minY + citizen.random.nextInt(Math.max(1, region.maxY - region.minY + 1));
            int z = region.minZ + citizen.random.nextInt(Math.max(1, region.maxZ - region.minZ + 1));
            BlockPos pos = new BlockPos(x, y, z);
            if (player.world.isAirBlock(pos) && !player.world.isAirBlock(pos.down()) && player.world.isBlockLoaded(pos)) {
                return pos;
            }
        }
        return null;
    }

    private int blockSlot(EntityPlayerMP player) {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = player.inventory.getStackInSlot(i);
            if (stack != null && !stack.isEmpty() && stack.getItem() instanceof net.minecraft.item.ItemBlock) {
                return i;
            }
        }
        return -1;
    }

    // ---------------- movement ----------------

    /** Direct server-side walk toward a horizontal point; jumps or sidesteps when blocked. */
    private boolean moveToward(EntityPlayerMP player, double x, double z) {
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
        if (player.world.getBlockState(ahead).getMaterial() == Material.LAVA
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

    private void lookAt(EntityPlayerMP player, BlockPos pos) {
        double dx = pos.getX() + 0.5D - player.posX;
        double dy = pos.getY() + 0.5D - (player.posY + player.getEyeHeight());
        double dz = pos.getZ() + 0.5D - player.posZ;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        player.rotationYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        player.rotationPitch = (float) (-Math.toDegrees(Math.atan2(dy, horizontal)));
        player.setRotationYawHead(player.rotationYaw);
    }

    private void trackStuck(EntityPlayerMP player) {
        if (minedThisGoal != lastProgress) {
            lastProgress = minedThisGoal;
            stuckTicks = 0;
            lastX = player.posX;
            lastZ = player.posZ;
            return;
        }
        double moved = Math.abs(player.posX - lastX) + Math.abs(player.posZ - lastZ);
        lastX = player.posX;
        lastZ = player.posZ;
        if (moved < 0.02D && goal != null && state != State.PAUSE && state != State.COLLECT) {
            stuckTicks++;
            if (stuckTicks > 300) {
                failGoal("stuck");
            }
        } else {
            stuckTicks = 0;
        }
    }

    // ---------------- goal lifecycle ----------------

    private void completeGoal(String reason) {
        if (goal != null && AiCitizensConfig.debug) {
            AiCitizensMod.logger.info("Citizen {} completed {}: {}", citizen.name, goal.type, reason);
        }
        goal = null;
        region = null;
        target = null;
        state = State.IDLE;
        int min = Math.max(0, citizen.profile.pauseTicksMin);
        int max = Math.max(min, citizen.profile.pauseTicksMax);
        pauseTicks = min + (max > min ? citizen.random.nextInt(max - min + 1) : 0);
        // Variation: occasionally skip the pause entirely so citizens do not move in lockstep.
        if (citizen.profile.variation > 0 && citizen.random.nextDouble() < 0.2D * citizen.profile.variation) {
            pauseTicks = 0;
        }
    }

    private void failGoal(String reason) {
        if (goal != null) {
            AiCitizensMod.logger.info("Citizen {} could not finish {} ({}), picking another goal",
                    citizen.name, goal.type, reason);
        }
        goal = null;
        region = null;
        target = null;
        state = State.IDLE;
        pauseTicks = 20 + citizen.random.nextInt(60);
    }

    private static double distanceSq(EntityPlayerMP player, BlockPos pos) {
        double dx = pos.getX() + 0.5D - player.posX;
        double dy = pos.getY() + 0.5D - player.posY;
        double dz = pos.getZ() + 0.5D - player.posZ;
        return dx * dx + dy * dy + dz * dz;
    }
}
