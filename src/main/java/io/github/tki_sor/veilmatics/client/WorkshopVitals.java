package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import static io.github.tki_sor.veilmatics.client.VitalsScale.*;

/// A pair of flush meters, not a second HUD. Each drawing is called by its
/// own vanilla layer so cancellations, contextual bars and F1 still work.
public final class WorkshopVitals {
    private static final int FRAME = 0xF54C6971, PANEL = 0xF012232B, BED = 0xFF1B3440;
    private static final int TEXT = 0xFFE2EDE9, CYAN = 0xFF72D2D3, GOLD = 0xFFFFCE7B;
    private static final int COPPER = 0xFFD99757, LIFE = 0xFF6CB79F, ALERT = 0xFFD46A4C;
    private static final int METAL = 0xFF91ACB5, OXYGEN = 0xFF70B8DA;
    private static final String[] TWENTY = new String[21];

    static {
        for (int i = 0; i < TWENTY.length; i++) TWENTY[i] = i + "/20";
    }

    private enum Symbol { MEDICAL, GRAIN, SADDLE }

    private WorkshopVitals() {}

    public static void health(GuiGraphicsExtractor g, Player player, int x, int row,
                              int now, int previous, int absorption) {
        int max = Math.max(1, (int) Math.ceil(player.getMaxHealth()));
        boolean low = warning(player.getHealth(), player.getMaxHealth());
        int condition = player.hasEffect(MobEffects.POISON) ? 0xFFACBC72
                : player.hasEffect(MobEffects.WITHER) ? 0xFFB6A1C2
                : player.isFullyFrozen() ? 0xFF9FDEF5
                : player.hasEffect(MobEffects.REGENERATION) ? 0xFFABE8C6 : LIFE;
        meter(g, x, row - 1, Symbol.MEDICAL, now, max, low ? ALERT : condition,
                condition, low, previous, absorption, 0);
        if (player.level().getLevelData().isHardcore()) {
            g.fill(x + 1, row - 1, x + 10, row, GOLD);
            g.fill(x + 1, row + 8, x + 10, row + 9, GOLD);
        }
    }

    public static void food(GuiGraphicsExtractor g, Player player, int row, int right) {
        var food = player.getFoodData();
        int now = food.getFoodLevel();
        int color = player.hasEffect(MobEffects.HUNGER) ? 0xFFA7AD68 : COPPER;
        meter(g, right - GAUGE, row - 1, Symbol.GRAIN, now, 20,
                warning(now, 20) ? ALERT : color, color, warning(now, 20),
                now, 0, food.getSaturationLevel());
    }

    public static void mount(GuiGraphicsExtractor g, LivingEntity ride, int row) {
        float health = ride.getHealth(), max = ride.getMaxHealth();
        boolean low = warning(health, max);
        meter(g, g.guiWidth() / 2 + HALF - GAUGE, row - 1, Symbol.SADDLE,
                (int) Math.ceil(health), (int) Math.ceil(max), low ? ALERT : METAL,
                METAL, low, 0, 0, 0);
    }

    private static void meter(GuiGraphicsExtractor g, int x, int y, Symbol icon, int value,
                              int max, int color, int accent, boolean low,
                              int last, int absorption, float saturation) {
        var font = Minecraft.getInstance().font;
        String amount = max == 20 && value >= 0 && value < TWENTY.length
                ? TWENTY[value] : value + "/" + max;
        String bonus = absorption > 0 ? "+" + absorption : "";
        int label = font.width(amount), extra = bonus.isEmpty() ? 0 : 1 + font.width(bonus);
        int readout = readoutWidth(label + extra), span = trackWidth(readout);
        boolean reverse = icon != Symbol.MEDICAL;
        int left = reverse ? x + GAUGE - ICON - span - 1 : x + ICON + 1;
        int digits = reverse ? x + 3 : x + GAUGE - readout - 3;

        g.fill(x, y, x + GAUGE, y + STEP, low ? ALERT : FRAME);
        g.fill(x + 1, y + 1, x + GAUGE - 1, y + STEP - 1, PANEL);
        int ox = reverse ? x + GAUGE - 9 : x + 2;
        symbol(g, icon, ox, y + 2, low && accent == LIFE ? 0xFFFFBC9D : accent);
        g.fill(left, y + 2, left + span, y + 8, BED);
        int spanNow = fill(span, value, max);
        // The pale remnant uses the game's existing damage memory. No secondary timer.
        if (last > value && !WorkshopMotion.reduced()) {
            strip(g, left, y + 2, span, fill(span, last, max), 6, reverse, 0xFF936653);
        }
        strip(g, left, y + 2, span, spanNow, 6, reverse, color);
        if (saturation > 0) {
            strip(g, left, y + 2, span, Math.min(spanNow, fill(span, saturation, max)), 1, reverse, 0xFFFFDF9D);
        }
        for (int mark = 1; mark < 4; mark++) {
            int tick = left + span * mark / 4;
            g.fill(tick, y + 6, tick + 1, y + 8, 0x8612232B);
        }
        // The background under the digits never changes with health or brightness.
        int ink = low ? 0xFFFFDBBC : TEXT;
        int width = label + extra;
        if (width > readout) {
            float scale = (float) readout / width;
            var pose = g.pose();
            pose.pushMatrix();
            pose.translate(digits, y + Math.round((STEP - 8 * scale) / 2));
            pose.scale(scale, scale);
            print(g, 0, 0, ink, amount, label, bonus);
            pose.popMatrix();
        } else {
            print(g, digits + (readout - width) / 2, y + 1, ink, amount, label, bonus);
        }
    }

    private static void print(GuiGraphicsExtractor g, int x, int y, int ink,
                              String amount, int width, String bonus) {
        var font = Minecraft.getInstance().font;
        g.text(font, amount, x, y, ink, false);
        if (!bonus.isEmpty()) g.text(font, bonus, x + width + 1, y, GOLD, false);
    }

    private static void strip(GuiGraphicsExtractor g, int x, int y, int width, int amount,
                              int height, boolean reverse, int color) {
        if (amount == 0) return;
        int start = reverse ? x + width - amount : x;
        g.fill(start, y, start + amount, y + height, color);
    }

    private static void symbol(GuiGraphicsExtractor g, Symbol symbol, int x, int y, int ink) {
        switch (symbol) {
            case MEDICAL -> {
                g.fill(x + 2, y, x + 4, y + 6, ink);
                g.fill(x, y + 2, x + 6, y + 4, ink);
            }
            case GRAIN -> {
                g.fill(x + 3, y, x + 4, y + 6, ink);
                for (int i = 0; i < 2; i++) {
                    int n = y + 2 * i;
                    g.fill(x, n, x + 2, n + 1, ink);
                    g.fill(x + 1, n + 1, x + 3, n + 2, ink);
                    g.fill(x + 5, n, x + 7, n + 1, ink);
                    g.fill(x + 4, n + 1, x + 6, n + 2, ink);
                }
            }
            case SADDLE -> {
                g.fill(x, y, x + 2, y + 4, ink);
                g.fill(x + 5, y + 1, x + 7, y + 4, ink);
                g.fill(x, y + 2, x + 7, y + 4, ink);
                g.fill(x + 2, y + 3, x + 3, y + 6, ink);
                g.fill(x + 1, y + 5, x + 4, y + 6, ink);
            }
        }
    }

    public static void armor(GuiGraphicsExtractor g, int x, int row, int points) {
        if (points <= 0) return;
        int y = row - 9;
        int left = x + ICON;
        g.fill(x + 1, y, x + 9, y + 5, PANEL);
        g.fill(x + 2, y + 1, x + 8, y + 4, METAL);
        g.fill(x + 3, y + 4, x + 7, y + 5, METAL);
        g.fill(x + 4, y + 5, x + 6, y + 6, METAL);
        thin(g, left, y + 1, GAUGE - ICON, points, 20, METAL, false);
    }

    public static void air(GuiGraphicsExtractor g, Player player, int row, int right) {
        int y = row + 1;
        int n = player.getAirSupply(), max = player.getMaxAirSupply();
        int color = warning(n, max) ? ALERT : OXYGEN;
        thin(g, right - GAUGE, y + 1, GAUGE - ICON, n, max, color, true);
        g.fill(right - 10, y, right - 1, y + 6, PANEL);
        g.outline(right - 9, y + 1, 4, 4, color);
        g.fill(right - 4, y + 1, right - 2, y + 3, color);
    }

    private static void thin(GuiGraphicsExtractor g, int x, int y, int width, int value,
                             int capacity, int color, boolean reverse) {
        g.fill(x, y, x + width, y + 4, PANEL);
        strip(g, x + 1, y + 1, width - 2, fill(width - 2, value, capacity), 2, reverse, color);
    }

    public static void experience(GuiGraphicsExtractor g, float progress, int level) {
        int center = g.guiWidth() / 2, y = g.guiHeight() - 29;
        g.fill(center - HALF, y, center + HALF, y + 5, PANEL);
        int width = fill(2 * HALF - 2, progress, 1);
        strip(g, center - HALF + 1, y + 1, 2 * HALF - 2, width, 3, false, CYAN);
        if (level <= 0) level(g, 0);
    }

    public static void level(GuiGraphicsExtractor g, int level) {
        var font = Minecraft.getInstance().font;
        String text = level <= 0 ? "0" : Integer.toString(level);
        int width = font.width(text), x = g.guiWidth() / 2, y = g.guiHeight() - 40;
        g.fill(x - 9, y, x + 9, y + STEP, PANEL);
        var pose = g.pose();
        pose.pushMatrix();
        float factor = Math.min(1, (BADGE - 3F) / Math.max(1, width));
        pose.translate(x - Math.round(width * factor / 2), y + Math.round((STEP - 8 * factor) / 2));
        pose.scale(factor, factor);
        g.text(font, text, 0, 0, level > 0 ? CYAN : METAL, false);
        pose.popMatrix();
    }
}
