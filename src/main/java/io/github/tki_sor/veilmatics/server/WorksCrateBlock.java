package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stats;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.event.BlockEntityTypeAddBlocksEvent;
import net.neoforged.neoforge.transfer.transaction.Transaction;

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

    /// The off-hand block is a finish sample, not the replacement inventory.
    /// Both casings use the *same* vanilla barrel entity. Move that instance
    /// across a single state change: no slot iteration, loot unpack or NBT clone.
    static InteractionResult refit(UseOnContext use, BlockState before, Player player) {
        if (use.getHand() != InteractionHand.MAIN_HAND || !accepts(player.getOffhandItem())) return InteractionResult.PASS;
        var sample = player.getOffhandItem();
        var desired = sample.is(Items.BARREL) ? Blocks.BARREL : ContentRegistry.WORKS_CRATE.get();
        if (before.is(desired) || !sample.isComponentsPatchEmpty()) return InteractionResult.FAIL;
        if (!(use.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        var pos = use.getClickedPos();
        if (player.level() != level || !player.isAlive() || player.isSpectator() || !player.mayBuild()
                || player.containerMenu != player.inventoryMenu || !player.getMainHandItem().is(ContentRegistry.POWER_PROBE.get())
                || !level.getServer().isSameThread() || level.captureBlockSnapshots || level.restoringBlockSnapshots
                || Transaction.getLifecycle() != Transaction.Lifecycle.NONE
                || !player.isWithinBlockInteractionRange(pos, 0.0) || !level.mayInteract(player, pos)
                || !player.mayUseItemAt(pos, use.getClickedFace(), use.getItemInHand())
                || !PowerCableBlock.activePosition(level, pos) || level.getBlockState(pos) != before)
            return InteractionResult.FAIL;
        var after = desired.defaultBlockState().setValue(FACING, before.getValue(FACING));
        if (before.getValue(OPEN) || !(level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel)
                || barrel.getClass() != BarrelBlockEntity.class || barrel.isRemoved() || barrel.getBlockState() != before
                || barrel.getType() != BlockEntityTypes.BARREL || !barrel.getType().isValid(after)
                || barrel.getLootTable() != null || barrel.isLocked() || !barrel.getEntitiesWithContainerOpen().isEmpty()) {
            player.sendOverlayMessage(Component.translatable("status.veilmatics.works_crate.busy"));
            return InteractionResult.FAIL;
        }
        // Never teach a normal /setblock or placement to inherit a barrel.
        // Suppress pre-removal ejection only here, then reattach the original
        // owner before notifying clients and adjacent readers of the new shell.
        if (!level.setBlock(pos, after, Block.UPDATE_SKIP_ALL_SIDEEFFECTS)) return InteractionResult.FAIL;
        barrel.setBlockState(after);
        level.setBlockEntity(barrel);
        barrel.setChanged();
        level.sendBlockUpdated(pos, before, after, Block.UPDATE_ALL);
        level.updateNeighborsAt(pos, before.getBlock());
        level.playSound(null, pos, SoundEvents.BARREL_CLOSE, SoundSource.BLOCKS, .48F, 1.15F);
        return InteractionResult.SUCCESS;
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
