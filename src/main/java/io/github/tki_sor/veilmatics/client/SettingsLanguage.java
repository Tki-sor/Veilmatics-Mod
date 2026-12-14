package io.github.tki_sor.veilmatics.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.screens.options.FontOptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.LanguageInfo;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** The language picker replaces only the body of the game tab. Selection is local until confirmed. */
final class SettingsLanguage extends Button.Plain {
    static final Component TITLE = Component.translatable("options.language.title");
    private static final Component SEARCH = Component.translatable("gui.language.search");
    private static final Component WARNING = Component.translatable("options.languageAccuracyWarning");
    private static final Identifier GLOBE = Identifier.withDefaultNamespace("icon/language");
    private final Minecraft mc = Minecraft.getInstance();
    private final OptionsScreen owner;
    private final HeaderAndFooterLayout layout;
    private final Runnable relayout;
    private final List<AbstractWidget> covered = new ArrayList<>();
    private final List<AbstractWidget> panel;
    private final Languages languages = new Languages();
    private final EditBox search;
    private final StringWidget warning;
    private final Button font, cancel, apply;
    private Component localName, caption;

    SettingsLanguage(OptionsScreen owner, HeaderAndFooterLayout layout, Runnable relayout) {
        super(0, 0, 150, 20, TITLE, b -> ((SettingsLanguage) b).open(), DEFAULT_NARRATION);
        this.owner = owner;
        this.layout = layout;
        this.relayout = relayout;
        search = new EditBox(mc.font, 0, 0, 200, 18, SEARCH) {
            @Override public boolean keyPressed(KeyEvent key) {
                if (key.isDown() || key.isConfirmation()) {
                    if (!languages.children().isEmpty()) {
                        owner.setFocused(languages);
                        languages.setFocused(languages.getSelected() != null ? languages.getSelected() : languages.children().getFirst());
                    }
                    return true;
                }
                return super.keyPressed(key);
            }
        };
        search.setResponder(value -> {
            // Vanilla hides the normal hint while focused. Leave room for the insertion cursor.
            search.setSuggestion(value.isEmpty() ? "  " + SEARCH.getString() : null);
            languages.filter(value);
        });
        warning = new StringWidget(WARNING, mc.font);
        font = Button.builder(Component.translatable("options.font"),
                b -> mc.gui.setScreen(new FontOptionsScreen(owner, mc.options))).build();
        cancel = new Command(CommonComponents.GUI_CANCEL, b -> close());
        apply = new Command(Component.translatable("tabs.veilmatics.language.apply"), b -> confirm());
        FrontierSkin.paint(apply, FrontierSkin::primary);
        panel = List.of(search, languages, warning, font, cancel, apply);
        for (var widget : panel) layout.addToContents(widget).setVisible(false);
    }

    boolean expanded() { return !covered.isEmpty(); }

    void refreshLabel() {
        var manager = mc.getLanguageManager();
        var info = manager.getLanguage(manager.getSelected());
        localName = info == null ? Component.literal(manager.getSelected()) : info.toComponent();
        caption = TITLE.copy().append(" · ").append(localName);
        setMessage(Component.translatable("options.language").append(" ").append(localName));
    }

    @Override protected void extractContents(GuiGraphicsExtractor g) {
        extractDefaultSprite(g);
        g.blitSprite(GuiPipeline.TEXTURED, GLOBE, getX() + 4, getY() + 2, 15, 15);
        int left = getX() + 22, right = getRight() - 5;
        Component text = mc.font.width(caption) <= right - left ? caption : localName;
        if (mc.font.width(text) <= right - left) {
            g.text(mc.font, text, left, getY() + 6, mc.options.highContrast().get() ? 0xffffffff : 0xfff7ebd1);
        } else {
            g.textRendererForWidget(this, GuiGraphicsExtractor.HoveredTextEffects.NONE)
                    .acceptScrollingWithDefaultCenter(text, left, right, getY(), getBottom());
        }
    }

    // A click normally restores focus to its source after the onPress callback.
    @Override public boolean shouldTakeFocusAfterInteraction() { return false; }

    private void open() {
        layout.visitWidgets(widget -> {
            if (widget.isVisible() && widget.getTabOrderGroup() > 0) {
                covered.add(widget);
                widget.setVisible(false);
            }
        });
        panel.forEach(w -> w.setVisible(true));
        relayout.run();
        search.setValue("");
        owner.setFocused(search);
    }

    void close() {
        owner.clearFocus();
        panel.forEach(w -> w.setVisible(false));
        languages.clearEntries();
        covered.forEach(w -> w.setVisible(true));
        covered.clear();
        relayout.run();
        owner.setFocused(this);
    }

    private void confirm() {
        var selected = languages.getSelected();
        if (selected == null) return;
        var manager = mc.getLanguageManager();
        boolean changed = !selected.code.equals(manager.getSelected());
        if (changed) {
            manager.setSelected(selected.code);
            mc.options.languageCode = selected.code;
            mc.options.save();
        }
        close();
        if (changed) mc.reloadResourcePacks();
    }

    void arrange(int left, int width, int body, int foot) {
        SettingsTabs.place(search, left, body, width, 1);
        int height = (foot - body - 50) / 18 * 18 + 4;
        languages.setTabOrderGroup(2);
        languages.updateSizeAndPosition(width, height, left, body + 24);
        int y = languages.getBottom() + 22;
        // Recompute the width after a locale, font or GUI scale change.
        warning.setMessage(mc.options.highContrast().get() ? WARNING : WARNING.copy().withColor(0xc7b9aa));
        warning.setMaxWidth(width, StringWidget.TextOverflow.SCROLLING);
        warning.setPosition(left + (width - warning.getWidth()) / 2, y - 15);
        int size = (width - 16) / 3;
        if (width < 330) size = Math.min(size, (width - 16 - 110) / 2);
        SettingsTabs.place(font, left, y, width - 2 * (size + 8), 3);
        SettingsTabs.place(cancel, left + width - 2 * size - 8, y, size, 4);
        SettingsTabs.place(apply, left + width - size, y, size, 5);
    }

    private static final class Command extends Button.Plain {
        Command(Component text, OnPress press) { super(0, 0, 90, 20, text, press, DEFAULT_NARRATION); }
        @Override public boolean shouldTakeFocusAfterInteraction() { return false; }
    }

    private final class Languages extends ObjectSelectionList<Languages.Row> {
        Languages() { super(Minecraft.getInstance(), 200, 90, 0, 18); }

        @Override public int getRowLeft() { return getX() + 2; }
        @Override public int getRowWidth() { return getWidth() - 14; }
        @Override protected int scrollBarX() { return getRight() - 6; }
        @Override public boolean shouldTakeFocusAfterInteraction() { return isVisible(); }

        void filter(String query) {
            String wanted = query.strip().toLowerCase(Locale.ROOT);
            String localeCode = wanted.replace('-', '_');
            var manager = mc.getLanguageManager();
            String keep = getSelected() == null ? manager.getSelected() : getSelected().code;
            setFocused(null);
            clearEntries();
            apply.active = false;
            setScrollAmount(0);
            manager.getLanguages().forEach((code, info) -> {
                if (!code.contains(localeCode) && !info.name().toLowerCase(Locale.ROOT).contains(wanted)
                        && !info.region().toLowerCase(Locale.ROOT).contains(wanted)) return;
                Row row = new Row(code, info);
                addEntry(row);
                if (code.equals(keep)) setSelected(row);
            });
            if (getSelected() != null) {
                if (owner.height < 315) {
                    // In the compact picker keep all six rows readable, including both ends.
                    int first = children().indexOf(getSelected()) - getHeight() / defaultEntryHeight / 2;
                    setScrollAmount(first * defaultEntryHeight);
                } else centerScrollOn(getSelected());
            } else if (children().size() == 1) setSelected(children().getFirst());
        }

        @Override public void setSelected(Row row) {
            super.setSelected(row);
            apply.active = row != null;
        }

        @Override public ComponentPath nextFocusPath(FocusNavigationEvent event) {
            if (!isActive()) return null;
            if (isFocused() && event instanceof FocusNavigationEvent.ArrowNavigation arrow
                    && nextEntry(arrow.direction()) == null) return null;
            return super.nextFocusPath(event);
        }

        @Override protected void extractListItems(GuiGraphicsExtractor g) {
            super.extractListItems(g);
            if (children().isEmpty()) {
                g.centeredText(mc.font, Component.translatable("tabs.veilmatics.language.empty"),
                        getX() + getWidth() / 2, getY() + getHeight() / 2 - 4, 0xfff7ebd1);
            }
        }

        @Override protected void extractSelection(GuiGraphicsExtractor g, Row row, int color) {
            if (mc.options.highContrast().get()) {
                super.extractSelection(g, row, color);
                return;
            }
            boolean selected = row == getSelected();
            g.fill(row.getX(), row.getY(), row.getX() + row.getWidth(), row.getY() + row.getHeight(), selected ? 0xff61412d : 0xff413832);
            if (selected) g.fill(row.getX(), row.getY(), row.getX() + 2, row.getY() + row.getHeight(), 0xffffad5e);
            if (selected && isFocused()) g.outline(row.getX(), row.getY(), row.getWidth(), row.getHeight(), 0xffffd499);
        }

        private final class Row extends ObjectSelectionList.Entry<Row> {
            private final String code;
            private final Component label;

            Row(String code, LanguageInfo info) {
                this.code = code;
                label = info.toComponent();
            }

            @Override public Component getNarration() { return Component.translatable("narrator.select", label); }

            @Override public void extractContent(GuiGraphicsExtractor g, boolean hovered) {
                g.centeredText(mc.font, label, getContentXMiddle(), getContentYMiddle() - 4, 0xffffffff);
            }

            @Override public boolean keyPressed(KeyEvent event) {
                if (!event.isSelection()) return false;
                setSelected(this);
                confirm();
                return true;
            }

            @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
                if (!event.isLeftMouse()) return false;
                if (doubleClick && this == getSelected()) confirm();
                else setSelected(this);
                return true;
            }
        }
    }
}
