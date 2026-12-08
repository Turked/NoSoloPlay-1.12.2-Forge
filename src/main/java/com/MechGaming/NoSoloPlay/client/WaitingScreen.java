package com.MechGaming.NoSoloPlay.client;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiMultiplayer;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.settings.KeyConflictContext;
import com.MechGaming.NoSoloPlay.Network;

final class WaitingScreen extends GuiScreen {
    private final ClientProxy client;
    private GuiButton solo;
    private long requestAvailableAt;

    WaitingScreen(ClientProxy client) {
        this.client = client;
    }

    @Override
    public void initGui() {
        int buttonWidth = Math.min(width - 16, 268);
        int x = (width - buttonWidth) / 2;
        solo = addButton(new GuiButton(0, x, height / 2 + 13, buttonWidth, 20, ""));
        addButton(new GuiButton(1, x, height / 2 + 40, buttonWidth, 20, I18n.format("menu.disconnect")));
        updateSoloButton();
    }

    @Override
    public void updateScreen() {
        updateSoloButton();
    }

    private void updateSoloButton() {
        Network.Status status = client.status();
        solo.visible = status.soloEnabled && status.remainingMillis > 0 && !status.storageUnavailable;
        solo.enabled = requestAvailableAt == 0 || System.nanoTime() - requestAvailableAt >= 0;
        String longLabel = I18n.format("nosoloplay.wait.solo", SoloHud.time(status.remainingMillis));
        solo.displayString = fontRenderer.getStringWidth(longLabel) < solo.width - 8
            ? longLabel : I18n.format("nosoloplay.wait.solo.short", SoloHud.time(status.remainingMillis));
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawRect(0, 0, width, height, 0xFF15283B);
        drawBackground(0);
        updateSoloButton();
        Network.Status status = client.status();
        int center = width / 2;
        int y = height / 2 - 54;
        drawCenteredString(fontRenderer, I18n.format("nosoloplay.wait.title"), center, y, 0xFFFFFF);
        drawCenteredString(fontRenderer, I18n.format("nosoloplay.wait.count", status.connected, status.required),
            center, y + 18, 0xFFFFFF);
        drawCenteredString(fontRenderer, I18n.format("nosoloplay.wait.message"), center, y + 35, 0xCCCCCC);
        if (status.soloEnabled && !solo.visible) {
            String key = status.storageUnavailable ? "nosoloplay.wait.unavailable" : "nosoloplay.wait.exhausted";
            drawCenteredString(fontRenderer, I18n.format(key), center, y + 56, 0xFFD36A);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
        drawChat(mc, height);
    }

    private static void drawChat(Minecraft mc, int height) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(0, height - 48, 0);
        mc.ingameGUI.getChatGUI().drawChat(mc.ingameGUI.getUpdateCounter());
        GlStateManager.popMatrix();
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (button == solo && solo.enabled && solo.visible) {
            requestAvailableAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
            solo.enabled = false;
            Network.CHANNEL.sendToServer(new Network.SoloRequest());
        } else if (button.id == 1 && mc.world != null) {
            boolean integrated = mc.isIntegratedServerRunning();
            client.clear();
            mc.world.sendQuittingDisconnectingPacket();
            mc.loadWorld(null);
            GuiMainMenu menu = new GuiMainMenu();
            mc.displayGuiScreen(integrated ? menu : new GuiMultiplayer(menu));
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (matches(mc.gameSettings.keyBindChat, keyCode)) {
            mc.displayGuiScreen(new WaitingChat(client, ""));
        } else if (matches(mc.gameSettings.keyBindCommand, keyCode)) {
            mc.displayGuiScreen(new WaitingChat(client, "/"));
        }
    }

    private static boolean matches(KeyBinding binding, int keyCode) {
        return keyCode != 0 && keyCode == binding.getKeyCode() && binding.getKeyModifier().isActive(KeyConflictContext.GUI);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
