package com.itamio.aicitizens;

import com.itamio.aicitizens.citizen.CitizenManager;
import com.itamio.aicitizens.command.CommandAiCitizens;
import com.itamio.aicitizens.config.AiCitizensConfig;
import com.itamio.aicitizens.recording.RecorderEvents;
import com.itamio.aicitizens.recording.RecordingManager;
import com.itamio.aicitizens.selftest.SelfTest;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPostInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.event.FMLServerStoppingEvent;
import org.apache.logging.log4j.Logger;

/**
 * Ai Citizens: record what you do in Minecraft, let an LLM generalize it into a
 * behavior profile, then spawn persistent citizens that redo it with variations.
 */
@Mod(modid = Tags.MOD_ID, name = Tags.MOD_NAME, version = Tags.VERSION, acceptableRemoteVersions = "*")
public final class AiCitizensMod {
    public static AiCitizensMod INSTANCE;
    public static Logger logger;

    public AiCitizensMod() {
        INSTANCE = this;
    }

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        logger = event.getModLog();
        AiCitizensConfig.load(event.getSuggestedConfigurationFile());
        MinecraftForge.EVENT_BUS.register(new RecorderEvents());
        MinecraftForge.EVENT_BUS.register(CitizenManager.instance());
        logger.info("Ai Citizens pre-init: {}-{}", Tags.MOD_ID, Tags.VERSION);
    }

    @Mod.EventHandler
    public void postInit(FMLPostInitializationEvent event) {
        if (Boolean.getBoolean("aicitizens.selftest")) {
            SelfTest.run();
        }
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        event.registerServerCommand(new CommandAiCitizens());
    }

    @Mod.EventHandler
    public void serverStarted(FMLServerStartedEvent event) {
        CitizenManager.instance().requestRestore();
        if (Boolean.getBoolean("aicitizens.selftest.server")) {
            SelfTest.startServerTest(FMLCommonHandler.instance().getMinecraftServerInstance());
        }
    }

    @Mod.EventHandler
    public void serverStopping(FMLServerStoppingEvent event) {
        RecordingManager.onServerStopping();
        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (server != null) {
            CitizenManager.instance().onServerStopping(server);
        }
    }
}
