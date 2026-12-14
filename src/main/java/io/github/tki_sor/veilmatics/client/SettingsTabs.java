package io.github.tki_sor.veilmatics.client;

import java.util.ArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.AccessibilityOptionsScreen;
import net.minecraft.client.gui.screens.options.ChatOptionsScreen;
import net.minecraft.client.gui.screens.options.MouseSettingsScreen;
import net.minecraft.client.gui.screens.options.OnlineOptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.gui.screens.options.SkinCustomizationScreen;
import net.minecraft.client.gui.screens.options.SoundOptionsScreen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.client.gui.screens.options.controls.ControlsScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/** The five peer pages have the same return destination. Drill-downs keep their vanilla parent. */
public final class SettingsTabs {
    private static final String[] MAIN = {"game", "display", "audio", "controls", "access"};
    private static final String[] VIDEO = {"monitor", "quality", "preferences"};

    public interface Host {
        SettingsTabs veilmatics$tabs();
        default boolean veilmatics$hasTabs() { return veilmatics$tabs() != null; }
    }

    public interface Page extends Host {
        void veilmatics$attach(OptionsScreen root, int index);
    }

    private final OptionsScreen root;
    private final int active;
    private final Tab[] main = new Tab[MAIN.length];
    private final Tab[] video = new Tab[VIDEO.length];
    private SettingsDesk desk;

    public SettingsTabs(HeaderAndFooterLayout layout, OptionsScreen root, int active, Consumer<Screen> go) {
        this(layout, root, active, null, go);
    }

    private SettingsTabs(HeaderAndFooterLayout layout, OptionsScreen root, int active, Screen parent, Consumer<Screen> go) {
        this.root = root;
        this.active = active;
        int back = parent instanceof Host host ? host.veilmatics$tabs().active : -1;
        for (int i = 0; i < MAIN.length; i++) {
            int index = i;
            main[i] = layout.addToHeader(new Tab(MAIN[i], false, () -> active == index, button -> {
                if (active == index && index != back) return;
                Screen next = index == back ? parent : open(root, index);
                go.accept(next);
                Minecraft mc = Minecraft.getInstance();
                if (mc.getLastInputType().isKeyboard() && mc.gui.screen() == next && next instanceof Host host) {
                    SettingsTabs tabs = host.veilmatics$tabs();
                    next.setFocused(tabs.main[tabs.active]);
                }
            }));
        }
    }

    /** Only the stock, two-column drill-downs opened from a tabbed page share this desk. */
    public static SettingsTabs child(HeaderAndFooterLayout layout, Screen screen, Screen parent, Consumer<Screen> go) {
        if (!(parent instanceof Host host) || !host.veilmatics$hasTabs()) return null;
        SettingsTabs tabs = host.veilmatics$tabs();
        Class<?> type = screen.getClass();
        if (type == ChatOptionsScreen.class || type == SkinCustomizationScreen.class || type == OnlineOptionsScreen.class) {
            return new SettingsTabs(layout, tabs.root, 0, parent, go);
        }
        if (type == MouseSettingsScreen.class || type == ControlsScreen.class) {
            return new SettingsTabs(layout, tabs.root, 3, parent, go);
        }
        return null;
    }

    private static Screen open(OptionsScreen root, int index) {
        // Recreate the quick switches from the values just changed on a sibling page.
        Minecraft mc = Minecraft.getInstance();
        Screen back = root.getLastScreen();
        if (index == 0) return new OptionsScreen(back, mc.options);
        OptionsSubScreen page = switch (index) {
            case 1 -> new VideoSettingsScreen(back, mc, mc.options);
            case 2 -> new SoundOptionsScreen(back, mc.options);
            case 3 -> new ControlsScreen(back, mc.options);
            case 4 -> new AccessibilityOptionsScreen(back, mc.options);
            default -> throw new IllegalArgumentException();
        };
        ((Page) page).veilmatics$attach(root, index);
        return page;
    }

    public void video(HeaderAndFooterLayout layout, SettingsList list) {
        if (active != 1 || !list.hasSections(VIDEO.length)) return;
        for (int i = 0; i < VIDEO.length; i++) {
            int index = i;
            video[i] = layout.addToHeader(new Tab(VIDEO[i], true,
                    () -> list.section() == index, button -> list.seek(index)));
        }
    }

    public static boolean background(Screen screen, GuiGraphicsExtractor g) {
        if (!(screen instanceof Host host) || !host.veilmatics$hasTabs()) return false;
        SettingsTabs tabs = host.veilmatics$tabs();
        if (tabs.desk == null) return false;
        tabs.desk.paint(g, screen, tabs.active, tabs.title(screen));
        return true;
    }

    private Component title(Screen screen) {
        return screen instanceof OptionsScreen ? Component.translatable("tabs.veilmatics.game_title") : screen.getTitle();
    }

    /** Recalculate on resize, GUI scale changes and video restart warnings. */
    public void arrange(Screen screen, HeaderAndFooterLayout layout, AbstractWidget[] grid, SettingsList list) {
        int w = screen.width, h = screen.height;
        boolean compact = h < 315;
        boolean full = w < 456 || Minecraft.getInstance().options.highContrast().get();
        int width = Math.min(w - 22, Math.clamp(w * 42 / 100, 310, 406)) & ~1;
        int left = full ? (w - width) / 2 - 1 : Math.clamp((w - 380) / 10, 22, 90);
        int rim = full ? w : left * 2 + width;
        int top = Math.max(3, (h - 520) / 2) + Math.clamp((h - 245) / 6, 0, 44);
        int scale = compact || 2 * (21 + screen.getFont().width(title(screen))) > width ? 1 : 2;
        int heading = top + (compact ? 28 : 38);
        int body = heading + (scale == 1 ? 22 : 44);
        int step = Math.clamp(24 + (h - 250) / 26, 24, 32);
        int foot = h - Math.max(5, top) - 20;
        int gap = compact ? 10 : 19;
        int stride = (width + gap) / 2;
        int column = width - stride;
        desk = new SettingsDesk(rim, left, width, top, heading, scale);

        for (int i = 0; i < main.length; i++) {
            int x = left + i * width / main.length;
            main[i].setPosition(x, top);
            main[i].setWidth(left + (i + 1) * width / main.length - x - 2);
        }
        if (video[0] != null) {
            int available = width - (21 + screen.getFont().width(title(screen))) * scale - 10;
            boolean below = available < 190;
            int span = below ? width : Math.min(available, 220);
            int y = below ? body - 2 : heading + 8 * scale - 9;
            for (int i = 0; i < video.length; i++) {
                video[i].setPosition(left + width - span + i * span / 3, y);
                video[i].setWidth(span / 3 - 2);
            }
            if (below) body += 22;
        }
        var widgets = new ArrayList<AbstractWidget>();
        layout.visitWidgets(widgets::add);
        for (var widget : widgets) {
            if (!(widget instanceof StringWidget)) continue;
            if (widget.getMessage().equals(screen.getTitle())) {
                widget.setVisible(false); // Painted beside the page illustration, with room for the section links.
            } else if (key(widget).equals("options.restartRequired") && widget.isVisible()) {
                widget.setPosition(left, body);
                body += 13;
            }
        }

        int done = foot;
        if (grid != null) {
            int space = compact ? 9 : 18;
            done = Math.min(foot, body + step * 6 + space + (compact ? 4 : 24));
            for (var widget : widgets) {
                if (widget instanceof AbstractSliderButton) place(widget, left, body, column, 1);
                if (key(widget).equals("options.online")) place(widget, left + stride, body, column, 1);
            }
            for (int i = 0; i < grid.length; i++) {
                if (grid[i] == null) continue;
                int y = body + step * (1 + i / 2) + (i >= 4 ? space : 0);
                place(grid[i], left + (i % 2) * stride, y, column, i / 2 + 2);
            }
        } else if (list != null) {
            done = list.arrange(left, width, rim, body, foot, step, stride, active);
        }
        for (var widget : widgets) {
            if (widget.getMessage().equals(CommonComponents.GUI_DONE)) {
                int size = active == 4 ? column : Math.min(column, 112);
                place(widget, left + width - size, done, size, 10);
            } else if (key(widget).equals("options.accessibility.link")) {
                place(widget, left, done, column, 10);
            }
        }
    }

    private static String key(AbstractWidget widget) {
        return widget.getMessage().getContents() instanceof TranslatableContents t ? t.getKey() : "";
    }

    private static void place(AbstractWidget widget, int x, int y, int width, int group) {
        widget.setPosition(x, y);
        widget.setWidth(width);
        widget.setTabOrderGroup(group);
    }

    private static final class Tab extends Button.Plain {
        private final boolean section;
        private final BooleanSupplier selected;

        Tab(String key, boolean section, BooleanSupplier selected, OnPress press) {
            super(0, 0, 60, section ? 18 : 22, Component.translatable("tabs.veilmatics." + key), press, DEFAULT_NARRATION);
            this.section = section;
            this.selected = selected;
            setTabOrderGroup(section ? 1 : 0);
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g) {
            boolean on = selected.getAsBoolean();
            if (Minecraft.getInstance().options.highContrast().get()) {
                super.extractContents(g);
                if (on) g.fill(getX(), getBottom() - 2, getRight(), getBottom(), 0xffffff00);
                return;
            }
            SettingsDesk.tab(g, this, section, on);
        }
    }
}
