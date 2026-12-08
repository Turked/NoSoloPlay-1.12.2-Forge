package com.MechGaming.NoSoloPlay.client;

import java.io.File;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiDisconnected;
import net.minecraft.client.gui.GuiDownloadTerrain;
import net.minecraft.client.gui.GuiGameOver;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiWinGame;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraftforge.client.event.ClientChatEvent;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import com.MechGaming.NoSoloPlay.CommonProxy;
import com.MechGaming.NoSoloPlay.Network;

public final class ClientProxy extends CommonProxy {
    private Network.Status status = new Network.Status();
    private long receivedAt;
    private HudPreferences hud;
    private boolean editingRequested;

    @Override
    public void initialize() {
        hud = new HudPreferences(new File(Minecraft.getMinecraft().mcDataDir, "config/nosoloplay-client.cfg"));
        MinecraftForge.EVENT_BUS.register(this);
    }

    @Override
    public void receive(Network.Status incoming) {
        Minecraft.getMinecraft().addScheduledTask(() -> {
            status = incoming;
            receivedAt = System.nanoTime();
        });
    }

    @Override
    public boolean isPublicLan(MinecraftServer server) {
        return server instanceof IntegratedServer && ((IntegratedServer) server).getPublic();
    }

    @Override
    public boolean isClientWaiting() {
        Minecraft mc = Minecraft.getMinecraft();
        return status.mode == Network.WAIT && mc.getConnection() != null && mc.player != null
            && mc.player.isEntityAlive() && !(mc.currentScreen instanceof GuiWinGame);
    }

    @SubscribeEvent
    public void disconnected(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        Minecraft.getMinecraft().addScheduledTask(this::clear);
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (editingRequested) {
            editingRequested = false;
            mc.displayGuiScreen(new HudEditor(this, hud));
        } else if (isClientWaiting() && !canStayOpen(mc.currentScreen)) {
            if (!(mc.currentScreen instanceof WaitingScreen)) {
                mc.displayGuiScreen(new WaitingScreen(this));
            }
        } else if (mc.currentScreen instanceof WaitingScreen) {
            mc.displayGuiScreen(null);
        }
    }

    @SubscribeEvent
    public void openingScreen(GuiOpenEvent event) {
        if (isClientWaiting() && !(event.getGui() instanceof WaitingScreen) && !canStayOpen(event.getGui())) {
            event.setGui(new WaitingScreen(this));
        }
    }

    private boolean canStayOpen(GuiScreen screen) {
        return screen instanceof WaitingChat || screen instanceof HudEditor || screen instanceof GuiDownloadTerrain || screen instanceof GuiGameOver || screen instanceof GuiDisconnected
            || screen instanceof GuiWinGame;
    }

    @SubscribeEvent
    public void clientCommand(ClientChatEvent event) {
        String[] args = event.getMessage().trim().split("\\s+");
        if (args.length < 2 || !args[0].equalsIgnoreCase("/noSoloPlay") || !args[1].equalsIgnoreCase("ui")) {
            return;
        }
        event.setCanceled(true);
        Minecraft mc = Minecraft.getMinecraft();
        mc.ingameGUI.getChatGUI().addToSentMessages(event.getMessage());
        if (args.length == 2) {
            editingRequested = true;
            return;
        }
        String feedback = "usage";
        if (args.length == 3) {
            if (args[2].equalsIgnoreCase("reset")) {
                hud.reset();
                feedback = "reset";
            } else if (args[2].equalsIgnoreCase("enable") || args[2].equalsIgnoreCase("disable")) {
                hud.visible = args[2].equalsIgnoreCase("enable");
                hud.save();
                feedback = hud.visible ? "enabled" : "disabled";
            }
        }
        mc.ingameGUI.getChatGUI().printChatMessage(new TextComponentTranslation("nosoloplay.ui." + feedback));
    }

    @SubscribeEvent
    public void vanillaChat(RenderGameOverlayEvent.Chat event) {
        if (isClientWaiting()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void renderHud(RenderGameOverlayEvent.Post event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (event.getType() == RenderGameOverlayEvent.ElementType.ALL && isSoloPlaying()
                && status.countdown && hud.visible && mc.player.isEntityAlive()
                && !mc.gameSettings.showDebugInfo && !mc.gameSettings.hideGUI && !(mc.currentScreen instanceof HudEditor)) {
            SoloHud.Layout layout = new SoloHud.Layout(mc.fontRenderer, event.getResolution().getScaledWidth(),
                event.getResolution().getScaledHeight(), hud);
            SoloHud.draw(mc, layout, hud, remainingMillis(), status.allowanceMillis, false);
        }
    }

    boolean isSoloPlaying() {
        Minecraft mc = Minecraft.getMinecraft();
        return status.mode == Network.SOLO && mc.getConnection() != null && mc.player != null;
    }

    long remainingMillis() {
        return Math.max(0, status.remainingMillis - TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - receivedAt));
    }
    Network.Status status() {
        return status;
    }

    void clear() {
        status = new Network.Status();
    }
}
