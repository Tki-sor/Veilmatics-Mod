package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.CamScore;
import java.util.Optional;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/// Portable, inert copy of two cam banks. No block reference, phase, inventory,
/// permissions or redstone state travels with the paper. The creative sample is
/// the stock alternating pattern, also used when reading an unmarked strip.
public final class PunchedStripItem extends Item {
    public record Impression(CamScore score) implements TooltipComponent {}

    public PunchedStripItem(Properties properties) {
        super(properties);
    }

    static ItemStack punch(CamScore score) {
        var strip = new ItemStack(ContentRegistry.PUNCHED_STRIP.get());
        if (!score.equals(CamScore.SHUTTLE)) strip.set(ContentRegistry.CAM_PATTERN.get(), score);
        return strip;
    }

    public static CamScore read(ItemStack strip) {
        return strip.getOrDefault(ContentRegistry.CAM_PATTERN.get(), CamScore.SHUTTLE);
    }

    @Override public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
        return Optional.of(new Impression(read(stack)));
    }
}
