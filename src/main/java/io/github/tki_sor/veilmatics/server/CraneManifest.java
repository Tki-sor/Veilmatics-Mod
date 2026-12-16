package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/// Stock is counted in articles. Only the hook counts physical loads: a sealed
/// lot occupies one grip regardless of the loose-item setting on the bridge.
final class CraneManifest {
    private CraneManifest() {}

    static @Nullable Item article(ItemStack stack) {
        if (stack.isEmpty() || stack.is(ContentRegistry.SITE_CASE.get())) return null;
        if (!stack.is(ContentRegistry.PARCEL.get()))
            return stack.getComponentsPatch().isEmpty() ? stack.getItem() : null;
        var lot = ParcelItem.manifest(stack);
        return lot != null ? lot.material().value() : null;
    }

    /// A mixed case is never a shortage of one particular item. Only a
    /// direct, unfiltered terminal can dispatch one as an intact load.
    static @Nullable Item direct(ItemStack stack) {
        if (!stack.isEmpty() && SiteCaseItem.units(stack) > 0) return stack.getItem();
        return article(stack);
    }

    /// Called after checking article or direct.
    static int units(ItemStack stack) {
        if (stack.is(ContentRegistry.SITE_CASE.get())) return SiteCaseItem.units(stack);
        var lot = stack.get(ContentRegistry.PARCEL_LOT.get());
        return lot != null ? lot.count() : stack.getCount();
    }

    /// Taking a sample must neither unwrap the player's offhand parcel nor
    /// silently copy an invalid tag onto another machine.
    static @Nullable ItemStack sample(ItemStack held) {
        if (held.isEmpty()) return ItemStack.EMPTY;
        Item kind = article(held);
        if (kind == null) return null;
        return held.is(kind) ? held : new ItemStack(kind, units(held));
    }
}
