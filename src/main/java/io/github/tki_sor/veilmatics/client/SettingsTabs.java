package io.github.tki_sor.veilmatics.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Renderable;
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
    private static final List<String> GAME_LINKS = List.of(
            "options.online", "options.chat",
            "options.language", "options.resourcepack",
            "options.skinCustomisation", "options.credits_and_attribution");
    private static final Component FOV = Component.translatable("options.fov");

    public interface Host {
        SettingsTabs veilmatics$tabs();
        default boolean veilmatics$hasTabs() { return veilmatics$tabs() != null; }
    }

    /// Scoped to a single visit to settings. No saved screens or control callbacks.
    public interface Root extends Host {
        Map<Class<?>, SettingsList.Anchor> veilmatics$positions();
    }

    public interface Page extends Host {
        void veilmatics$attach(OptionsScreen root, int index);
    }

    private final OptionsScreen root;
    private final int active;
    private final Tab[] main = new Tab[MAIN.length];
    private final Tab[] video = new Tab[VIDEO.length];
    private SettingsDesk desk;
    private SettingsLanguage language;
    private SettingsList current;
    private long arrival;
    private boolean drawer;
    private int slide;

    public void remember(Screen screen) {
        if (current != null) ((Root) root).veilmatics$positions().put(screen.getClass(), current.anchor());
    }

    public static void switching(Screen before, Screen after) {
        if (before instanceof Host host && host.veilmatics$hasTabs()) host.veilmatics$tabs().remember(before);
        if (after instanceof Host host && host.veilmatics$hasTabs()) host.veilmatics$tabs().arrive();
    }

    private void arrive() {
        arrival = System.nanoTime();
    }

    /// Captured once per frame, never interpolated into the logical hot zones.
    public static int offset(Screen owner, Renderable part) {
        if (!(owner instanceof Host host) || !(part instanceof AbstractWidget widget)
                || part instanceof Tab || part instanceof StringWidget
                || CommonComponents.GUI_DONE.equals(widget.getMessage())) return 0;
        var page = host.veilmatics$tabs();
        return page == null ? 0 : page.slide;
    }


    public SettingsTabs(HeaderAndFooterLayout layout, OptionsScreen root, int active, Consumer<Screen> go) {
        this(layout, root, active, null, go);
    }

    private SettingsTabs(HeaderAndFooterLayout layout, OptionsScreen root, int active, Screen parent, Consumer<Screen> go) {
        this.root = root;
        this.active = active;
        arrive();
        int back = parent instanceof Host host ? host.veilmatics$tabs().active : -1;
        for (int i = 0; i < MAIN.length; i++) {
            int index = i;
            main[i] = layout.addToHeader(new Tab(MAIN[i], false, () -> active == index, button -> {
                cancelLanguage();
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

    public Button language(HeaderAndFooterLayout layout) {
        language = new SettingsLanguage(root, layout, () -> arrange(root, layout, null));
        return language;
    }

    public boolean cancelLanguage() {
        if (language == null || !language.expanded()) return false;
        language.close();
        return true;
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
        Minecraft mc = Minecraft.getInstance();
        Screen back = root.getLastScreen();
        if (index == 0) {
            var game = new OptionsScreen(back, mc.options);
            ((Root) game).veilmatics$positions().putAll(((Root) root).veilmatics$positions());
            return game;
        }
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
                    () -> list.section() == index, button -> {
                        if (index != list.section()) arrive();
                        list.seek(index);
                    }));
        }
    }

    public static boolean background(Screen screen, GuiGraphicsExtractor g) {
        if (!(screen instanceof Host host) || !host.veilmatics$hasTabs()) return false;
        SettingsTabs tabs = host.veilmatics$tabs();
        if (tabs.desk == null) return false;
        tabs.slide = MenuTravel.nudge(System.nanoTime() - tabs.arrival,
                WorkshopMotion.reduced() || !FrontierSkin.controls());
        tabs.desk.paint(g, screen, tabs.active, tabs.title(screen));
        return true;
    }

    private Component title(Screen screen) {
        if (language != null && language.expanded()) return SettingsLanguage.TITLE;
        return screen instanceof OptionsScreen ? Component.translatable("tabs.veilmatics.game_title") : screen.getTitle();
    }

    /** Recalculate on resize, GUI scale changes and video restart warnings. */
    public void arrange(Screen screen, HeaderAndFooterLayout layout, SettingsList list) {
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

        if (language != null) {
            if (drawer != language.expanded()) {
                drawer = language.expanded();
                arrive();
            }
            if (drawer) {
                language.arrange(left, width, body, foot);
                return;
            }
            language.refreshLabel();
        }
        int done;
        if (list == null) {
            done = game(widgets, left, width, body, foot, step + 3, stride, compact ? 10 : 18);
        } else {
            var bookmark = current == list ? list.anchor()
                    : ((Root) root).veilmatics$positions().get(screen.getClass());
            done = list.arrange(left, width, rim, body, foot, step, stride, active);
            current = list;
            if (bookmark != null) list.restore(bookmark);
        }
        for (var widget : widgets) {
            if (widget.getMessage().equals(CommonComponents.GUI_DONE)) {
                int size = active == 4 ? column : Math.min(column, 112);
                place(widget, left + width - size, done, size, 10);
            } else if (screen instanceof AccessibilityOptionsScreen && key(widget).equals("options.accessibility.link")) {
                widget.setVisible(false);
            }
        }
    }

    /** Keep the vanilla actions and give each link its visual position in the Tab order. */
    private static int game(List<AbstractWidget> widgets, int left, int width, int body, int foot,
                            int step, int stride, int gap) {
        int links = body + step + gap;
        int done = Math.min(foot, links + GAME_LINKS.size() / 2 * step + gap);
        for (var widget : widgets) {
            if (widget instanceof AbstractSliderButton && widget.getMessage().getContents() instanceof TranslatableContents t
                    && t.getArgs().length > 0 && FOV.equals(t.getArgs()[0])) {
                place(widget, left, body, width, 1);
                continue;
            }
            String key = key(widget);
            switch (key) {
                case "options.controls", "options.accessibility", "options.video", "options.sounds" ->
                        widget.setVisible(false); // Already in the tab bar.
                case "options.telemetry" -> {
                    if (widget.active) place(widget, left, done, width - stride, 9);
                    else widget.setVisible(false);
                }
                default -> {
                    int i = GAME_LINKS.indexOf(key);
                    if (i >= 0) place(widget, left + (i % 2) * stride, links + i / 2 * step, width - stride, 2 + i);
                }
            }
        }
        return done;
    }

    private static String key(AbstractWidget widget) {
        return widget.getMessage().getContents() instanceof TranslatableContents t ? t.getKey() : "";
    }

    static void place(AbstractWidget widget, int x, int y, int width, int group) {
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
