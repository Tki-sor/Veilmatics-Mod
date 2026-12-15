package io.github.tki_sor.veilmatics.client.planner;

import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.server.WorkshopFreight;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

/// A loaded bank, shown at the same cadence as a dedicated warehouse run.
/// For long lines draw two short inspection windows, never hundreds of
/// overlapping items. The omitted middle still takes its full travel time.
final class MovingFreight {
    private MovingFreight() {}

    static void draw(WorkshopBoard desk, GuiGraphicsExtractor g, WorkshopFreight.Bank bank,
                     List<ItemStack> cargo, int clock, boolean cold, int top, int gap) {
        boolean empty = bank.parallel() == 0 || cargo.isEmpty();
        int rows = Math.clamp(bank.parallel(), 1, Math.clamp((gap - 24) / 13, 1, 3));
        int x = desk.left + 15;
        int width = desk.split - 31;
        int travel = Math.toIntExact(bank.firstTicks());
        int cadence = 2 * BeltTransfer.stepTicks(bank.fast());
        int centre = desk.top + top + (gap - 3) / 2;
        String rest = bank.parallel() > rows ? "+" + (bank.parallel() - rows) : "";
        if (!rest.isEmpty()) {
            desk.end(g, rest, desk.split - 16, centre - desk.top - 4, WorkshopBoard.SILVER);
            width -= net.minecraft.client.Minecraft.getInstance().font.width(rest) + 5;
        }
        if (width < 28 || gap < 31) return;
        int stride = Math.clamp((gap - 23) / rows, 9, 14);
        int icon = Math.min(stride - 1, 13);
        int peek = Math.max(1, (width - 19) / 36) * cadence;
        for (int row = 0; row < rows; row++) {
            int y = centre + ((2 * row - rows + 1) * stride) / 2;
            if (travel <= 2 * peek) {
                Transmission.belt(g, x, y - 2, width, empty ? 0 : clock, bank.fast());
                if (!empty) drawWindow(g, cargo, row, x, y, width, icon, clock, cold, 0, travel, cadence);
            } else {
                int slot = (width - 15) / 2;
                int tail = x + width - slot;
                Transmission.belt(g, x, y - 2, slot, empty ? 0 : clock, bank.fast());
                Transmission.belt(g, tail, y - 2, slot, empty ? 0 : clock, bank.fast());
                for (int i = 0; i < 4; ++i) {
                    int k = x + slot + 6 - i;
                    g.fill(k, y - 2 + i * 2, k + 2, y + i * 2, WorkshopBoard.RIM);
                    g.fill(k + 5, y - 2 + i * 2, k + 7, y + i * 2, WorkshopBoard.RIM);
                }
                if (!empty) {
                    drawWindow(g, cargo, row, x, y, slot, icon, clock, cold, 0, peek, cadence);
                    drawWindow(g, cargo, row, tail, y, slot, icon, clock, cold, travel - peek, travel, cadence);
                }
            }
        }
    }

    private static void drawWindow(GuiGraphicsExtractor g, List<ItemStack> cargo, int row, int x, int y,
                                   int width, int size, int clock, boolean cold, int start, int end, int cadence) {
        int age = start + Math.floorMod(clock - start, cadence);
        for (; age < end && (!cold || age < clock); age += cadence) {
            int parcel = (clock - age) / cadence;
            var stack = cargo.get(Math.floorMod(parcel + row, cargo.size()));
            float dx = (width - size) * (age - start) / (float)(end - start);
            var pose = g.pose();
            pose.pushMatrix();
            pose.translate(x + dx, y - size * .5f);
            pose.scale(size / 16f, size / 16f);
            g.item(stack, 0, 0);
            pose.popMatrix();
        }
    }
}
