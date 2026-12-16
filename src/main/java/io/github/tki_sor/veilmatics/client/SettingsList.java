package io.github.tki_sor.veilmatics.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.screens.options.AccessibilityOptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import org.jspecify.annotations.Nullable;
import net.minecraft.network.chat.Component;

/** Position the original option widgets relative to the workbench instead of screen.width / 2. */
public final class SettingsList extends OptionsList {
    private final List<Integer> sections = new ArrayList<>();
    private final boolean accessibility;
    private int left, rowWidth = super.getRowWidth(), stride;
    private int lastSection;
    private int pitch = 1;

    /// Position in rows rather than pixels, so GUI scale changes keep the same
    /// option near the top. At the last stop the bottom edge takes precedence.
    public record Anchor(double rows, boolean bottom, int section) {}

    Anchor anchor() {
        return new Anchor(scrollAmount() / pitch, maxScrollAmount() > 0 && scrollAmount() >= maxScrollAmount() - .5,
                sections.isEmpty() ? -1 : section());
    }

    void restore(Anchor anchor) {
        setScrollAmount(anchor.bottom ? maxScrollAmount() : anchor.rows * pitch);
        if (anchor.section >= 0 && anchor.section < sections.size()) {
            lastSection = anchor.section;
            lastScroll = scrollAmount();
        }
    }

    private double lastScroll = -1;

    public SettingsList(Minecraft minecraft, int width, OptionsSubScreen screen) {
        super(minecraft, width, screen);
        accessibility = screen instanceof AccessibilityOptionsScreen;
        setTabOrderGroup(2);
    }

    @Override
    public void addSmall(OptionInstance<?>... entries) {
        if (accessibility) {
            var options = minecraft.options;
            entries = Arrays.stream(entries)
                    .filter(option -> option != options.bobView() && option != options.darkMojangStudiosBackground()
                            && option != options.hideSplashTexts() && option != options.narratorHotkey()
                            && option != options.narrator() && option != options.highContrast()
                            && option != options.hideLightningFlash() && option != options.highContrastBlockOutline())
                    .toArray(OptionInstance<?>[]::new);
        }
        super.addSmall(entries);
    }

    @Override
    public void addSmall(AbstractWidget first, OptionInstance<?> option, @Nullable AbstractWidget second) {
        // Narration is kept on Sound. Vanilla adds its Accessibility row through this overload.
        if (accessibility && option == minecraft.options.narrator()) return;
        super.addSmall(first, option, second);
    }

    @Override
    public void addHeader(Component text) {
        sections.add(children().size());
        super.addHeader(minecraft.options.highContrast().get() ? text : text.plainCopy().withColor(0xf2bd82));
    }

    boolean hasSections(int count) { return sections.size() == count; }

    void seek(int index) {
        setScrollAmount(getRowTop(sections.get(index)) - getRowTop(0));
        // Short final sections can be fully visible even at the preceding stop.
        lastSection = index;
        lastScroll = scrollAmount();
    }

    int section() {
        if (lastScroll == scrollAmount()) return lastSection;
        if (scrollAmount() <= 0) return 0;
        if (scrollAmount() + 1 >= maxScrollAmount()) return sections.size() - 1;
        for (int i = sections.size() - 1; i > 0; i--) {
            if (getRowTop(sections.get(i)) <= getY() + 6) return i;
        }
        return 0;
    }

    int arrange(int left, int width, int rim, int body, int foot, int step, int stride, int page) {
        int margin = step > 26 ? 18 : 8;
        int room = Math.max(step, foot - body - margin);
        int count = children().size();
        // Keep every video stop, including the clamped last one, on a whole row.
        // Leave a gap after the mixer or mouse/key links when the full list fits.
        int split = page == 2 ? count - 5 : page == 3 && count > 3 ? 0 : -1;
        if (count > 6) step = Math.min(step, 28);
        if (split >= 0) step = Math.clamp((room + 19) / (count + 1), 24, step);
        int gap = count * step + step - 19 <= room ? step - 19 : 0;

        this.pitch = step;
        this.left = left;
        this.stride = stride;
        for (int i = 0; i < count; i++) {
            AbstractEntry entry = children().get(i);
            entry.setHeight(step + (i == split ? gap : 0));
            if (entry instanceof Entry) {
                for (var child : entry.children()) {
                    if (child instanceof AbstractWidget widget) {
                        boolean wide = widget.getWidth() == rowWidth || widget.getWidth() == super.getRowWidth();
                        widget.setWidth(wide ? width : width - stride);
                    }
                }
            }
        }
        rowWidth = width;
        int height = contentHeight();
        if (height > room + 4) height = room / step * step + 4;
        updateSizeAndPosition(rim, height, 0, body - 4);
        return Math.min(foot, getBottom() + margin);
    }

    @Override public int getRowLeft() { return left; }
    @Override public int getRowWidth() { return rowWidth; }
    @Override protected int scrollBarX() { return getRowRight() + 5; }

    @Override
    protected void extractItem(GuiGraphicsExtractor g, AbstractEntry entry) {
        if (!(entry instanceof Entry || entry instanceof HeaderEntry)) {
            super.extractItem(g, entry);
            return;
        }
        int x = getRowLeft();
        for (var child : entry.children()) {
            if (!(child instanceof AbstractWidget widget)) continue;
            int y = entry.getContentY();
            if (entry instanceof HeaderEntry) y += (entry.getHeight() - 20) / 2;
            widget.setPosition(x, y);
            widget.extractRenderState(g);
            x += stride;
        }
    }
}
