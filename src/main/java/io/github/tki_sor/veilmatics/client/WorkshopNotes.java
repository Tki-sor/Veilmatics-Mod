package io.github.tki_sor.veilmatics.client;

import java.util.List;
import java.util.regex.Pattern;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

/// The same short, single-colour lines go into Jade and our own item notes.
/// Never reformat native components, lore or a line owned by another mod.
final class WorkshopNotes {
    private static final Pattern UNIT_GAP = Pattern.compile("(?<=\\d) (?=(?:m?B|[kMGTP]?[JAVW]|s)(?![A-Za-z]))");

    private WorkshopNotes() {}

    static String keepUnits(String note) {
        // Hint to both ICU and vanilla line breakers; render a normal space
        // afterwards so a font pack need not include a non-breaking glyph.
        return UNIT_GAP.matcher(note).replaceAll("\u00a0");
    }

    static List<Component> lines(Font font, Component note, int color, int width) {
        if (font.width(note) <= width) return List.of(note.copy().withColor(color));
        var words = Component.literal(keepUnits(note.getString()));
        return font.getSplitter().splitLines(words, width, Style.EMPTY).stream()
                .<Component>map(line -> Component.literal(line.getString(Integer.MAX_VALUE)
                        .replace('\u00a0', ' ')).withColor(color))
                .toList();
    }
}
