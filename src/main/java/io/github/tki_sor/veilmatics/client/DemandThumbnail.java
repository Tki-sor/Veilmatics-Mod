package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.DemandSlipItem;
import io.github.tki_sor.veilmatics.simulation.DemandTape;
import io.github.tki_sor.veilmatics.simulation.DemandWatch;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;

/// A ragged edge means that the machine has not seen a full strip yet,
/// not that the unobserved intervals were idle.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
final class DemandThumbnail {
    @SubscribeEvent public static void register(RegisterClientTooltipComponentFactoriesEvent event) {
        event.register(DemandSlipItem.Thumb.class, slip -> new Thumb(slip.tape()));
    }

    private record Thumb(DemandTape tape) implements ClientTooltipComponent {
        @Override public int getWidth(Font font) { return 150; }
        @Override public int getHeight(Font font) { return 59; }

        @Override public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor g) {
            var trial = tape.start(tape.pin());
            var stock = tape.start(tape.source());
            g.fill(x+1, y, x+147, y+55, 0xff9b6742);
            g.fill(x+2, y+1, x+146, y+54, 0xfff9e3af);
            g.fill(x+5, y+15, x+141, y+16, 0xffc79c66);
            g.fill(x+5, y+42, x+141, y+43, 0xff996b45);
            int paper = tape.loads().size();
            for (int i=0; i<DemandTape.LIMIT; i++) {
                int a=x+8+i*6;
                g.fill(a, y+49, a+4, y+51, 0xffb7915e);
                if (i >= paper) {
                    if (i == paper) for (int r=0; r<7; r++) g.fill(a, y+16+r*4, a+1, y+18+r*4, 0xffb59260);
                    continue;
                }
                int raw = tape.loads().get(i);
                tape.sample(trial, raw);
                tape.sample(stock, raw);
                int w = trial.reading();
                if (w > 0) g.fill(a, y+42-Math.max(1,24*w/DemandWatch.MAX), a+5, y+42, 0xff166c67);
                if (trial.shed()) g.fill(a, y+44, a+6, y+47, 0xffbb3f25);
                if (stock.shed()) g.fill(a, y+49, a+5, y+51, 0xff513924);
            }
            int mark=y+42-trial.threshold()*24/DemandWatch.MAX;
            if (tape.reserve()) {
                int clear = y + 42 - (trial.threshold() + DemandWatch.MAX / 10) * 24 / DemandWatch.MAX;
                for (int i = x + 6; i < x + 139; i += 6)
                    g.fill(i, clear, i + 3, clear + 1, 0xff735038);
            }
            g.fill(x+6, mark, x+139, mark+1, 0xffcc4725);
            g.fill(x+137, mark-1, x+143, mark+2, 0xffa23723);
            var span=EngineeringUnits.duration(Electrical.seconds(tape.durationTicks()));
            var peak = tape.reserve() ? "↓ " + DemandWatch.percent(trial.peak()) + "%" : EngineeringUnits.power(trial.peak());
            var pin = tape.reserve() ? DemandWatch.percent(trial.threshold()) + "%" : EngineeringUnits.power(trial.threshold());
            g.text(font, span, x+6, y+4, 0xff5b412a, false);
            g.text(font, peak, x+77-font.width(peak)/2, y+4, 0xff16635d, false);
            g.text(font, pin, x+141-font.width(pin), y+4, 0xffad321e, false);
        }
    }
}
