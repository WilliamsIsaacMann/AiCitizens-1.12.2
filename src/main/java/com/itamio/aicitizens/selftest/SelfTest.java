package com.itamio.aicitizens.selftest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.itamio.aicitizens.ai.AiClient;
import com.itamio.aicitizens.citizen.CitizenManager;
import com.itamio.aicitizens.citizen.NameGenerator;
import com.itamio.aicitizens.generalization.BehaviorProfile;
import com.itamio.aicitizens.generalization.LocalGeneralizer;
import com.itamio.aicitizens.recording.RecordingManager;
import com.itamio.aicitizens.recording.RecordedEvent;
import com.itamio.aicitizens.recording.RecordingData;
import com.itamio.aicitizens.recording.RecordingSummarizer;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.io.FileWriter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Offline self checks (run at post-init with -Daicitizens.selftest=true) plus an
 * optional live server probe (-Daicitizens.selftest.server=true) that proves the
 * fake player joins the player list, mines and picks items up.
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
                    finish();
                } else if (tick > 600) {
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
                if (stack != null && !stack.isEmpty() && stack.getItem() == net.minecraft.item.Item.getItemFromBlock(Blocks.DIRT)) {
                    return true;
                }
            }
            return false;
        }

        private void check(String label, boolean value) {
            if (!value) {
                failed = true;
                details.append(label).append(" failed; ");
            }
        }

        private void finish() {
            finished = true;
            serverResult(!failed, details.toString());
            try {
                server.initiateShutdown();
            } catch (Throwable ignored) {
            }
        }
    }
}
