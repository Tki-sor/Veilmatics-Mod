package io.github.tki_sor.veilmatics.server;

import java.util.function.Supplier;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/// Only simple Veilmatics kits take their compass from the workshop. The
/// original use packet still carries the exact hit and invokes BlockItem.place,
/// including item costs, reach, hooks, replacement and survival checks.
public final class WorkshopBlockItem extends BlockItem {
    private WorkshopBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.isSecondaryUseActive()) {
            var fitted = RailSleeper.fit(context);
            if (fitted != null) return fitted;
        }
        return super.useOn(context);
    }

    @Override
    public BlockPlaceContext updatePlacementContext(BlockPlaceContext context) {
        Direction bearing = WorkshopReach.bearing(context.getPlayer());
        if (bearing == null || bearing == context.getHorizontalDirection()) return context;
        return new BlockPlaceContext(context) {
            // A preview on a planned (not yet built) support is deliberately
            // non-replaceable, even though the live level still contains air.
            { replaceClicked = context.replacingClickedOnBlock(); }

            @Override
            public Direction getHorizontalDirection() {
                return bearing;
            }

            @Override
            public float getRotation() {
                return bearing.toYRot();
            }
        };
    }

    /// Keep NeoForge's id and description-key handling. Belts register a
    /// dedicated item and take their outlet from the belt manifest instead.
    public static final class Items extends DeferredRegister.Items {
        public Items(String namespace) {
            super(namespace);
        }

        @Override
        public DeferredItem<BlockItem> registerSimpleBlockItem(String name, Supplier<? extends Block> block,
                                                               Supplier<Item.Properties> properties) {
            return registerItem(name, p -> new WorkshopBlockItem(block.get(), p),
                    () -> properties.get().useBlockDescriptionPrefix());
        }
    }
}
