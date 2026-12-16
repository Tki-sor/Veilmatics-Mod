package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PunchedStripItem;
import io.github.tki_sor.veilmatics.simulation.CamScore;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import org.jspecify.annotations.Nullable;

/// A scratch clip for the current connection, distinct from a punched item. Never
/// access the OS clipboard or trigger a server command from this client-only tool.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class CamClip {
    private static final Identifier SHEET = Identifier.fromNamespaceAndPath(
            Veilmatics.MOD_ID, "textures/gui/punched_strip.png");
    private static @Nullable CamScore clip;

    private CamClip() {}

    @SubscribeEvent public static void register(RegisterClientTooltipComponentFactoriesEvent event) {
        event.register(PunchedStripItem.Impression.class, punched -> new Ticket(punched.score()));
    }

    @SubscribeEvent public static void clear(ClientPlayerNetworkEvent.LoggingOut event) {
        clip = null;
    }

    public static void copy(CamScore score) { clip = score; }
    public static boolean matches(CamScore score) { return score.equals(clip); }
    static @Nullable CamScore pattern() { return clip; }

    static CamScore swap(CamScore current) {
        CamScore held = clip;
        if (held == null) return current;
        clip = current;
        return held;
    }

    public static void draw(GuiGraphicsExtractor g, int x, int y, CamScore current, boolean hot) {
        int u = clip == null ? 51 : matches(current) ? 89 : 70;
        sprite(g, x, y, u, 33, 16, 14);
        if (hot) g.fill(x + 2, y + 13, x + 14, y + 14, 0xfff7c87e);
    }

    private static void sprite(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, SHEET, x, y, u, v, w, h, 130, 48);
    }

    private record Ticket(CamScore score) implements ClientTooltipComponent {
        @Override public int getWidth(Font font) { return 130; }
        @Override public int getHeight(Font font) { return 34; }

        @Override public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor g) {
            sprite(g, x, y, 0, 0, 130, 31);
            for (int i = 0; i < CamScore.STEPS; i++) {
                int code = score.contacts(i);
                if ((code & CamScore.LEFT) != 0) sprite(g, x + 16 + 11 * i, y + 11, 0, 33, 7, 6);
                if ((code & CamScore.RIGHT) != 0) sprite(g, x + 16 + 11 * i, y + 19, 9, 33, 7, 6);
            }
            int stop = x + 14 + 11 * score.span();
            if (score.span() < CamScore.STEPS) g.fill(stop, y + 3, x + 103, y + 26, 0x8a443327);
            g.fill(stop, y + 3, stop + 1, y + 26, 0xff824522);
            g.fill(stop - 1, y + 2, stop + 2, y + 4, 0xff5c3626);
            sprite(g, x + 105, y + 17, score.pulsed() ? 35 : 22, 34, 11, 6);
        }
    }
}
