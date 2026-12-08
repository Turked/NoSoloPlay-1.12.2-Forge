package com.MechGaming.NoSoloPlay.client;

import java.io.IOException;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.input.Keyboard;

final class HudEditor extends GuiScreen {
    private final ClientProxy client;
    private final HudPreferences preferences;
    private final WaitingScreen background;
    private int dragX, dragY;
    private boolean dragging;

    HudEditor(ClientProxy client, HudPreferences preferences) {
        this.client = client;
        this.preferences = preferences;
        background = new WaitingScreen(client);
    }

    @Override
    public void initGui() {
        background.setWorldAndResolution(mc, width, height);
        int center = width / 2;
        addButton(new GuiButton(0, center - 100, height - 30, 40, 20, "-"));
        addButton(new GuiButton(1, center - 56, height - 30, 40, 20, "+"));
        addButton(new GuiButton(2, center - 12, height - 30, 112, 20, I18n.format("gui.done")));
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        if (client.isClientWaiting()) {
            background.drawScreen(-1, -1, partialTicks);
        } else {
            drawDefaultBackground();
        }
        if (preferences.grid) {
            for (int x = 0; x < width; x += 20) {
                drawRect(x, 0, x + 1, height, 0x38FFFFFF);
            }
            for (int y = 0; y < height; y += 20) {
                drawRect(0, y, width, y + 1, 0x38FFFFFF);
            }
        }
        drawCenteredString(fontRenderer, I18n.format("nosoloplay.ui.hint", Math.round(preferences.scale * 100)),
            width / 2, height - 44, 0xFFFFFF);
        super.drawScreen(mouseX, mouseY, partialTicks);
        SoloHud.Layout layout = layout();
        drawRect(layout.x - 2, layout.y - 2, layout.x + layout.width + 2, layout.y + layout.height + 2, 0xAA000000);
        long allowance = client.status().allowanceMillis > 0 ? client.status().allowanceMillis : 3_600_000;
        long remaining = client.isSoloPlaying() ? client.remainingMillis() : allowance * 3 / 4;
        SoloHud.draw(mc, layout, preferences, remaining, allowance, true);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        SoloHud.Layout layout = layout();
        if (mouseButton == 0 && layout.contains(mouseX, mouseY)) {
            dragging = true;
            dragX = mouseX - layout.x;
            dragY = mouseY - layout.y;
            return;
        }
        super.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int button, long elapsed) {
        if (dragging) {
            layout().move(preferences, mouseX - dragX, mouseY - dragY);
        }
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        dragging = false;
        super.mouseReleased(mouseX, mouseY, state);
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 2) {
            mc.displayGuiScreen(null);
        } else {
            preferences.scale = MathHelper.clamp(preferences.scale + (button.id == 0 ? -0.25F : 0.25F), 0.75F, 2.5F);
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == Keyboard.KEY_G) {
            preferences.grid = !preferences.grid;
        } else {
            super.keyTyped(typedChar, keyCode);
        }
    }

    @Override
    public void onGuiClosed() {
        preferences.save();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private SoloHud.Layout layout() {
        return new SoloHud.Layout(fontRenderer, width, height, preferences);
    }
}
