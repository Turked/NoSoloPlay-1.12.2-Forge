package com.MechGaming.NoSoloPlay.client;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.toasts.IToast;
import net.minecraft.client.gui.toasts.SystemToast;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.MathHelper;
import com.MechGaming.NoSoloPlay.NoSoloPlay;

final class SoloHud {
    private static final ResourceLocation CLOCK = new ResourceLocation(NoSoloPlay.ID, "textures/gui/clock.png");
    private static final int ICON = 10;
    private static final int GAP = 3;
    private static final int MARGIN = 4;

    private SoloHud() {}

    static final class Layout {
        final int x, y, width, height, travelX, travelY;

        Layout(FontRenderer font, int screenWidth, int screenHeight, HudPreferences preferences) {
            width = (int) Math.ceil((ICON + GAP + font.getStringWidth("00:00:00") + 1) * preferences.scale);
            height = (int) Math.ceil((Math.max(ICON, font.FONT_HEIGHT) + 1) * preferences.scale);
            travelX = Math.max(0, screenWidth - 2 * MARGIN - width);
            travelY = Math.max(0, screenHeight - 2 * MARGIN - height);
            x = MARGIN + Math.round(travelX * preferences.x);
            y = MARGIN + Math.round(travelY * preferences.y);
        }

        boolean contains(int mouseX, int mouseY) {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        }

        void move(HudPreferences preferences, int left, int top) {
            if (travelX > 0) {
                preferences.x = MathHelper.clamp((left - MARGIN) / (float) travelX, 0, 1);
            }
            if (travelY > 0) {
                preferences.y = MathHelper.clamp((top - MARGIN) / (float) travelY, 0, 1);
            }
        }
    }

    static void draw(Minecraft mc, Layout layout, HudPreferences preferences, long millis, long allowance, boolean preview) {
        FontRenderer font = mc.fontRenderer;
        int x = layout.x;
        if (!preview && preferences.x == 1 && preferences.y == 0 && hasToast(mc)) {
            x = Math.max(MARGIN, x - 160);
        }
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, layout.y, 0);
        GlStateManager.scale(preferences.scale, preferences.scale, 1);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,
            GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA, GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        GlStateManager.color(1, 1, 1, 1);
        mc.getTextureManager().bindTexture(CLOCK);
        Gui.drawScaledCustomSizeModalRect(0, 0, frame(millis, allowance) * 16, 0, 16, 16, ICON, ICON, 128, 16);
        font.drawStringWithShadow(time(millis), ICON + GAP, (ICON - font.FONT_HEIGHT) / 2,
            millis <= 300_000 ? 0xFF5555 : 0xFFFFFF);
        GlStateManager.popMatrix();
        GlStateManager.color(1, 1, 1, 1);
    }

    static int frame(long millis, long allowance) {
        if (allowance <= 0) {
            return 0;
        }
        double remaining = MathHelper.clamp(millis / (double) allowance, 0, 1);
        return (int) Math.round((1 - remaining) * 8) & 7;
    }

    private static boolean hasToast(Minecraft mc) {
        if (mc.getToastGui().getToast(IToast.class, IToast.NO_TOKEN) != null) {
            return true;
        }
        for (SystemToast.Type type : SystemToast.Type.values()) {
            if (mc.getToastGui().getToast(SystemToast.class, type) != null) {
                return true;
            }
        }
        return false;
    }

    static String time(long millis) {
        long seconds = millis == 0 ? 0 : 1 + (millis - 1) / 1000;
        return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }
}
