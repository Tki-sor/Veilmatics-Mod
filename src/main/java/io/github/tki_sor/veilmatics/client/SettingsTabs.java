package io.github.tki_sor.veilmatics.client;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.AccessibilityOptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.gui.screens.options.SoundOptionsScreen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.client.gui.screens.options.controls.ControlsScreen;
import net.minecraft.network.chat.Component;

/** Peer pages share one return destination. Drill-downs keep their vanilla parent. */
public final class SettingsTabs {
    private static final String[] MAIN = {"game", "display", "audio", "controls", "access"};
    private static final String[] VIDEO = {"monitor", "quality", "preferences"};

    public interface Host {
        void veilmatics$attach(OptionsScreen root, int index);
    }

    private SettingsTabs() {}

    private static Screen open(OptionsScreen root, int index) {
        // Recreate quick switches from the values just changed on another page.
        if (index == 0) return new OptionsScreen(root.getLastScreen(), Minecraft.getInstance().options);
        Minecraft mc = Minecraft.getInstance();
        Screen back = root.getLastScreen();
        OptionsSubScreen page = switch (index) {
            case 1 -> new VideoSettingsScreen(back, mc, mc.options);
            case 2 -> new SoundOptionsScreen(back, mc.options);
            case 3 -> new ControlsScreen(back, mc.options);
            case 4 -> new AccessibilityOptionsScreen(back, mc.options);
            default -> throw new IllegalArgumentException();
        };
        ((Host) page).veilmatics$attach(root, index);
        return page;
    }

    public static void main(HeaderAndFooterLayout layout, OptionsScreen root, int active, Consumer<Screen> go) {
        layout.setHeaderHeight(active == 0 ? 84 : active == 1 ? 74 : 59);
        LinearLayout row = layout.addToHeader(LinearLayout.horizontal().spacing(3),
                setting -> setting.alignVerticallyTop().paddingTop(4));
        for (int i = 0; i < MAIN.length; i++) {
            int index = i;
            row.addChild(new Tab(MAIN[i], 59, 19, () -> active == index, button -> {
                if (active != index) go.accept(open(root, index));
            }));
        }
    }

    public static void video(HeaderAndFooterLayout layout, OptionsList list) {
        // OptionsList uses 25px control rows and shorter/taller section headers.
        int[] headers = new int[3];
        int count = 0;
        for (int i = 0; i < list.children().size() && count < 3; i++) {
            if (list.getRowBottom(i) - list.getRowTop(i) != 25) headers[count++] = i;
        }
        if (count != 3) return;
        LinearLayout row = layout.addToHeader(LinearLayout.horizontal().spacing(4),
                setting -> setting.alignVerticallyBottom().paddingBottom(4));
        // A large window may show several sections at once. Keep the clicked
        // anchor active while scrolling is clamped to the end of the list.
        class Anchor {
            int selected;
            double scroll;
            int current() {
                return list.scrollAmount() == scroll ? selected : SettingsTabs.current(list, headers);
            }
        }
        Anchor anchor = new Anchor();
        for (int i = 0; i < 3; i++) {
            int index = i;
            row.addChild(new Tab(VIDEO[i], 100, 16, () -> anchor.current() == index, button -> {
                int offset = list.getRowTop(headers[index]) - list.getRowTop(0);
                list.setScrollAmount(index == 0 ? 0 : offset + 16);
                anchor.selected = index;
                anchor.scroll = list.scrollAmount();
            }));
        }
    }

    private static int current(OptionsList list, int[] headers) {
        if (list.scrollAmount() <= 0) return 0;
        if (list.scrollAmount() + 1 >= list.maxScrollAmount()) return 2;
        return list.getRowTop(headers[1]) <= list.getY() + 10 ? 1 : 0;
    }

    private static final class Tab extends Button.Plain {
        private final BooleanSupplier selected;

        Tab(String key, int width, int height, BooleanSupplier selected, OnPress press) {
            super(0, 0, width, height, Component.translatable("tabs.veilmatics." + key), press, DEFAULT_NARRATION);
            this.selected = selected;
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            boolean on = selected.getAsBoolean();
            if (Minecraft.getInstance().options.highContrast().get()) {
                super.extractContents(g);
            } else {
                g.fill(x, y, x + w, y + h, isHighlighted() ? 0xff28605e : on ? 0xff704025 : 0xff10303d);
                g.fill(x, y + h - 1, x + w, y + h, isHighlighted() ? 0xff7ceada : 0xff3c7278);
                extractDefaultLabel(g.textRendererForWidget(this, GuiGraphicsExtractor.HoveredTextEffects.NONE));
            }
            if (on) g.fill(x, y + h - 2, x + w, y + h, 0xffffca7b);
        }
    }
}
