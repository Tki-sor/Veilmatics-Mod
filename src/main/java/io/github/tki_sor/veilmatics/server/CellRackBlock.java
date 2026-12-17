package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.PhaseWheel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// An open four-way battery shelf. Cells are actual items held captive,
/// not a pooled capacity copied onto every member of the bank.
public final class CellRackBlock extends Block implements EntityBlock, PowerProbeItem.LocalReadout {
    public static boolean hardware(BlockState state) {
        var part = state.getBlock();
        return part instanceof CellRackBlock || part instanceof MoonCarouselBlock || part instanceof CellDockBlock;
    }

    /// Adjacent terminals never swap cells without a rack between them.
    public static boolean joint(BlockState a, BlockState b) {
        return a.getBlock() instanceof CellRackBlock && hardware(b) || b.getBlock() instanceof CellRackBlock && hardware(a);
    }

    public static final int REACH = CellRackBus.REACH;
    private static final String STATUS = "status.veilmatics.cell_rack.";
    private static final VoxelShape SHAPE = Shapes.or(box(0, 0, 0, 16, 5, 16),
            box(1.5, 5, 1.5, 14.5, 13, 14.5), box(6, 13, 6, 10, 15.5, 10));

    public CellRackBlock(BlockBehaviour.Properties properties) { super(properties); }
    @Override public Shelf newBlockEntity(BlockPos pos, BlockState state) { return new Shelf(pos, state); }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return level.getBlockEntity(pos) instanceof Shelf shelf ? PhaseWheel.signal(shelf.seats()) : 0;
    }

    public static final class Shelf extends BlockEntity {
        final CellRackBus.Contact contact;
        private long moved = -1;
        private int previous;

        public Shelf(BlockPos pos, BlockState state) {
            super(ContentRegistry.CELL_SHELF.get(), pos, state);
            contact = new CellRackBus.Contact(pos);
        }

        public int seats() { return contact.seats; }
        public int previous() { return previous; }
        public long moved() { return moved; }

        @Override public void onLoad() {
            super.onLoad();
            if (level instanceof ServerLevel world) CellRackBus.connect(world, contact);
        }

        @Override public void onChunkUnloaded() {
            if (level instanceof ServerLevel world) CellRackBus.disconnect(world, contact);
            super.onChunkUnloaded();
        }

        @Override public void setRemoved() {
            if (level instanceof ServerLevel world) CellRackBus.disconnect(world, contact);
            super.setRemoved();
        }

        boolean canExchange(ServerLevel world, boolean charging) {
            return !isRemoved() && ComparatorOutput.canNotify(world, worldPosition)
                    && (charging || !world.hasNeighborSignal(worldPosition));
        }

        void move(ServerLevel world, int next) {
            previous = contact.seats;
            contact.seats = next;
            moved = world.getGameTime();
            CellRackBus.changed(world);
        }

        void publish(ServerLevel world) {
            if (isRemoved()) return;
            var state = getBlockState();
            world.blockEntityChanged(worldPosition);
            world.sendBlockUpdated(worldPosition, state, state, UPDATE_CLIENTS);
            ComparatorOutput.update(world, worldPosition, state.getBlock());
        }

        @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
            if (level instanceof ServerLevel world) {
                int old = seats();
                move(world, 0);
                for (int i = 0; i < PhaseWheel.SEATS; i++) {
                    if (PhaseWheel.occupied(old, i)) Block.popResource(world, pos,
                            MoonCarouselBlock.cartridge(PhaseWheel.full(old, i)));
                }
            }
            super.preRemoveSideEffects(pos, state);
        }

        @Override protected void saveAdditional(ValueOutput output) {
            super.saveAdditional(output);
            output.putInt("seats", seats());
        }

        @Override protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            contact.seats = PhaseWheel.sanitize(input.getIntOr("seats", 0));
            previous = PhaseWheel.sanitize(input.getIntOr("before", seats()));
            moved = input.getLongOr("stroke", -1);
        }

        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this);
        }

        @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
            var data = new CompoundTag();
            data.putInt("seats", seats());
            if (level != null && PhaseWheel.moving(moved, level.getGameTime())) {
                data.putInt("before", previous);
                data.putLong("stroke", moved);
            }
            return data;
        }
    }

    /// Top view: northwest, northeast, southeast, southwest.
    private static int slot(BlockHitResult hit) {
        var pos = net.minecraft.world.phys.Vec3.atCenterOf(hit.getBlockPos());
        boolean right = hit.getLocation().x >= pos.x;
        return hit.getLocation().z >= pos.z ? right ? 2 : 3 : right ? 1 : 0;
    }

    static boolean mount(ServerLevel level, BlockPos pos, int start, ItemStack stock, @Nullable Player player) {
        if (stock.isEmpty() || !PowerCableBlock.activePosition(level, pos)
                || !(level.getBlockEntity(pos) instanceof Shelf shelf) || !shelf.canExchange(level, true)) return false;
        boolean full = ItemStack.isSameItemSameComponents(stock, MoonCarouselBlock.cartridge(true));
        if (!full && !ItemStack.isSameItemSameComponents(stock, MoonCarouselBlock.cartridge(false))) return false;
        int next = PhaseWheel.place(shelf.seats(), start, full);
        if (next == shelf.seats()) return false;
        if (player == null) stock.shrink(1);
        else stock.consume(1, player);
        shelf.move(level, next);
        shelf.publish(level);
        level.playSound(null, pos, SoundEvents.COPPER_BULB_TURN_ON, SoundSource.BLOCKS, .48f, 1.18f);
        return true;
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(ContentRegistry.MOON_CELL.get()) && !stack.is(ContentRegistry.CHARGED_MOON_CELL.get()))
            return stack.getItem() instanceof BlockItem ? InteractionResult.PASS : InteractionResult.TRY_WITH_EMPTY_HAND;
        if (!(level instanceof ServerLevel world)) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer viewer) || !MachinePorts.permitted(viewer, world, pos)) return InteractionResult.FAIL;
        if (!mount(world, pos, slot(hit), player.getItemInHand(hand), viewer)) {
            boolean plain = ItemStack.isSameItemSameComponents(stack,
                    MoonCarouselBlock.cartridge(stack.is(ContentRegistry.CHARGED_MOON_CELL.get())));
            viewer.sendOverlayMessage(plain ? readStatus(world, pos, state)
                    : Component.translatable("status.veilmatics.moon_carousel.named"));
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                        Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel world)) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer viewer) || !MachinePorts.permitted(viewer, world, pos)
                || !PowerCableBlock.activePosition(world, pos)
                || !(world.getBlockEntity(pos) instanceof Shelf shelf) || !shelf.canExchange(world, true))
            return InteractionResult.FAIL;
        int seat = PhaseWheel.select(shelf.seats(), slot(hit));
        if (seat < 0) viewer.sendOverlayMessage(readStatus(world, pos, state));
        else {
            viewer.setItemInHand(InteractionHand.MAIN_HAND, MoonCarouselBlock.cartridge(PhaseWheel.full(shelf.seats(), seat)));
            shelf.move(world, PhaseWheel.raise(shelf.seats(), seat));
            shelf.publish(world);
            world.playSound(null, pos, SoundEvents.COPPER_BULB_TURN_OFF, SoundSource.BLOCKS, .45f, 1.08f);
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(level.getBlockEntity(pos) instanceof Shelf shelf)) return Component.translatable(STATUS + "empty");
        int cells = PhaseWheel.cells(shelf.seats());
        if (cells == 0) return Component.translatable(STATUS + "empty");
        return Component.translatable(STATUS + (shelf.canExchange(level, false) ? "ready" : "held"),
                PhaseWheel.charged(shelf.seats()), cells);
    }
}
