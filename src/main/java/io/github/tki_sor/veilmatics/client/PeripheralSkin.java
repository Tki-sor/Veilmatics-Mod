package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.gui.screens.CreditsAndAttributionScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.WinScreen;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import net.minecraft.client.gui.screens.telemetry.TelemetryInfoScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

@EventBusSubscriber(modid = "veilmatics", value = Dist.CLIENT)
public final class PeripheralSkin {
    private PeripheralSkin() {}

    public static boolean themed(Screen screen) {
        // The end poem renders its own portal instead of the menu backdrop.
        return screen.getClass() == CreditsAndAttributionScreen.class
                || screen.getClass() == TelemetryInfoScreen.class || screen.getClass() == WinScreen.class;
    }

    @SubscribeEvent
    public static void fitColumns(ScreenEvent.Render.Background event) {
        Screen screen = event.getScreen();
        if (screen.getClass() != PackSelectionScreen.class) return;
        // Original 200px columns leave their icon hit areas outside a 320px GUI.
        int width = Math.min(200, (screen.width - 26) / 2);
        int gap = Math.min(15, (screen.width - 2 * width - 12) / 2);
        int index = 0;
        for (var child : screen.children()) {
            if (!(child instanceof TransferableSelectionList list)) continue;
            int x = index++ == 0 ? screen.width / 2 - gap - width : screen.width / 2 + gap;
            if (list.getX() != x || list.getWidth() != width) {
                list.updateSizeAndPosition(width, list.getHeight(), x, list.getY());
            }
        }
    }
}
