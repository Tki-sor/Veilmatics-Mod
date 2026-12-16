package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.BandingEntity;
import io.github.tki_sor.veilmatics.server.ParcelItem;
import java.util.LinkedHashMap;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/// Defaults and the bander's exact, immutable lot descriptions have separate
/// keys. A renderer owns its cache so reloads replace models and bounds together.
final class DeckIcons {
    private final ItemModelResolver models;
    private final LinkedHashMap<Object, ItemStackRenderState> still = new LinkedHashMap<>(32, .75F, true);

    DeckIcons(ItemModelResolver models) { this.models = models; }

    @Nullable ItemStackRenderState icon(@Nullable Item item, Level world) {
        if (item == null) return null;
        var cached = still.get(item);
        if (cached != null) return cached;
        return resolve(new ItemStack(item), world, item);
    }

    /// Only the machine's own material and exact count may recreate this seal.
    @Nullable ItemStackRenderState bed(BandingEntity.Load load, Level world) {
        if (!load.wrapped()) return icon(load.pallet(), world);
        var cached = still.get(load);
        if (cached != null) return cached;
        var stack = ParcelItem.seal(new ItemStack(load.material(), load.quantity()));
        return stack.isEmpty() ? null : resolve(stack, world, load);
    }

    /// A stack can select different geometry by count or by component.
    /// Never let that geometry become the public model of this item.
    @Nullable ItemStackRenderState parcel(ItemStack stack, Level world) {
        if (stack.isEmpty()) return null;
        boolean plain = stack.getCount() == 1 && stack.isComponentsPatchEmpty();
        if (plain) {
            var cached = still.get(stack.getItem());
            if (cached != null) return cached;
        }
        return resolve(stack, world, plain ? stack.getItem() : null);
    }

    private @Nullable ItemStackRenderState resolve(ItemStack stack, Level world, @Nullable Object key) {
        var resolved = key == null ? new ItemStackRenderState() : new DeckCutout();
        models.updateForTopItem(resolved, stack, ItemDisplayContext.FIXED, world, null, 0);
        if (resolved.isEmpty()) return null;
        if (key != null && !resolved.isAnimated()) {
            if (resolved instanceof DeckCutout icon) icon.fit();
            if (still.size() == 256) still.pollFirstEntry();
            still.put(key, resolved);
        }
        return resolved;
    }
}
