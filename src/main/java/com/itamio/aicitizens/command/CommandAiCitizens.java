package com.itamio.aicitizens.command;

import com.itamio.aicitizens.ai.CitizenAiProgram;
import com.itamio.aicitizens.ai.ProviderCatalog;
import com.itamio.aicitizens.citizen.CitizenManager;
import com.itamio.aicitizens.citizen.CitizenPlayer;
import com.itamio.aicitizens.citizen.NameGenerator;
import com.itamio.aicitizens.config.AiCitizensConfig;
import com.itamio.aicitizens.economy.EconomyBridge;
import com.itamio.aicitizens.generalization.BehaviorProfile;
import com.itamio.aicitizens.generalization.Generalizer;
import com.itamio.aicitizens.recording.RecordingData;
import com.itamio.aicitizens.recording.RecordingManager;
import com.itamio.aicitizens.script.CitizenCommandService;
import com.itamio.aicitizens.script.PosExpander;
import com.itamio.aicitizens.selftest.SelfTest;
import com.mojang.authlib.properties.Property;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** `/aic` - the whole player-facing surface of Ai Citizens. */
public class CommandAiCitizens extends CommandBase {

    @Override
    public String getName() {
        return "aic";
    }

    @Override
    public List<String> getAliases() {
        return Arrays.asList("aicitizens", "aicitz");
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/aic record start|stop|status | generalize <recording> [description] | spawn <profile> [name] | buy egg [count] | money [give <player> <amount>] | citizens | ai <citizen> <instruction> | script <citizen> <commands> | halt <citizen> | stop <name> | stopall | config [set <key> <value>] | selftest";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return AiCitizensConfig.permissionLevel;
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args, BlockPos targetPos) {
        if (args.length == 1) {
            return getListOfStringsMatchingLastWord(args, "record", "generalize", "spawn", "buy", "money",
                    "ai", "script", "halt", "citizens", "stop", "stopall", "recordings", "profiles",
                    "config", "model", "endpoint", "selftest", "help");
        }
        if (args.length == 2) {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "record":
                    return getListOfStringsMatchingLastWord(args, "start", "stop", "status");
                case "generalize":
                    return getListOfStringsMatchingLastWord(args, RecordingManager.list(server));
                case "spawn":
                    return getListOfStringsMatchingLastWord(args, Generalizer.listProfiles(server));
                case "buy":
                    return getListOfStringsMatchingLastWord(args, "egg");
                case "money":
                    return getListOfStringsMatchingLastWord(args, "give");
                case "ai":
                case "script":
                case "halt":
                case "stop":
                    return getListOfStringsMatchingLastWord(args, CitizenManager.instance().names());
                case "config":
                    return getListOfStringsMatchingLastWord(args, "set", "show");
                case "endpoint": {
                    List<String> ids = new ArrayList<String>();
                    for (ProviderCatalog.Provider provider : ProviderCatalog.all()) {
                        ids.add(provider.id);
                    }
                    return getListOfStringsMatchingLastWord(args, ids);
                }
                default:
                    return new ArrayList<String>();
            }
        }
        if (args.length == 3) {
            String first = args[0].toLowerCase(Locale.ROOT);
            if ("config".equals(first) && "set".equalsIgnoreCase(args[1])) {
                return getListOfStringsMatchingLastWord(args, "apiKey", "provider", "baseUrl", "model", "reasoningEffort", "variationMultiplier");
            }
            if ("spawn".equals(first)) {
                BehaviorProfile profile = Generalizer.loadProfile(server, args[1]);
                if (profile != null && profile.namePool != null) {
                    return getListOfStringsMatchingLastWord(args, profile.namePool);
                }
            }
            if ("money".equals(first) && "give".equalsIgnoreCase(args[1])) {
                return getListOfStringsMatchingLastWord(args, server.getOnlinePlayerNames());
            }
        }
        return new ArrayList<String>();
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (args.length == 0) {
            throw new CommandException(getUsage(sender));
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        try {
            switch (sub) {
                case "record":
                    handleRecord(sender, args);
                    break;
                case "recordings":
                    handleRecordings(server, sender);
                    break;
                case "generalize":
                    handleGeneralize(server, sender, args);
                    break;
                case "profiles":
                    handleProfiles(server, sender);
                    break;
                case "spawn":
                    handleSpawn(server, sender, args);
                    break;
                case "buy":
                    handleBuy(server, sender, args);
                    break;
                case "money":
                case "balance":
                    handleMoney(server, sender, args);
                    break;
                case "ai":
                case "program":
                case "tell":
                case "ask":
                    handleAi(server, sender, args);
                    break;
                case "script":
                    handleScript(server, sender, args);
                    break;
                case "halt":
                    handleHalt(sender, args);
                    break;
                case "citizens":
                    sender.sendMessage(new TextComponentString("\u00a7b[Ai Citizens] \u00a77"
                            + CitizenManager.instance().status()));
                    break;
                case "stop":
                    requireArgs(args, 2, "/aic stop <citizen>");
                    CitizenManager.instance().stop(server, CitizenManager.instance().find(args[1]) == null ? args[1] : CitizenManager.instance().find(args[1]).name, true);
                    sender.sendMessage(new TextComponentString("\u00a7a[Ai Citizens] Stopped " + args[1]));
                    break;
                case "stopall":
                    int count = CitizenManager.instance().count();
                    CitizenManager.instance().stopAll(server);
                    sender.sendMessage(new TextComponentString("\u00a7a[Ai Citizens] Stopped " + count + " citizen(s)"));
                    break;
                case "config":
                    handleConfig(sender, args);
                    break;
                case "model":
                    handleModel(sender, args);
                    break;
                case "endpoint":
                    handleEndpoint(sender, args);
                    break;
                case "selftest":
                    String marker = SelfTest.run();
                    sender.sendMessage(new TextComponentString("\u00a7b[Ai Citizens] \u00a7f" + marker));
                    break;
                case "help":
                    sendHelp(sender);
                    break;
                default:
                    throw new CommandException(getUsage(sender));
            }
        } catch (CommandException e) {
            throw e;
        } catch (Throwable failure) {
            throw new CommandException("\u00a7c[Ai Citizens] " + failure.getMessage());
        }
    }

    private void sendHelp(ICommandSender sender) {
        sender.sendMessage(new TextComponentString("\u00a7b[Ai Citizens] \u00a77Commands:"));
        sender.sendMessage(new TextComponentString("\u00a77/aic buy egg [count] \u00a78- \u00a7f buy a Citizen Spawn Egg with money"));
        sender.sendMessage(new TextComponentString("\u00a77/aic money [give <player> <amount>] \u00a78- \u00a7f show/add money"));
        sender.sendMessage(new TextComponentString("\u00a77/aic ai <citizen> <instruction> \u00a78- \u00a7f program a citizen with AI (also chat: \u00a7f@name ...\u00a77)"));
        sender.sendMessage(new TextComponentString("\u00a77/aic script <citizen> <cmd1>; <cmd2> \u00a78- \u00a7f queue walk/digfromto/dig/place/collect/inventory/besttool/say/pos/status/wait/stop"));
        sender.sendMessage(new TextComponentString("\u00a77/aic halt <citizen> \u00a78- \u00a7f clear its current task and script queue"));
        sender.sendMessage(new TextComponentString("\u00a77Type \u00a7f$pos\u00a77 then space in chat to insert your coordinates."));
    }

    private void handleRecord(ICommandSender sender, String[] args) throws Exception {
        if (!(sender instanceof EntityPlayerMP)) {
            throw new CommandException("Only a player can record.");
        }
        EntityPlayerMP player = (EntityPlayerMP) sender;
        String action = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "status";
        switch (action) {
            case "start":
                String description = args.length > 2 ? String.join(" ", Arrays.copyOfRange(args, 2, args.length)) : "";
                String id = RecordingManager.start(player, description);
                player.sendMessage(new TextComponentString("\u00a7a[Ai Citizens] Recording \u00a7f" + id
                        + "\u00a7a started. Play normally, then \u00a7f/aic record stop"));
                break;
            case "stop":
                RecordingData data = RecordingManager.stop(player);
                if (data == null) {
                    throw new CommandException("You are not recording.");
                }
                player.sendMessage(new TextComponentString("\u00a7a[Ai Citizens] Saved recording \u00a7f" + data.id
                        + "\u00a7a (" + data.events.size() + " events). Generalize with \u00a7f/aic generalize " + data.id));
                break;
            case "status":
                boolean active = RecordingManager.isRecording(player.getUniqueID());
                player.sendMessage(new TextComponentString("\u00a77[Ai Citizens] Recording: \u00a7f" + (active ? "ON" : "off")));
                break;
            default:
                throw new CommandException("/aic record start|stop|status");
        }
    }

    private void handleRecordings(MinecraftServer server, ICommandSender sender) {
        List<String> ids = RecordingManager.list(server);
        sender.sendMessage(new TextComponentString("\u00a7b[Ai Citizens] \u00a77Recordings: \u00a7f"
                + (ids.isEmpty() ? "(none)" : String.join("\u00a77, \u00a7f", ids))));
    }

    private void handleGeneralize(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        requireArgs(args, 2, "/aic generalize <recording> [description]");
        String description = args.length > 2 ? String.join(" ", Arrays.copyOfRange(args, 2, args.length)) : null;
        Generalizer.generalize(server, sender, args[1], description);
    }

    private void handleProfiles(MinecraftServer server, ICommandSender sender) {
        List<String> profiles = Generalizer.listProfiles(server);
        sender.sendMessage(new TextComponentString("\u00a7b[Ai Citizens] \u00a77Profiles: \u00a7f"
                + (profiles.isEmpty() ? "(none)" : String.join("\u00a77, \u00a7f", profiles))));
    }

    private void handleSpawn(MinecraftServer server, ICommandSender sender, String[] args) throws Exception {
        requireArgs(args, 2, "/aic spawn <profile> [name]");
        BehaviorProfile profile = Generalizer.loadProfile(server, args[1]);
        if (profile == null) {
            throw new CommandException("No profile named " + args[1] + ". See /aic profiles");
        }
        Set<String> taken = new HashSet<String>(Arrays.asList(server.getPlayerList().getOnlinePlayerNames()));
        taken.addAll(CitizenManager.instance().names());
        String name = args.length > 2 ? args[2] : null;
        if (name == null) {
            if (profile.namePool != null) {
                for (String candidate : profile.namePool) {
                    if (NameGenerator.isNatural(candidate) && !taken.contains(candidate)) {
                        name = candidate;
                        break;
                    }
                }
            }
            if (name == null) {
                name = NameGenerator.next(new Random(), taken);
            }
        }
        if (name == null || !NameGenerator.isNatural(name)) {
            throw new CommandException("Pick a natural name like Tom12, Mia or Lucas07.");
        }
        if (taken.contains(name)) {
            throw new CommandException("The name " + name + " is already in use.");
        }
        String skinValue = "";
        String skinSignature = "";
        if (AiCitizensConfig.copyOwnerSkin && sender instanceof EntityPlayerMP) {
            Property textures = com.itamio.aicitizens.citizen.SkinHelper.texturesOf((EntityPlayerMP) sender);
            skinValue = com.itamio.aicitizens.citizen.SkinHelper.valueOf(textures);
            skinSignature = com.itamio.aicitizens.citizen.SkinHelper.signatureOf(textures);
        }
        long seed = new Random().nextLong();
        CitizenManager.instance().spawn(server, name, profile, seed, skinValue, skinSignature, true);
        sender.sendMessage(new TextComponentString("\u00a7a[Ai Citizens] Spawned \u00a7f" + name
                + "\u00a7a running \u00a7f" + profile.id));
    }

    private void handleAi(MinecraftServer server, ICommandSender sender, String[] args) throws Exception {
        requireArgs(args, 3, "/aic ai <citizen> <instruction...>");
        if (!(sender instanceof EntityPlayerMP)) {
            throw new CommandException("Only a player can instruct a citizen.");
        }
        EntityPlayerMP player = (EntityPlayerMP) sender;
        CitizenPlayer citizen = CitizenManager.instance().find(args[1]);
        if (citizen == null) {
            throw new CommandException("No active citizen named " + args[1] + ". See /aic citizens");
        }
        String instruction = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
        if (CitizenAiProgram.isBusy(citizen)) {
            throw new CommandException(citizen.name + " is already running an AI task.");
        }
        if (!CitizenAiProgram.start(server, player, citizen, instruction)) {
            throw new CommandException("Could not start an AI task for " + citizen.name + ".");
        }
        sender.sendMessage(new TextComponentString("\u00a7b[Ai Citizens] \u00a77" + citizen.name
                + " \u00a7fis thinking about: \u00a77" + instruction));
    }

    private void handleScript(MinecraftServer server, ICommandSender sender, String[] args) throws Exception {
        requireArgs(args, 3, "/aic script <citizen> <command[; command...]>");
        CitizenPlayer citizen = CitizenManager.instance().find(args[1]);
        if (citizen == null) {
            throw new CommandException("No active citizen named " + args[1] + ". See /aic citizens");
        }
        String rest = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
        if (sender instanceof EntityPlayerMP) {
            EntityPlayerMP player = (EntityPlayerMP) sender;
            rest = PosExpander.expand(rest, (int) Math.floor(player.posX), (int) Math.floor(player.posY), (int) Math.floor(player.posZ));
        }
        CompletableFuture<String> future = CitizenCommandService.executeAsync(citizen, "script " + rest);
        String message = future.isDone() ? future.getNow("queued") : "queued";
        sender.sendMessage(new TextComponentString("\u00a7b[Ai Citizens] \u00a7f" + citizen.name + ": \u00a77" + message));
    }

    private void handleHalt(ICommandSender sender, String[] args) throws Exception {
        requireArgs(args, 2, "/aic halt <citizen>");
        CitizenPlayer citizen = CitizenManager.instance().find(args[1]);
        if (citizen == null) {
            throw new CommandException("No active citizen named " + args[1] + ". See /aic citizens");
        }
        int cleared = citizen.scriptRunner == null ? 0 : citizen.scriptRunner.clear();
        sender.sendMessage(new TextComponentString("\u00a7a[Ai Citizens] Cleared " + cleared + " task(s) for " + citizen.name));
    }

    private void handleBuy(MinecraftServer server, ICommandSender sender, String[] args) throws Exception {
        if (!(sender instanceof EntityPlayerMP)) {
            throw new CommandException("Only players can buy.");
        }
        EntityPlayerMP player = (EntityPlayerMP) sender;
        String item = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "egg";
        if (!("egg".equals(item) || "spawn_egg".equals(item) || "spawnegg".equals(item)
                || "citizen".equals(item) || "citizen_spawn_egg".equals(item))) {
            throw new CommandException("Usage: /aic buy egg [count]");
        }
        int count = 1;
        if (args.length > 2) {
            try {
                count = Integer.parseInt(args[2]);
            } catch (NumberFormatException failure) {
                throw new CommandException("Count must be a number between 1 and 64.");
            }
        }
        if (count < 1 || count > 64) {
            throw new CommandException("Count must be between 1 and 64.");
        }
        EconomyBridge.buySpawnEgg(player, count);
    }

    private void handleMoney(MinecraftServer server, ICommandSender sender, String[] args) throws Exception {
        if (args.length >= 2 && "give".equalsIgnoreCase(args[1])) {
            if (!sender.canUseCommand(2, "aic")) {
                throw new CommandException("You do not have permission to give money.");
            }
            requireArgs(args, 4, "/aic money give <player> <amount>");
            EntityPlayerMP target = server.getPlayerList().getPlayerByUsername(args[2]);
            if (target == null) {
                throw new CommandException("Player " + args[2] + " is not online.");
            }
            double amount;
            try {
                amount = Double.parseDouble(args[3]);
            } catch (NumberFormatException failure) {
                throw new CommandException("Amount must be a number.");
            }
            if (Double.isNaN(amount) || Double.isInfinite(amount) || amount <= 0.0D) {
                throw new CommandException("Amount must be a positive number.");
            }
            EconomyBridge.addBalance(server, target.getUniqueID(), target.getName(), amount);
            sender.sendMessage(new TextComponentString("\u00a7a[Ai Citizens] Gave $" + EconomyBridge.money(amount)
                    + " to " + target.getName() + " (balance $" + EconomyBridge.money(EconomyBridge.getBalance(server, target.getUniqueID())) + ")"));
            return;
        }
        if (!(sender instanceof EntityPlayerMP)) {
            throw new CommandException("Only players have a balance.");
        }
        EntityPlayerMP player = (EntityPlayerMP) sender;
        sender.sendMessage(new TextComponentString("\u00a7aBalance: $" + EconomyBridge.money(EconomyBridge.getBalance(server, player.getUniqueID()))));
        sender.sendMessage(new TextComponentString("\u00a77A Citizen Spawn Egg costs $" + EconomyBridge.money(EconomyBridge.spawnEggPrice(server))
                + ". Buy with \u00a7f/aic buy egg [count] \u00a77or in \u00a7f/shop"));
    }

    private void handleConfig(ICommandSender sender, String[] args) {
        if (args.length >= 4 && "set".equalsIgnoreCase(args[1])) {
            String key = args[2];
            String value = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
            AiCitizensConfig.set(key, value);
            boolean secret = "apiKey".equalsIgnoreCase(key);
            sender.sendMessage(new TextComponentString("\u00a7a[Ai Citizens] \u00a7f" + key + "\u00a7a set to \u00a7f"
                    + (secret ? (value == null || value.trim().isEmpty() ? "(empty)" : "(hidden)") : value)));
            return;
        }
        sender.sendMessage(new TextComponentString("\u00a77[Ai Citizens] provider=\u00a7f" + AiCitizensConfig.provider
                + "\u00a77 endpoint=\u00a7f" + AiCitizensConfig.resolveBaseUrl()
                + "\u00a77 model=\u00a7f" + AiCitizensConfig.resolveModel()
                + "\u00a77 key=\u00a7f" + (AiCitizensConfig.hasApiKey() ? "set" : "public/missing")));
        sender.sendMessage(new TextComponentString("\u00a77variation=\u00a7f" + AiCitizensConfig.variationMultiplier
                + "\u00a77 citizens=\u00a7f" + CitizenManager.instance().count() + "/" + AiCitizensConfig.maxCitizens
                + "\u00a77 eggPrice=\u00a7f$" + EconomyBridge.money(AiCitizensConfig.spawnEggPrice)));
        sender.sendMessage(new TextComponentString("\u00a77Edit with \u00a7f/aic config set <apiKey|provider|baseUrl|model|reasoningEffort|variationMultiplier> <value>"));
    }

    private void handleModel(ICommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(new TextComponentString("\u00a77Model: \u00a7f" + AiCitizensConfig.resolveModel()
                    + " \u00a77(provider \u00a7f" + AiCitizensConfig.provider + "\u00a77)"));
            return;
        }
        AiCitizensConfig.set("model", args[1]);
        sender.sendMessage(new TextComponentString("\u00a7aModel set to \u00a7f" + AiCitizensConfig.resolveModel()));
    }

    private void handleEndpoint(ICommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(new TextComponentString("\u00a77Endpoint: \u00a7f" + AiCitizensConfig.resolveBaseUrl()));
            sender.sendMessage(new TextComponentString("\u00a77Provider: \u00a7f" + AiCitizensConfig.provider
                    + "\u00a77, model: \u00a7f" + AiCitizensConfig.resolveModel()));
            return;
        }
        String value = args[1];
        String lower = value.toLowerCase(Locale.ROOT);
        if ("zen".equals(lower)) {
            AiCitizensConfig.set("provider", "zen");
        } else if ("go".equals(lower) || "opencode-go".equals(lower)) {
            AiCitizensConfig.set("provider", "opencode-go");
        } else if (ProviderCatalog.exists(value)) {
            AiCitizensConfig.set("provider", value);
        } else {
            AiCitizensConfig.set("provider", "custom");
            AiCitizensConfig.set("baseUrl", value);
        }
        sender.sendMessage(new TextComponentString("\u00a7aEndpoint set to \u00a7f" + AiCitizensConfig.resolveBaseUrl()
                + " \u00a77(model \u00a7f" + AiCitizensConfig.resolveModel() + "\u00a77)"));
    }

    private static void requireArgs(String[] args, int min, String usage) throws CommandException {
        if (args.length < min) {
            throw new CommandException(usage);
        }
    }
}
