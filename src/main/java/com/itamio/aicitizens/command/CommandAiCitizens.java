package com.itamio.aicitizens.command;

import com.itamio.aicitizens.citizen.CitizenManager;
import com.itamio.aicitizens.citizen.NameGenerator;
import com.itamio.aicitizens.config.AiCitizensConfig;
import com.itamio.aicitizens.generalization.BehaviorProfile;
import com.itamio.aicitizens.generalization.Generalizer;
import com.itamio.aicitizens.recording.RecordingData;
import com.itamio.aicitizens.recording.RecordingManager;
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
        return "/aic record start|stop|status | generalize <recording> [description] | spawn <profile> [name] | citizens | stop <name> | stopall | recordings | profiles | config [set <key> <value>] | selftest";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return AiCitizensConfig.permissionLevel;
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args, BlockPos targetPos) {
        if (args.length == 1) {
            return getListOfStringsMatchingLastWord(args, "record", "generalize", "spawn", "citizens",
                    "stop", "stopall", "recordings", "profiles", "config", "selftest");
        }
        if (args.length == 2) {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "record":
                    return getListOfStringsMatchingLastWord(args, "start", "stop", "status");
                case "generalize":
                    return getListOfStringsMatchingLastWord(args, RecordingManager.list(server));
                case "spawn":
                    return getListOfStringsMatchingLastWord(args, Generalizer.listProfiles(server));
                case "stop":
                    return getListOfStringsMatchingLastWord(args, CitizenManager.instance().names());
                case "config":
                    return getListOfStringsMatchingLastWord(args, "set", "show");
                default:
                    return new ArrayList<String>();
            }
        }
        if (args.length == 3 && "config".equalsIgnoreCase(args[0]) && "set".equalsIgnoreCase(args[1])) {
            return getListOfStringsMatchingLastWord(args, "apiKey", "baseUrl", "model", "variationMultiplier");
        }
        if (args.length == 3 && "spawn".equalsIgnoreCase(args[0])) {
            BehaviorProfile profile = Generalizer.loadProfile(server, args[1]);
            if (profile != null && profile.namePool != null) {
                return getListOfStringsMatchingLastWord(args, profile.namePool);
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
                case "citizens":
                    sender.sendMessage(new TextComponentString("\u00a7b[Ai Citizens] \u00a77"
                            + CitizenManager.instance().status()));
                    break;
                case "stop":
                    requireArgs(args, 2, "/aic stop <citizen>");
                    CitizenManager.instance().stop(server, args[1], true);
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
                case "selftest":
                    String marker = SelfTest.run();
                    sender.sendMessage(new TextComponentString("\u00a7b[Ai Citizens] \u00a7f" + marker));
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
        sender.sendMessage(new TextComponentString("\u00a77[Ai Citizens] endpoint=\u00a7f" + AiCitizensConfig.resolveBaseUrl()
                + "\u00a77 model=\u00a7f" + AiCitizensConfig.resolveModel()
                + "\u00a77 key=\u00a7f" + (AiCitizensConfig.hasApiKey() ? "set" : "missing")
                + "\u00a77 variation=\u00a7f" + AiCitizensConfig.variationMultiplier
                + "\u00a77 citizens=\u00a7f" + CitizenManager.instance().count() + "/" + AiCitizensConfig.maxCitizens));
        sender.sendMessage(new TextComponentString("\u00a77Edit with \u00a7f/aic config set <apiKey|baseUrl|model|variationMultiplier> <value>"));
    }

    private static void requireArgs(String[] args, int min, String usage) throws CommandException {
        if (args.length < min) {
            throw new CommandException(usage);
        }
    }
}
