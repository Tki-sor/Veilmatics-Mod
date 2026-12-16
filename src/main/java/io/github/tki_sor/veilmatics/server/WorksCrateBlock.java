package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.event.BlockEntityTypeAddBlocksEvent;

/// Same 27-slot barrel, lid, lock, loot and comparator as the wooden version.
/// The shell is part of the placed block, not a client overlay or an extra
/// inventory. No shadow contents, tickers or inventory sync packets.
public final class WorksCrateBlock extends BarrelBlock {
    public WorksCrateBlock(Properties properties) { super(properties); }

    public static void registerBarrel(BlockEntityTypeAddBlocksEvent event) {
        event.modify(BlockEntityTypes.BARREL, ContentRegistry.WORKS_CRATE.get());
    }

    /// Storage surface for machines which use generic containers. Barrel-only
    /// mechanics (facing, loot tables, furnace reserve) keep the strict check.
    public static boolean dock(BlockState state) {
        // Subclasses include closed process stations, not open storage.
        return accepts(state) || state.getBlock().getClass() == TransferTrayBlock.class
                || state.getBlock() instanceof WeighPanBlock;
    }

    /// Keep automation's narrow whitelist. Other BarrelBlock subclasses can
    /// have their own rules, including protected slots and custom extraction.
    public static boolean accepts(BlockState state) {
        return state.is(Blocks.BARREL) || state.getBlock() instanceof WorksCrateBlock;
    }

    public static boolean accepts(ItemStack stack) {
        return stack.is(Items.BARREL) || stack.is(ContentRegistry.WORKS_CRATE_ITEM.get());
    }

    /// The vanilla container's fallback title is always "Barrel". Only replace
    /// that caption; let the original provider enforce its lock and loot rules.
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level instanceof ServerLevel server)
                || !(server.getBlockEntity(pos) instanceof BarrelBlockEntity barrel) || barrel.hasCustomName()) {
            return super.useWithoutItem(state, level, pos, player, hit);
        }
        player.openMenu(new SimpleMenuProvider(barrel::createMenu, getName()));
        player.awardStat(Stats.OPEN_BARREL);
        PiglinAi.angerNearbyPiglins(server, player, true);
        return InteractionResult.SUCCESS;
    }
}
