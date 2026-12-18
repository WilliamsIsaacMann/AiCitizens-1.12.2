package com.itamio.aicitizens.citizen;

import com.mojang.authlib.properties.Property;
import net.minecraft.entity.player.EntityPlayerMP;

import java.util.Collection;

/** Copies a real player's signed skin texture onto a citizen when available. */
public final class SkinHelper {
    private SkinHelper() {
    }

    public static Property texturesOf(EntityPlayerMP player) {
        try {
            Collection<Property> properties = player.getGameProfile().getProperties().get("textures");
            if (properties == null || properties.isEmpty()) {
                return null;
            }
            return properties.iterator().next();
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static String valueOf(Property property) {
        return property == null || property.getValue() == null ? "" : property.getValue();
    }

    public static String signatureOf(Property property) {
        return property == null || property.getSignature() == null ? "" : property.getSignature();
    }
}
