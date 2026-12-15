package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.client.Fieldbook;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import mezz.jei.api.gui.builder.IClickableIngredientFactory;
import mezz.jei.api.gui.handlers.IGlobalGuiHandler;
import mezz.jei.api.runtime.IClickableIngredient;
import mezz.jei.api.runtime.IJeiKeyMappings;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;

/// Forward only the icon under the pointer. JEI owns keybindings, bookmarks and history;
/// left clicks on the same diagram still follow the fieldbook's own links.
final class FieldbookLookup implements IGlobalGuiHandler {
    @Override
    public Collection<Rect2i> getGuiExtraAreas() {
        var symbol = Fieldbook.symbol();
        return symbol == null ? List.of() : List.of(symbol.bounds());
    }

    @Override
    public Optional<? extends IClickableIngredient<?>> getClickableIngredientUnderMouse(
            IClickableIngredientFactory factory, double mouseX, double mouseY) {
        var symbol = Fieldbook.symbol();
        if (symbol == null || !symbol.contains(mouseX, mouseY)) return Optional.empty();
        return factory.createBuilder(symbol.stack()).buildWithArea(symbol.bounds());
    }

    static Component keys(IJeiKeyMappings keys) {
        var recipe = keys.getShowRecipe();
        var uses = keys.getShowUses();
        if (recipe.isUnbound() || uses.isUnbound()) return null;
        return MachineRecipe.text("lookup", recipe.getTranslatedKeyMessage(), uses.getTranslatedKeyMessage());
    }
}
