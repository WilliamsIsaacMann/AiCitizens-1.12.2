package com.itamio.aicitizens.proxy;

import com.itamio.aicitizens.client.ClientChatEvents;
import com.itamio.aicitizens.client.ClientPosExpander;
import com.itamio.aicitizens.item.ItemBank;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** Client-only wiring: `$pos` chat expansion, long chat screen and item models. */
@SideOnly(Side.CLIENT)
public class ClientProxy extends CommonProxy {
    @Override
    public void preInit(FMLPreInitializationEvent event) {
        MinecraftForge.EVENT_BUS.register(new ClientPosExpander());
        MinecraftForge.EVENT_BUS.register(new ClientChatEvents());
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onRegisterModels(ModelRegistryEvent event) {
        if (ItemBank.SPAWN_EGG != null && ItemBank.SPAWN_EGG.getRegistryName() != null) {
            ModelLoader.setCustomModelResourceLocation(ItemBank.SPAWN_EGG, 0,
                    new ModelResourceLocation(ItemBank.SPAWN_EGG.getRegistryName(), "inventory"));
        }
    }
}
