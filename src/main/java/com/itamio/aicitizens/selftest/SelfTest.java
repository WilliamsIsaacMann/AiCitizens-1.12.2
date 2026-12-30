package com.itamio.aicitizens.selftest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.itamio.aicitizens.ai.AgentAction;
import com.itamio.aicitizens.ai.AiClient;
import com.itamio.aicitizens.ai.CitizenPrompts;
import com.itamio.aicitizens.ai.ProviderCatalog;
import com.itamio.aicitizens.citizen.CitizenManager;
import com.itamio.aicitizens.citizen.CitizenPlayer;
import com.itamio.aicitizens.citizen.NameGenerator;
import com.itamio.aicitizens.config.AiCitizensConfig;
import com.itamio.aicitizens.economy.EconomyBridge;
import com.itamio.aicitizens.generalization.BehaviorProfile;
import com.itamio.aicitizens.generalization.LocalGeneralizer;
import com.itamio.aicitizens.item.ItemBank;
import com.itamio.aicitizens.recording.RecordingManager;
import com.itamio.aicitizens.recording.RecordedEvent;
import com.itamio.aicitizens.recording.RecordingData;
import com.itamio.aicitizens.recording.RecordingSummarizer;
import com.itamio.aicitizens.script.CitizenCommandService;
import com.itamio.aicitizens.script.PosExpander;
import com.itamio.aicitizens.script.ScriptParser;
import net.minecraft.block.Block;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.DamageSource;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.io.FileWriter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Offline self checks (run at post-init with -Daicitizens.selftest=true) plus an
 * optional live server probe (-Daicitizens.selftest.server=true) that proves the
 * fake player joins the player list, mines, picks items up, and that spawn eggs,
 * money, the personal spawn point, scripts and respawn all work in a live server.
 */
public final class SelfTest {
    private SelfTest() {
    }

    public static String run() {
        StringBuilder details = new StringBuilder();
        boolean ok = true;

        ok &= check(details, "natural Tom12", NameGenerator.isNatural("Tom12"));
        ok &= check(details, "natural Mia", NameGenerator.isNatural("Mia"));
        ok &= check(details, "natural Lucas07", NameGenerator.isNatural("Lucas07"));
        ok &= check(details, "reject copy_Steve", !NameGenerator.isNatural("copy_Steve"));
        ok &= check(details, "reject h128g102", !NameGenerator.isNatural("h128g102"));
        ok &= check(details, "reject lowercase bot", !NameGenerator.isNatural("ai_bot_1"));

        Random random = new Random(7);
        Set<String> taken = new HashSet<String>();
        String first = NameGenerator.next(random, taken);
        taken.add(first);
        String second = NameGenerator.next(random, taken);
        ok &= check(details, "unique generated names", first != null && second != null && !first.equals(second));

        BehaviorProfile profile = new BehaviorProfile();
        profile.id = "selftest_profile";
        profile.name = "Selftest";
        profile.home = new BehaviorProfile.Location(0, 64, 0, 0);
        profile.regions.add(new BehaviorProfile.Region("area", -8, 56, -8, 8, 72, 8, 0));
        List<String> targets = new ArrayList<String>();
        targets.add("minecraft:stone");
        profile.goals.add(new BehaviorProfile.Goal("mine", "area", targets, 8, 2, 0.2D));
        profile.goals.add(new BehaviorProfile.Goal("return_home", "", null, 1, 1, 0.1D));
        profile.namePool.add("Tom12");
        profile.namePool.add("Mia");
        List<String> profileErrors = profile.validate(4_000_000);
        ok &= check(details, "profile validates " + profileErrors, profileErrors.isEmpty());

        RecordingData data = new RecordingData();
        data.id = "selftest_recording";
        data.owner = "Tester";
        data.description = "dug stone near my house";
        data.dim = 0;
        data.startX = 10;
        data.startY = 64;
        data.startZ = 10;
        data.events.add(breakEvent(11, 64, 11, "minecraft:stone"));
        data.events.add(breakEvent(12, 64, 11, "minecraft:stone"));
        data.events.add(breakEvent(13, 64, 12, "minecraft:coal_ore"));
        RecordedEvent move = RecordedEvent.at("move", 40, 0, 30, 64, 30);
        data.events.add(move);
        RecordedEvent pickup = RecordedEvent.at("pickup", 45, 0, 12, 64, 11);
        pickup.item = "minecraft:cobblestone";
        pickup.count = 2;
        data.events.add(pickup);

        RecordingSummarizer.Summary summary = RecordingSummarizer.summarize(data);
        ok &= check(details, "summary counts stone", summary.blocksMined.containsKey("minecraft:stone"));
        ok &= check(details, "summary target list", summary.targetBlocks.contains("minecraft:stone"));
        ok &= check(details, "summary work area spans breaks", summary.workArea[3] >= 13 && summary.workArea[5] >= 12);
        ok &= check(details, "summary path captured", !summary.path.isEmpty());

        BehaviorProfile derived = LocalGeneralizer.derive(data, "dug stone near my house", "selftest_derived", new Random(3));
        List<String> derivedErrors = derived.validate(4_000_000);
        ok &= check(details, "local profile validates " + derivedErrors, derivedErrors.isEmpty());
        ok &= check(details, "local profile has names", derived.namePool.size() > 0);

        JsonObject openAi = new JsonParser().parse("{\"choices\":[{\"message\":{\"content\":\"hello\"}}]}").getAsJsonObject();
        ok &= check(details, "openai reply extraction", "hello".equals(AiClient.extractText(openAi)));
        JsonObject anthropic = new JsonParser().parse("{\"content\":[{\"type\":\"text\",\"text\":\"hi claude\"}]}").getAsJsonObject();
        ok &= check(details, "anthropic reply extraction", "hi claude".equals(AiClient.extractText(anthropic)));
        JsonObject gemini = new JsonParser().parse("{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"hi gemini\"}]}}]}").getAsJsonObject();
        ok &= check(details, "gemini reply extraction", "hi gemini".equals(AiClient.extractText(gemini)));
        ok &= check(details, "json extraction from fences",
                "{\"a\":1}".equals(AiClient.extractJsonObject("```json\n{\"a\":1}\n```")));

        BehaviorProfile.Goal one = derived.pickGoal(new Random(11));
        BehaviorProfile.Goal two = derived.pickGoal(new Random(11));
        ok &= check(details, "seeded variation is deterministic",
                one != null && two != null && one.type.equals(two.type));

        // v2 features: beam-contributor default, $pos expansion, scripts, AI protocol, spawn egg item.
        ok &= check(details, "default model beam-contributor", "beam-contributor".equals(AiCitizensConfig.DEFAULT_MODEL));
        ok &= check(details, "opencode-go model beam-contributor",
                "beam-contributor".equals(ProviderCatalog.get("opencode-go").defaultModel));
        ok &= check(details, "legacy model constant", "subq-savant-1.4-free".equals(AiCitizensConfig.LEGACY_DEFAULT_MODEL));
        ok &= check(details, "$pos space expansion", "go 10 64 -5 ".equals(PosExpander.expandTrailingSpace("go $pos ", 10, 64, -5)));
        ok &= check(details, "$pos bare expansion", "10 64 -5".equals(PosExpander.expand("at $pos", 10, 64, -5)));
        ok &= check(details, "script split", ScriptParser.splitScript("say hi; walk 1 2 3").size() == 2);
        ok &= check(details, "block filter", ScriptParser.matchesBlockFilter("minecraft:stone", "stone")
                && !ScriptParser.matchesBlockFilter("minecraft:dirt", "stone"));
        AgentAction commandAction = AgentAction.parse("{\"command\":\"inventory\"}");
        AgentAction doneAction = AgentAction.parse("{\"done\":true,\"summary\":\"ok\"}");
        ok &= check(details, "agent command action", commandAction != null && "inventory".equals(commandAction.command));
        ok &= check(details, "agent done action", doneAction != null && doneAction.done && "ok".equals(doneAction.summary));
        ok &= check(details, "prompt manual complete", CitizenPrompts.system().contains("digfromto")
                && CitizenPrompts.system().contains("besttool") && CitizenPrompts.system().contains("script"));
        ok &= check(details, "spawn egg registered", ItemBank.SPAWN_EGG != null
                && ItemBank.SPAWN_EGG.getRegistryName() != null
                && "aicitizens:citizen_spawn_egg".equals(ItemBank.SPAWN_EGG.getRegistryName().toString()));
        Item registered = Item.REGISTRY.getObject(new ResourceLocation("aicitizens", "citizen_spawn_egg"));
        ok &= check(details, "spawn egg in item registry", registered == ItemBank.SPAWN_EGG);

        String marker = "AICITIZENS_TEST_RESULT: " + (ok ? "PASS" : "FAIL") + (ok ? "" : " " + details);
        System.out.println(marker);
        writeResult(marker);
        return marker;
    }

    private static RecordedEvent breakEvent(int x, int y, int z, String block) {
        RecordedEvent event = RecordedEvent.at("break", 20, 0, x + 0.5D, y + 0.5D, z + 0.5D);
        event.block = block;
        event.detail = "minecraft:diamond_pickaxe";
        return event;
    }

    private static boolean check(StringBuilder details, String name, boolean value) {
        if (!value) {
            details.append(name).append(" failed; ");
        }
        return value;
    }

    private static void writeResult(String marker) {
        String path = System.getProperty("aicitizens.result", "aicitizens-result.txt");
        try (FileWriter writer = new FileWriter(path)) {
            writer.write(marker + "\n");
        } catch (Exception ignored) {
        }
    }

    // ---------------- live server probe ----------------

    private static ServerProbe probe;

    public static void startServerTest(MinecraftServer server) {
        if (server == null) {
            return;
        }
        try {
            String name = "Tom12";
            Set<String> taken = new HashSet<String>();
            for (String online : server.getPlayerList().getOnlinePlayerNames()) {
                taken.add(online);
            }
            int suffix = 12;
            while (taken.contains(name)) {
                name = "Tom" + (suffix++);
            }
            BehaviorProfile profile = new BehaviorProfile();
            profile.id = "server_selftest";
            profile.name = "Server Selftest";
            BlockPos spawn = server.getWorld(0).getSpawnPoint();
            profile.home = new BehaviorProfile.Location(spawn.getX() + 0.5D, spawn.getY() + 1.0D, spawn.getZ() + 0.5D, 0);
            profile.regions.add(new BehaviorProfile.Region("spawn_area",
                    spawn.getX() - 24, Math.max(0, spawn.getY() - 12), spawn.getZ() - 24,
                    spawn.getX() + 24, Math.min(255, spawn.getY() + 12), spawn.getZ() + 24, 0));
            profile.goals.add(new BehaviorProfile.Goal("wait", "", null, 1, 1, 0.0D));
            profile.namePool.add("Tom12");
            profile.repair(4_000_000);
            CitizenManager.instance().spawn(server, name, profile, 12345L, "", "", false);
            probe = new ServerProbe(server, name);
            MinecraftForge.EVENT_BUS.register(probe);
        } catch (Throwable failure) {
            serverResult(false, "spawn failed: " + failure);
        }
    }

    private static void serverResult(boolean ok, String details) {
        String marker = "AICITIZENS_SERVER_TEST_RESULT: " + (ok ? "PASS" : "FAIL") + (ok ? "" : " " + details);
        System.out.println(marker);
        writeResult(marker);
    }

    private static final class ServerProbe {
        private final MinecraftServer server;
        private final String name;
        private final StringBuilder details = new StringBuilder();
        private boolean failed;
        private int tick;
        private boolean finished;
        private EntityPlayerMP citizen;
        private BlockPos testPos;
        private EntityItem itemEntity;
        private String recordingId;

        // Extended feature probe state.
        private int phase;
        private int phaseTick;
        private CitizenPlayer eggCitizen;
        private String eggName;
        private double eggSpawnX;
        private double eggSpawnY;
        private double eggSpawnZ;
        private BlockPos platform;
        private BlockPos digA;
        private BlockPos digB;
        private BlockPos placePos;
        private BlockPos scriptPos;
        private CompletableFuture<String> pending;
        private EntityPlayerMP oldEggEntity;

        private ServerProbe(MinecraftServer server, String name) {
            this.server = server;
            this.name = name;
        }

        @SubscribeEvent
        public void onTick(TickEvent.ServerTickEvent event) {
            if (event.phase != TickEvent.Phase.START || finished) {
                return;
            }
            tick++;
            try {
                if (phase > 0) {
                    tickFeatureProbe();
                    return;
                }
                if (tick == 5) {
                    citizen = server.getPlayerList().getPlayerByUsername(name);
                    check("tab_list_entry", citizen != null);
                    if (citizen != null) {
                        recordingId = RecordingManager.start(citizen, "server selftest recording");
                    }
                } else if (tick == 20 && citizen != null) {
                    citizen.inventory.setInventorySlotContents(0, new ItemStack(Items.STONE_PICKAXE));
                    citizen.inventory.currentItem = 0;
                    testPos = citizen.getPosition().add(3, 0, 0);
                    citizen.world.setBlockState(testPos, Blocks.STONE.getDefaultState());
                } else if (tick == 40 && citizen != null) {
                    citizen.interactionManager.tryHarvestBlock(testPos);
                    check("mining", citizen.world.isAirBlock(testPos));
                } else if (tick == 60 && citizen != null) {
                    itemEntity = new EntityItem(citizen.world, citizen.posX, citizen.posY, citizen.posZ,
                            new ItemStack(Blocks.DIRT));
                    itemEntity.setPickupDelay(0);
                    citizen.world.spawnEntity(itemEntity);
                } else if (tick == 140) {
                    check("pickup", citizen != null && (itemEntity == null || itemEntity.isDead || hasDirt()));
                } else if (tick == 180) {
                    checkRecording();
                    beginFeatureProbe();
                } else if (tick > 2600 && phase == 0) {
                    check("timeout", false);
                    finish();
                }
            } catch (Throwable failure) {
                check("exception " + failure, false);
                finish();
            }
        }

        /** End-to-end: the real events above must survive recording -> summary -> generalization. */
        private void checkRecording() {
            if (citizen == null || recordingId == null) {
                check("recording_started", false);
                return;
            }
            try {
                RecordingData data = RecordingManager.stop(citizen);
                check("recording_saved", data != null);
                if (data == null) {
                    return;
                }
                int breaks = 0;
                int pickups = 0;
                for (RecordedEvent recorded : data.events) {
                    if ("break".equals(recorded.type)) {
                        breaks++;
                    } else if ("pickup".equals(recorded.type)) {
                        pickups++;
                    }
                }
                check("recording_break_captured", breaks > 0);
                check("recording_pickup_captured", pickups > 0);
                RecordingSummarizer.Summary summary = RecordingSummarizer.summarize(data);
                check("recording_summary_targets", !summary.targetBlocks.isEmpty());
                BehaviorProfile generalized = LocalGeneralizer.derive(data, "selftest mining",
                        "server_probe_profile", new Random(9));
                check("generalized_profile_valid", generalized.validate(4_000_000).isEmpty());
            } catch (Throwable failure) {
                check("recording_exception " + failure, false);
            }
        }

        private boolean hasDirt() {
            if (citizen == null) {
                return false;
            }
            for (int i = 0; i < citizen.inventory.getSizeInventory(); i++) {
                ItemStack stack = citizen.inventory.getStackInSlot(i);
                if (stack != null && !stack.isEmpty() && stack.getItem() == Item.getItemFromBlock(Blocks.DIRT)) {
                    return true;
                }
            }
            return false;
        }

        // ---------------- v2 feature probe ----------------

        private void beginFeatureProbe() {
            phase = 1;
            phaseTick = 0;
        }

        private void queue(String command) {
            pending = CitizenCommandService.executeAsync(eggCitizen, command);
        }

        private boolean awaitPending(String label) {
            if (pending == null) {
                check(label + "_pending", false);
                return false;
            }
            if (!pending.isDone()) {
                if (phaseTick > 20 * 120) {
                    check(label + "_timeout", false);
                    pending = null;
                    phase = -1;
                    finish();
                }
                return false;
            }
            String result;
            try {
                result = pending.getNow("");
            } catch (Throwable failure) {
                result = "future error: " + failure;
            }
            pending = null;
            lastResultValue = result == null ? "" : result;
            boolean ok = result != null && !result.startsWith("error") && !result.startsWith("timeout")
                    && !result.startsWith("future error");
            check(label + "_result(" + result + ")", ok);
            return true;
        }

        private void tickFeatureProbe() {
            phaseTick++;
            if (tick > 2600) {
                check("feature_timeout_phase_" + phase, false);
                finish();
                return;
            }
            try {
                switch (phase) {
                    case 1:
                        runSetup();
                        break;
                    case 2:
                        if (awaitPending("inventory")) {
                            String result = lastResult();
                            check("inventory_lists_pickaxes", result.contains("diamond_pickaxe") && result.contains("stone_pickaxe"));
                            check("inventory_lists_dirt", result.contains("minecraft:dirt"));
                            queue("besttool minecraft:stone");
                            phase = 3;
                            phaseTick = 0;
                        }
                        break;
                    case 3:
                        if (awaitPending("besttool")) {
                            check("besttool_picks_diamond", lastResult().contains("diamond_pickaxe"));
                            ItemStack held = eggCitizen.entity.inventory.getStackInSlot(eggCitizen.entity.inventory.currentItem);
                            check("besttool_equipped", held != null && !held.isEmpty() && held.getItem() == Items.DIAMOND_PICKAXE);
                            queue("say hello from the probe");
                            phase = 4;
                            phaseTick = 0;
                        }
                        break;
                    case 4:
                        if (awaitPending("say")) {
                            check("say_reported", lastResult().contains("said"));
                            queue("walk " + (platform.getX() - 2) + " " + platform.getY() + " " + (platform.getZ() - 2));
                            phase = 5;
                            phaseTick = 0;
                        }
                        break;
                    case 5:
                        if (awaitPending("walk")) {
                            check("walk_arrived", lastResult().contains("arrived"));
                            double dx = eggCitizen.entity.posX - (platform.getX() - 2 + 0.5D);
                            double dz = eggCitizen.entity.posZ - (platform.getZ() - 2 + 0.5D);
                            check("walk_position", dx * dx + dz * dz < 4.0D);
                            digA = platform.add(2, 0, 0);
                            digB = platform.add(2, 0, 1);
                            WorldServer world = server.getWorld(0);
                            world.setBlockState(digA, Blocks.STONE.getDefaultState(), 2);
                            world.setBlockState(digB, Blocks.STONE.getDefaultState(), 2);
                            queue("digfromto " + digA.getX() + " " + digA.getY() + " " + digA.getZ()
                                    + " " + digB.getX() + " " + digB.getY() + " " + digB.getZ() + " minecraft:stone");
                            phase = 6;
                            phaseTick = 0;
                        }
                        break;
                    case 6:
                        if (awaitPending("digfromto")) {
                            check("digfromto_result", lastResult().contains("dug 2"));
                            WorldServer world = server.getWorld(0);
                            check("digfromto_block_a_air", world.isAirBlock(digA));
                            check("digfromto_block_b_air", world.isAirBlock(digB));
                            placePos = platform.add(1, 0, -1);
                            world.setBlockState(placePos, Blocks.AIR.getDefaultState(), 2);
                            queue("place " + placePos.getX() + " " + placePos.getY() + " " + placePos.getZ() + " minecraft:dirt");
                            phase = 7;
                            phaseTick = 0;
                        }
                        break;
                    case 7:
                        if (awaitPending("place")) {
                            check("place_result", lastResult().contains("placed"));
                            WorldServer world = server.getWorld(0);
                            Block placed = world.getBlockState(placePos).getBlock();
                            check("place_block_is_dirt", placed == Blocks.DIRT);
                            scriptPos = platform.add(-1, 0, 1);
                            world.setBlockState(scriptPos, Blocks.STONE.getDefaultState(), 2);
                            pending = CitizenCommandService.executeAsync(eggCitizen,
                                    "script say script step; dig " + scriptPos.getX() + " " + scriptPos.getY() + " " + scriptPos.getZ());
                            phase = 8;
                            phaseTick = 0;
                        }
                        break;
                    case 8:
                        if (pending != null && pending.isDone()) {
                            String result;
                            try {
                                result = pending.getNow("");
                            } catch (Throwable failure) {
                                result = "future error: " + failure;
                            }
                            pending = null;
                            check("script_queued(" + result + ")", result != null && result.startsWith("queued 2"));
                        }
                        if (phaseTick > 80) {
                            check("script_dig_executed", server.getWorld(0).isAirBlock(scriptPos));
                            pending = CitizenCommandService.executeAsync(eggCitizen, "stop");
                            phase = 9;
                            phaseTick = 0;
                        }
                        break;
                    case 9:
                        if (pending != null && pending.isDone()) {
                            String result = pending.getNow("");
                            pending = null;
                            check("stop_command(" + result + ")", result != null && result.startsWith("stopped"));
                            oldEggEntity = eggCitizen.entity;
                            oldEggEntity.attackEntityFrom(DamageSource.GENERIC, 1000.0F);
                            phase = 10;
                            phaseTick = 0;
                        }
                        break;
                    case 10: {
                        CitizenPlayer live = CitizenManager.instance().get(eggName);
                        EntityPlayerMP current = live == null ? null : live.entity;
                        if (current != null && current != oldEggEntity && current.isEntityAlive()) {
                            double dx = current.posX - eggSpawnX;
                            double dz = current.posZ - eggSpawnZ;
                            check("respawn_at_spawn_point", dx * dx + dz * dz < 9.0D);
                            check("respawn_keeps_spawn", Math.abs(live.spawnX - eggSpawnX) < 1e-6
                                    && Math.abs(live.spawnZ - eggSpawnZ) < 1e-6);
                            check("respawn_online", current.isEntityAlive());
                            finish();
                        } else if (phaseTick > 400) {
                            check("respawn_timeout", false);
                            finish();
                        }
                        break;
                    }
                    default:
                        break;
                }
            } catch (Throwable failure) {
                check("feature_exception " + failure, false);
                finish();
            }
        }

        private String lastResult() {
            return lastResultValue == null ? "" : lastResultValue;
        }

        private String lastResultValue;

        private void runSetup() throws Exception {
            // registry + economy fallback
            WorldServer world = server.getWorld(0);
            UUID walletId = UUID.nameUUIDFromBytes("aicitizens-probe-wallet".getBytes("UTF-8"));
            double initial = EconomyBridge.getBalance(server, walletId);
            EconomyBridge.addBalance(server, walletId, "Probe", 250.0D);
            check("wallet_add", Math.abs(EconomyBridge.getBalance(server, walletId) - (initial + 250.0D)) < 1e-6);
            check("wallet_subtract", EconomyBridge.subtractBalance(server, walletId, 100.0D));
            check("wallet_balance", EconomyBridge.getBalance(server, walletId) >= 0.0D);
            check("wallet_insufficient", !EconomyBridge.subtractBalance(server, walletId, 1_000_000_000.0D));
            check("spawn_egg_price_positive", EconomyBridge.spawnEggPrice(server) > 0.0D);

            // build a flat stone platform near the citizen so terrain cannot interfere
            BlockPos base = citizen.getPosition();
            platform = new BlockPos(base.getX() + 4, base.getY(), base.getZ());
            check("platform_air_near_spawn", world.isAirBlock(base) || base.getY() > 0);
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    world.setBlockState(platform.add(dx, -1, dz), Blocks.STONE.getDefaultState(), 2);
                    world.setBlockState(platform.add(dx, 0, dz), Blocks.AIR.getDefaultState(), 2);
                    world.setBlockState(platform.add(dx, 1, dz), Blocks.AIR.getDefaultState(), 2);
                    world.setBlockState(platform.add(dx, 2, dz), Blocks.AIR.getDefaultState(), 2);
                }
            }
            // buyer money is not needed: spawnFromEgg is called directly with the existing citizen as owner
            eggCitizen = CitizenManager.instance().spawnFromEgg(server, citizen, platform);
            check("egg_spawn_created", eggCitizen != null && eggCitizen.entity != null);
            if (eggCitizen == null) {
                finish();
                return;
            }
            eggName = eggCitizen.name;
            eggSpawnX = eggCitizen.spawnX;
            eggSpawnY = eggCitizen.spawnY;
            eggSpawnZ = eggCitizen.spawnZ;
            check("egg_natural_name", NameGenerator.isNatural(eggName));
            check("egg_marked", eggCitizen.eggSpawned);
            check("egg_owner", citizen.getName().equals(eggCitizen.owner));
            check("egg_spawn_at_clicked", Math.abs(eggSpawnX - (platform.getX() + 0.5D)) < 1e-6
                    && Math.abs(eggSpawnY - platform.getY()) < 1e-6
                    && Math.abs(eggSpawnZ - (platform.getZ() + 0.5D)) < 1e-6);
            check("egg_position_at_spawn", Math.abs(eggCitizen.entity.posX - eggSpawnX) < 0.01D
                    && Math.abs(eggCitizen.entity.posY - eggSpawnY) < 0.01D
                    && Math.abs(eggCitizen.entity.posZ - eggSpawnZ) < 0.01D);
            BlockPos bed = eggCitizen.entity.getBedLocation();
            check("egg_vanilla_spawnpoint", bed != null && bed.equals(platform));
            // give tools and blocks
            eggCitizen.entity.inventory.setInventorySlotContents(0, new ItemStack(Items.STONE_PICKAXE));
            eggCitizen.entity.inventory.setInventorySlotContents(1, new ItemStack(Items.DIAMOND_PICKAXE));
            eggCitizen.entity.inventory.setInventorySlotContents(2, new ItemStack(Blocks.DIRT, 16));
            eggCitizen.entity.inventory.currentItem = 0;
            pending = CitizenCommandService.executeAsync(eggCitizen, "inventory");
            phase = 2;
            phaseTick = 0;
        }

        private void check(String label, boolean value) {
            if (!value) {
                failed = true;
                details.append(label).append(" failed; ");
            }
        }

        private void finish() {
            if (finished) {
                return;
            }
            finished = true;
            serverResult(!failed, details.toString());
            try {
                server.initiateShutdown();
            } catch (Throwable ignored) {
            }
        }
    }
}
