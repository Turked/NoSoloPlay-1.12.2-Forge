package com.MechGaming.NoSoloPlay;

import net.minecraft.server.MinecraftServer;

public class CommonProxy {
    public void initialize() {}

    public void receive(Network.Status status) {}

    public boolean isPublicLan(MinecraftServer server) {
        return false;
    }

    public boolean isClientWaiting() {
        return false;
    }
}
