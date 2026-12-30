package com.itamio.aicitizens.economy;

import com.itamio.aicitizens.AiCitizensMod;
import com.itamio.aicitizens.config.AiCitizensConfig;
import com.itamio.aicitizens.item.ItemBank;
import com.itamio.aicitizens.recording.RecordingManager;
import com.itamio.aicitizens.util.JsonFiles;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.Loader;

import java.io.File;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Money bridge for buying Citizen Spawn Eggs. When the Shop mod is installed
 * (asd.itamio.shop.EconomyData / ShopMod / PriceEngine, looked up reflectively
 * so Ai Citizens stays standalone) it reads and edits the player's Shop
 * balance and uses the Shop price engine. Otherwise a small JSON wallet stored
 * in the world's aicitizens folder is used.
 */
public final class EconomyBridge {
    private static final String SHOP_ECONOMY = "asd.itamio.shop.EconomyData";
    private static final String SHOP_MOD = "asd.itamio.shop.ShopMod";
    private static final String SHOP_PRICE_ENGINE = "asd.itamio.shop.PriceEngine";

    /** JSON shape of the fallback wallet (<world>/aicitizens/economy.json). */
    public static final class WalletData {
        public Map<String, Double> balances = new HashMap<String, Double>();
    }

    private static boolean shopChecked;
    private static boolean shopAvailable;
    private static boolean shopBroken;
    private static Method economyGet;
    private static Method getBalanceMethod;
    private static Method subtractBalanceMethod;
    private static Method addBalanceMethod;
    private static Method registerPlayerMethod;
    private static Method getPriceEngineMethod;
    private static Method getBuyPriceMethod;

    private EconomyBridge() {
    }

    private static synchronized boolean checkShop() {
        if (shopChecked) {
            return shopAvailable && !shopBroken;
        }
        shopChecked = true;
        try {
            if (!Loader.isModLoaded("shop")) {
                return false;
            }
            Class<?> economyClass = Class.forName(SHOP_ECONOMY);
            economyGet = economyClass.getMethod("get", World.class);
            getBalanceMethod = economyClass.getMethod("getBalance", UUID.class);
            subtractBalanceMethod = economyClass.getMethod("subtractBalance", UUID.class, double.class);
            addBalanceMethod = economyClass.getMethod("addBalance", UUID.class, double.class);
            registerPlayerMethod = economyClass.getMethod("registerPlayer", String.class, UUID.class);
            try {
                Class<?> shopMod = Class.forName(SHOP_MOD);
                getPriceEngineMethod = shopMod.getMethod("getPriceEngine");
                Class<?> priceEngine = Class.forName(SHOP_PRICE_ENGINE);
                getBuyPriceMethod = priceEngine.getMethod("getBuyPrice", ItemStack.class);
            } catch (Throwable ignored) {
                getPriceEngineMethod = null;
                getBuyPriceMethod = null;
            }
            shopAvailable = true;
            AiCitizensMod.logger.info("Shop mod economy detected: using Shop balances and price engine for spawn eggs");
            return true;
        } catch (Throwable failure) {
            shopAvailable = false;
            AiCitizensMod.logger.info("Shop economy not available, using built-in wallet: {}", failure.toString());
            return false;
        }
    }

    private static Object shopEconomy(MinecraftServer server) throws Exception {
        World world = server.getWorld(0);
        if (world == null) {
            world = server.getEntityWorld();
        }
        return economyGet.invoke(null, world);
    }

    private static void markShopBroken(Throwable failure) {
        if (!shopBroken) {
            shopBroken = true;
            AiCitizensMod.logger.warn("Shop economy reflection failed; falling back to built-in wallet: {}", failure.toString());
        }
    }

    public static double getBalance(MinecraftServer server, UUID uuid) {
        if (checkShop() && server != null) {
            try {
                Object economy = shopEconomy(server);
                return ((Number) getBalanceMethod.invoke(economy, uuid)).doubleValue();
            } catch (Throwable failure) {
                markShopBroken(failure);
            }
        }
        return walletGet(server, uuid);
    }

    public static boolean subtractBalance(MinecraftServer server, UUID uuid, double amount) {
        if (amount < 0 || Double.isNaN(amount) || Double.isInfinite(amount)) {
            return false;
        }
        if (checkShop() && server != null) {
            try {
                Object economy = shopEconomy(server);
                Object result = subtractBalanceMethod.invoke(economy, uuid, amount);
                if (result instanceof Boolean) {
                    return ((Boolean) result).booleanValue();
                }
            } catch (Throwable failure) {
                markShopBroken(failure);
            }
        }
        double current = walletGet(server, uuid);
        if (current + 0.000001D < amount) {
            return false;
        }
        walletSet(server, uuid, current - amount);
        return true;
    }

    public static void addBalance(MinecraftServer server, UUID uuid, String name, double amount) {
        if (amount <= 0 || Double.isNaN(amount) || Double.isInfinite(amount)) {
            return;
        }
        if (checkShop() && server != null) {
            try {
                Object economy = shopEconomy(server);
                if (name != null && !name.isEmpty() && registerPlayerMethod != null) {
                    registerPlayerMethod.invoke(economy, name, uuid);
                }
                addBalanceMethod.invoke(economy, uuid, amount);
                return;
            } catch (Throwable failure) {
                markShopBroken(failure);
            }
        }
        walletSet(server, uuid, walletGet(server, uuid) + amount);
    }

    /** Buy price of one Citizen Spawn Egg (Shop price engine when present, else config). */
    public static double spawnEggPrice(MinecraftServer server) {
        if (checkShop()) {
            try {
                if (getPriceEngineMethod != null && getBuyPriceMethod != null) {
                    Object priceEngine = getPriceEngineMethod.invoke(null);
                    if (priceEngine != null) {
                        Object price = getBuyPriceMethod.invoke(priceEngine, new ItemStack(ItemBank.SPAWN_EGG));
                        if (price instanceof Number) {
                            return ((Number) price).doubleValue();
                        }
                    }
                }
            } catch (Throwable failure) {
                markShopBroken(failure);
            }
        }
        return Math.max(0.0D, (double) AiCitizensConfig.spawnEggPrice);
    }

    /** Deducts money and gives the player the requested number of spawn eggs (1..64). */
    public static boolean buySpawnEgg(EntityPlayerMP player, int count) {
        if (count < 1 || count > 64) {
            player.sendMessage(new TextComponentString("\u00a7cCount must be between 1 and 64."));
            return false;
        }
        MinecraftServer server = player.getServer();
        double unit = spawnEggPrice(server);
        double total = unit * count;
        UUID uuid = player.getUniqueID();
        double balance = getBalance(server, uuid);
        if (balance + 0.000001D < total) {
            player.sendMessage(new TextComponentString("\u00a7cYou need $" + money(total) + " but have $" + money(balance) + "."));
            return false;
        }
        if (!subtractBalance(server, uuid, total)) {
            player.sendMessage(new TextComponentString("\u00a7cYou need $" + money(total) + " but have $" + money(getBalance(server, uuid)) + "."));
            return false;
        }
        int remaining = count;
        while (remaining > 0) {
            int stackSize = Math.min(remaining, 64);
            ItemStack stack = new ItemStack(ItemBank.SPAWN_EGG, stackSize);
            if (!player.addItemStackToInventory(stack)) {
                player.entityDropItem(new ItemStack(ItemBank.SPAWN_EGG, stackSize), 0.5F);
            }
            remaining -= stackSize;
        }
        player.sendMessage(new TextComponentString("\u00a7aBought " + count + "x Citizen Spawn Egg for $" + money(total) + "!"));
        player.sendMessage(new TextComponentString("\u00a77Balance: $" + money(getBalance(server, uuid))));
        return true;
    }

    public static String money(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    // ---------------- fallback JSON wallet ----------------

    private static File walletFile(MinecraftServer server) {
        return new File(RecordingManager.worldData(server), "economy.json");
    }

    private static WalletData loadWallet(MinecraftServer server) {
        if (server == null) {
            return new WalletData();
        }
        File file = walletFile(server);
        if (file.isFile()) {
            try {
                WalletData data = JsonFiles.read(file, WalletData.class);
                if (data != null) {
                    if (data.balances == null) {
                        data.balances = new HashMap<String, Double>();
                    }
                    return data;
                }
            } catch (Throwable failure) {
                AiCitizensMod.logger.warn("Could not read built-in wallet, starting fresh: {}", failure.toString());
            }
        }
        return new WalletData();
    }

    private static void saveWallet(MinecraftServer server, WalletData data) {
        if (server == null) {
            return;
        }
        try {
            JsonFiles.write(walletFile(server), data);
        } catch (Throwable failure) {
            AiCitizensMod.logger.warn("Could not save built-in wallet: {}", failure.toString());
        }
    }

    private static synchronized double walletGet(MinecraftServer server, UUID uuid) {
        if (server == null || uuid == null) {
            return 0.0D;
        }
        WalletData data = loadWallet(server);
        String key = uuid.toString();
        Double current = data.balances.get(key);
        if (current == null) {
            current = (double) AiCitizensConfig.startingMoney;
            data.balances.put(key, current);
            saveWallet(server, data);
        }
        return current;
    }

    private static synchronized void walletSet(MinecraftServer server, UUID uuid, double value) {
        if (server == null || uuid == null) {
            return;
        }
        WalletData data = loadWallet(server);
        data.balances.put(uuid.toString(), value);
        saveWallet(server, data);
    }
}
