package io.github.tki_sor.veilmatics.client;

import java.util.LinkedHashMap;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/// Only the public, default item silhouette in FIXED orientation. A renderer
/// owns its cache so reloads replace baked models and bounds together.
final class DeckIcons {
    private final ItemModelResolver models;
    private final LinkedHashMap<Item, ItemStackRenderState> still = new LinkedHashMap<>(32, .75F, true);

    DeckIcons(ItemModelResolver models) { this.models = models; }

    @Nullable ItemStackRenderState icon(@Nullable Item item, Level world) {
        if (item == null) return null;
        var cached = still.get(item);
        if (cached != null) return cached;
        var resolved = new ItemStackRenderState();
        models.updateForTopItem(resolved, new ItemStack(item), ItemDisplayContext.FIXED, world, null, 0);
        if (resolved.isEmpty()) return null;
        if (!resolved.isAnimated()) {
            if (still.size() == 256) still.pollFirstEntry();
            still.put(item, resolved);
        }
        return resolved;
    }
}
