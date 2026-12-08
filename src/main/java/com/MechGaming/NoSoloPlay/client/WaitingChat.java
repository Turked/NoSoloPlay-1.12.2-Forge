package com.MechGaming.NoSoloPlay.client;

import net.minecraft.client.gui.GuiChat;

final class WaitingChat extends GuiChat {
    private final ClientProxy client;
    private final WaitingScreen background;

    WaitingChat(ClientProxy client, String text) {
        super(text);
        this.client = client;
        background = new WaitingScreen(client);
    }

    @Override
    public void initGui() {
        super.initGui();
        background.setWorldAndResolution(mc, width, height);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        if (client.isClientWaiting()) {
            background.drawScreen(-1, -1, partialTicks);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }
}
