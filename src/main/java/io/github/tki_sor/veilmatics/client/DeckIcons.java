package io.github.tki_sor.veilmatics.client;

import java.util.LinkedHashMap;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/// Cache only default, single-item silhouettes in FIXED orientation. A renderer
/// owns its cache so reloads replace baked models and bounds together.
final class DeckIcons {
    private final ItemModelResolver models;
    private final LinkedHashMap<Item, ItemStackRenderState> still = new LinkedHashMap<>(32, .75F, true);

    DeckIcons(ItemModelResolver models) { this.models = models; }

    @Nullable ItemStackRenderState icon(@Nullable Item item, Level world) {
        if (item == null) return null;
        var cached = still.get(item);
        if (cached != null) return cached;
        return resolve(new ItemStack(item), world, true);
    }

    /// A stack can select different geometry by count or by component.
    /// Never let that geometry become the public model of this item.
    @Nullable ItemStackRenderState parcel(ItemStack stack, Level world) {
        if (stack.isEmpty()) return null;
        boolean plain = stack.getCount() == 1 && stack.getComponentsPatch().isEmpty();
        if (plain) {
            var cached = still.get(stack.getItem());
            if (cached != null) return cached;
        }
        return resolve(stack, world, plain);
    }

    private @Nullable ItemStackRenderState resolve(ItemStack stack, Level world, boolean plain) {
        var resolved = new ItemStackRenderState();
        models.updateForTopItem(resolved, stack, ItemDisplayContext.FIXED, world, null, 0);
        if (resolved.isEmpty()) return null;
        if (plain && !resolved.isAnimated()) {
            if (still.size() == 256) still.pollFirstEntry();
            still.put(stack.getItem(), resolved);
        }
        return resolved;
    }
}
