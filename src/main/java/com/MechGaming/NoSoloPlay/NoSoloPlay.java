package com.MechGaming.NoSoloPlay;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.event.FMLServerStoppingEvent;
import com.MechGaming.NoSoloPlay.server.ServerController;
import com.MechGaming.NoSoloPlay.server.NoSoloPlayCommand;
import com.MechGaming.NoSoloPlay.server.WaitingProtection;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(modid = NoSoloPlay.ID, name = "NoSoloPlay", version = NoSoloPlay.VERSION,
    acceptedMinecraftVersions = "[1.12.2]", dependencies = "required-after:forge@[14.23.5.2860,)")
public final class NoSoloPlay {
    public static final String ID = "nosoloplay";
    public static final String VERSION = "1.0.1";
    public static final Logger LOG = LogManager.getLogger(ID);

    @SidedProxy(clientSide = "com.MechGaming.NoSoloPlay.client.ClientProxy", serverSide = "com.MechGaming.NoSoloPlay.CommonProxy")
    public static CommonProxy proxy;

    private Settings settings;
    private ServerController controller;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        settings = Settings.load(event.getSuggestedConfigurationFile());
        Network.register();
        MinecraftForge.EVENT_BUS.register(new WaitingProtection());
        proxy.initialize();
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        // An integrated server starts before the host can open it to LAN.
        controller = new ServerController(settings, event.getServer());
        MinecraftForge.EVENT_BUS.register(controller);
        event.registerServerCommand(new NoSoloPlayCommand(controller));
    }

    @Mod.EventHandler
    public void serverStopping(FMLServerStoppingEvent event) {
        if (controller != null) {
            MinecraftForge.EVENT_BUS.unregister(controller);
            controller.stop();
            controller = null;
        }
    }
}
