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
        if (stack.isEmpty()) return null;
        if (!stack.is(ContentRegistry.PARCEL.get()))
            return stack.getComponentsPatch().isEmpty() ? stack.getItem() : null;
        var lot = ParcelItem.manifest(stack);
        return lot != null ? lot.material().value() : null;
    }

    /// Only called on a stack already admitted by article.
    static int units(ItemStack stack) {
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
