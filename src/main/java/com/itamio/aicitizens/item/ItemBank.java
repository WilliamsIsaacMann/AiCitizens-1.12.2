package com.itamio.aicitizens.item;

import com.itamio.aicitizens.Tags;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;

/** Registers Ai Citizens items (the buyable Citizen Spawn Egg). */
@Mod.EventBusSubscriber(modid = Tags.MOD_ID)
public final class ItemBank {
    public static final Item SPAWN_EGG = new ItemCitizenSpawnEgg()
            .setRegistryName(Tags.MOD_ID, "citizen_spawn_egg")
            .setTranslationKey(Tags.MOD_ID + ".citizen_spawn_egg")
            .setCreativeTab(CreativeTabs.MISC)
            .setMaxStackSize(64);

    private ItemBank() {
    }

    @SubscribeEvent
    public static void registerItems(RegistryEvent.Register<Item> event) {
        event.getRegistry().register(SPAWN_EGG);
    }
}
