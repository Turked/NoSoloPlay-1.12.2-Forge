package com.MechGaming.NoSoloPlay;

import net.minecraft.entity.Entity;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.Packet;
import com.MechGaming.NoSoloPlay.NoSoloPlay;
import com.MechGaming.NoSoloPlay.server.ServerController;

public final class WaitingHooks {
    private WaitingHooks() {}

    public static boolean frozen(Entity entity) {
        return ServerController.frozen(entity);
    }

    public static boolean clientFrozen() {
        return NoSoloPlay.proxy != null && NoSoloPlay.proxy.isClientWaiting();
    }

    public static boolean rejectPacket(NetHandlerPlayServer connection, Packet<?> packet) {
        return ServerController.rejectPacket(connection, packet);
    }
}
