package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ShiftCardItem;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ShiftBook;
import java.util.function.IntUnaryOperator;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;

/// Opposed bars: product above, energy below. Reference marks share both
/// scales; a future column is masked rather than reported as zero.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
final class ShiftGraph {
    static final int PRODUCT = 0xff217764, GRID = 0xffa44a24, OTHER = 0xff945475;
    static final int GHOST = 0xff314c63, COFFEE = 0xff56342b, DIM = 0xff846343;

    record Slice(int start, int end, int parts, int other, int jobs, int joules) {
        static Slice read(IntUnaryOperator fields, int first, int last) {
            int a = 0, b = 0, batches = 0, energy = 0;
            int age = fields.applyAsInt(ShiftBook.AGE);
            for (int i = first; i <= last; i++) {
                a += fields.applyAsInt(ShiftBook.PIECES + i);
                b += fields.applyAsInt(ShiftBook.OTHER + i);
                batches += fields.applyAsInt(ShiftBook.JOBS + i);
                energy += fields.applyAsInt(ShiftBook.JOULES + i);
            }
            int start = first * ShiftBook.WIDTH;
            int end = Math.clamp(age, start, (last + 1) * ShiftBook.WIDTH);
            return new Slice(start, end, a, b, batches, energy);
        }

        String duration() { return EngineeringUnits.duration(Electrical.seconds(end - start)); }
        String energy() { return EngineeringUnits.energy(joules); }
        String power() { return start == end ? "·" : EngineeringUnits.power(Electrical.watts(joules, end - start)); }
    }

    static void bars(GuiGraphicsExtractor g, int x, int y, int step, int reach, IntUnaryOperator data,
                     IntUnaryOperator history, boolean compare, int a, int b) {
        int peak = 1, power = 1, age = data.applyAsInt(ShiftBook.AGE);
        int oldAge = compare ? history.applyAsInt(ShiftBook.AGE) : 0;
        for (int i = 0; i < ShiftBook.BINS; i++) {
            peak = Math.max(peak, quantity(data, i));
            power = Math.max(power, data.applyAsInt(ShiftBook.JOULES + i));
            if (compare) {
                peak = Math.max(peak, quantity(history, i));
                power = Math.max(power, history.applyAsInt(ShiftBook.JOULES + i));
            }
        }
        for (int i = 0; i < ShiftBook.BINS; i++) {
            int u = x + i * step;
            boolean view = a < 0 || i >= a && i <= b;
            boolean future = i * ShiftBook.WIDTH >= age;
            if (future) g.fill(u + 1, y - reach, u + step, y + reach + 2, 0x1a5d4e47);
            if (view && a >= 0) {
                g.fill(u, y - reach - 2, u + step, y + reach + 4, 0x21be7641);
                g.fill(u, y - reach - 3, u + step, y - reach - 1, GRID);
                g.fill(u, y + reach + 3, u + step, y + reach + 5, GRID);
            }
            int v = u + step - 1;
            int bars = length(quantity(data, i), peak, reach);
            int goods = length(data.applyAsInt(ShiftBook.PIECES + i), peak, reach);
            int charge = length(data.applyAsInt(ShiftBook.JOULES + i), power, reach);
            if (!future) {
                if (goods != 0) g.fill(u + 2, y - goods, v, y, ink(PRODUCT, view));
                if (bars > goods) g.fill(u + 2, y - bars, v, y - goods, ink(OTHER, view));
                if (charge != 0) g.fill(u + 2, y + 2, v, y + 2 + charge, ink(GRID, view));
            }
            if (compare && i * ShiftBook.WIDTH < oldAge) {
                int prev = y - length(quantity(history, i), peak, reach);
                int cost = y + 1 + length(history.applyAsInt(ShiftBook.JOULES + i), power, reach);
                g.fill(u + 1, prev, v, prev + 1, GHOST);
                g.fill(u + 1, cost, v, cost + 1, GHOST);
                g.fill(u + 1, prev, u + 2, cost + 1, GHOST);
            }
        }
    }

    private static int ink(int rgb, boolean important) { return important ? rgb : rgb & 0x63ffffff; }

    private static int length(int quantity, int maximum, int height) {
        return quantity == 0 ? 0 : Math.max(1, Math.round(quantity * (float) height / maximum));
    }

    private static int quantity(IntUnaryOperator fields, int i) {
        return fields.applyAsInt(ShiftBook.PIECES + i) + fields.applyAsInt(ShiftBook.OTHER + i);
    }

    @SubscribeEvent public static void register(RegisterClientTooltipComponentFactoriesEvent event) {
        event.register(ShiftCardItem.Thumb.class, sheet -> new Preview(sheet.report()));
    }

    private static final class Preview implements ClientTooltipComponent {
        final ShiftCardItem.Card card;
        final Component name, score;
        final String energy;

        Preview(ShiftCardItem.Card card) {
            this.card = card;
            var slice = Slice.read(card::at, 0, ShiftBook.BINS - 1);
            name = card.product().equals(ShiftCardItem.NONE) ? Component.translatable("shift.veilmatics.unset")
                    : BuiltInRegistries.ITEM.getOptional(card.product()).map(i -> i.getDefaultInstance().getHoverName())
                    .orElse(Component.translatable("shift.veilmatics.unset"));
            score = Component.literal(slice.parts + "/" + card.at(ShiftBook.TARGET));
            energy = slice.energy();
        }

        @Override public int getWidth(Font font) { return 150; }
        @Override public int getHeight(Font font) { return 63; }
        @Override public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor g) {
            g.fill(x, y, x + 150, y + 60, 0xff967449);
            g.fill(x + 1, y + 1, x + 149, y + 59, 0xffffeac2);
            for (int i = 0; i < 7; i++) {
                g.fill(x + 2, y + 3 + i * 8, x + 5, y + 7 + i * 8, COFFEE);
                g.fill(x + 145, y + 3 + i * 8, x + 148, y + 7 + i * 8, COFFEE);
            }
            g.text(font, font.plainSubstrByWidth(name.getString(), 83), x + 9, y + 4, COFFEE, false);
            g.text(font, score, x + 140 - font.width(score), y + 4, PRODUCT, false);
            g.fill(x + 9, y + 29, x + 141, y + 31, 0xffddc092);
            bars(g, x + 9, y + 29, 11, 14, card::at, card::at, false, -1, -1);
            g.text(font, Component.translatable("status.veilmatics.shift_clock.mark." + card.at(ShiftBook.MARK)),
                    x + 9, y + 48, COFFEE, false);
            g.text(font, energy, x + 140 - font.width(energy), y + 48, GRID, false);
        }
    }
}
