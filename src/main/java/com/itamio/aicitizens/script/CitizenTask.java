package com.itamio.aicitizens.script;

import com.itamio.aicitizens.citizen.CitizenPlayer;
import net.minecraft.entity.player.EntityPlayerMP;

/** One unit of work executed by a citizen across one or more server ticks. */
public interface CitizenTask {
    String name();

    void tick(CitizenPlayer citizen, EntityPlayerMP player);

    boolean isDone();

    String result();

    void cancel(String reason);
}
