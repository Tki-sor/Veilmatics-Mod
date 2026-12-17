package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.PhaseWheel;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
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
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A captive carrier, not a container. The glass of a cartridge never leaves
/// its shoe during charging or discharge. It cannot be extracted a second
/// time by a hopper, capability probe or a neighbouring machine.
public final class MoonCarouselBlock extends Block implements EntityBlock, PowerProbeItem.LocalReadout {
    private static final String STATUS = "status.veilmatics.moon_carousel.";
    public static final BooleanProperty HOLD = BlockStateProperties.POWERED;
    private static final VoxelShape SHAPE = Shapes.or(box(1,0,1,15,7,15),
            box(.5,7,2.5,15.5,13,13.5), box(2.5,7,.5,13.5,13,15.5), box(6,13,6,10,15,10));

    public MoonCarouselBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(HOLD, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HOLD);
    }

    @Override public Rotor newBlockEntity(BlockPos pos, BlockState state) { return new Rotor(pos, state); }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return level.getBlockEntity(pos) instanceof Rotor rotor ? PhaseWheel.signal(rotor.seats) : 0;
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!old.is(this)) latch(level, pos, state);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block changed,
                                             @Nullable Orientation orientation, boolean moved) {
        latch(level, pos, state);
    }

    private void latch(Level level, BlockPos pos, BlockState state) {
        if (!(level instanceof ServerLevel server) || !server.isAreaLoaded(pos, 1)) return;
        boolean hold = server.hasNeighborSignal(pos);
        if (state.getValue(HOLD) != hold && server.getBlockState(pos) == state)
            server.setBlock(pos, state.setValue(HOLD, hold), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
    }

    public static final class Rotor extends BlockEntity {
        private int seats;
        private final CellRackBus.Tap tap = new CellRackBus.Tap();
        private long last = -1;

        public Rotor(BlockPos pos, BlockState state) {
            super(ContentRegistry.MOON_ROTOR.get(), pos, state);
        }

        public int seats() { return seats; }

        public float progress(long now, float fraction) {
            return PhaseWheel.moving(last, now)
                    ? Math.clamp((now - last + fraction) / PhaseWheel.RATCHET_TICKS, 0f, 1f) : 1f;
        }

        private void change(ServerLevel level, int next, boolean step) {
            change(level, next, step, PhaseWheel.charged(next) > PhaseWheel.charged(seats));
        }

        private void change(ServerLevel level, int next, boolean step, boolean filling) {
            seats = next;
            last = step ? level.getGameTime() : -1;
            setChanged();
            var state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, UPDATE_CLIENTS);
            level.playSound(null, worldPosition,
                    step && filling ? SoundEvents.AMETHYST_BLOCK_CHIME : SoundEvents.COPPER_BULB_TURN_OFF,
                    SoundSource.BLOCKS, step ? .29f : .46f, filling ? 1.28f : .88f);
        }

        @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
            if (level instanceof ServerLevel server) {
                int old = seats;
                seats = 0;
                for (int i = 0; i < PhaseWheel.SEATS; i++)
                    if (PhaseWheel.occupied(old, i)) Block.popResource(server, pos, cartridge(PhaseWheel.full(old, i)));
            }
            super.preRemoveSideEffects(pos, state);
        }

        @Override protected void saveAdditional(ValueOutput output) {
            super.saveAdditional(output);
            output.putInt("seats", seats);
            if (last >= 0) output.putLong("index", last);
        }

        @Override protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            seats = PhaseWheel.sanitize(input.getIntOr("seats", 0));
            last = input.getLongOr("index", -1);
        }

        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this);
        }

        @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
            return saveCustomOnly(registries);
        }
    }

    /// Created only for a legal stroke. The resonator rechecks after it
    /// draws power, since a generator on this very wheel may have supplied it.
    record Stroke(ServerLevel level, Rotor rotor, int before, int after, boolean charging,
                  CellRackBus.@Nullable Pulse remote) implements Runnable {
        boolean valid() {
            return rotor.seats == before && !rotor.isRemoved()
                    && !PhaseWheel.moving(rotor.last, level.getGameTime())
                    && (charging || !held(level, rotor.getBlockPos()))
                    && level.getBlockEntity(rotor.getBlockPos()) == rotor
                    && (remote == null || remote.valid(level, charging));
        }

        @Override public void run() {
            // Publish both states before waking adjacent comparators.
            if (remote != null) remote.shelf().move(level, remote.after());
            rotor.change(level, after, true, charging);
            if (remote != null) remote.shelf().publish(level);
        }
    }

    static boolean fitted(ServerLevel level, BlockPos pos) {
        var state = PowerCableBlock.loaded(level, pos);
        return state != null && state.getBlock() instanceof MoonCarouselBlock;
    }

    private static boolean held(ServerLevel level, BlockPos pos) {
        return !level.isAreaLoaded(pos, 1) || level.hasNeighborSignal(pos);
    }

    /// A moving wheel still owns its cells. A locked one cannot issue them.
    static int availableCells(ServerLevel level, BlockPos pos, LongOpenHashSet counted) {
        if (counted.contains(pos.asLong()) || !PowerCableBlock.activePosition(level, pos)
                || !(TransportBlockEntity.present(level, pos) instanceof Rotor rotor)
                || held(level, pos) || !ComparatorOutput.canNotify(level, pos)) return 0;
        counted.add(pos.asLong());
        var bank = rotor.tap.read(level, pos, counted);
        return PhaseWheel.charged(rotor.seats) + bank.full() - bank.held();
    }

    static @Nullable Stroke prepare(ServerLevel level, BlockPos pos, BlockPos machine, boolean charging) {
        if (pos.distManhattan(machine) != 1 || !PowerCableBlock.activePosition(level, pos)
                || !(level.getBlockEntity(pos) instanceof Rotor rotor) || rotor.isRemoved()
                || PhaseWheel.moving(rotor.last, level.getGameTime()) || !ComparatorOutput.canNotify(level, pos))
            return null;
        int start = sector(machine.getX() - pos.getX(), machine.getZ() - pos.getZ());
        if (!charging && held(level, pos)) return null;
        int next = PhaseWheel.index(rotor.seats, start, charging, false);
        if (next != rotor.seats) return new Stroke(level, rotor, rotor.seats, next, charging, null);
        var remote = rotor.tap.prepare(level, pos, start, charging);
        return remote == null ? null : new Stroke(level, rotor, rotor.seats,
                PhaseWheel.advance(rotor.seats), charging, remote);
    }

    private static int sector(double x, double z) {
        return Math.abs(x) > Math.abs(z) ? (x > 0 ? 1 : 3) : (z > 0 ? 2 : 0);
    }

    private static int slot(BlockHitResult hit) {
        var center = net.minecraft.world.phys.Vec3.atCenterOf(hit.getBlockPos());
        return sector(hit.getLocation().x - center.x, hit.getLocation().z - center.z);
    }

    static ItemStack cartridge(boolean full) {
        return (full ? ContentRegistry.CHARGED_MOON_CELL : ContentRegistry.MOON_CELL).get().getDefaultInstance();
    }

    /// Tagged or renamed cells retain their components in the player's hand.
    static boolean mount(ServerLevel level, BlockPos pos, int start, ItemStack stock, @Nullable Player player) {
        if (stock.isEmpty() || !PowerCableBlock.activePosition(level, pos)
                || !(level.getBlockEntity(pos) instanceof Rotor rotor)
                || !ComparatorOutput.canNotify(level, pos) || PhaseWheel.moving(rotor.last, level.getGameTime()))
            return false;
        boolean full = ItemStack.isSameItemSameComponents(stock, cartridge(true));
        if (!full && !ItemStack.isSameItemSameComponents(stock, cartridge(false))) return false;
        int next = PhaseWheel.place(rotor.seats, start, full);
        if (next == rotor.seats) return false;
        if (player == null) stock.shrink(1);
        else stock.consume(1, player);
        rotor.change(level, next, false);
        return true;
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(ContentRegistry.MOON_CELL.get()) && !stack.is(ContentRegistry.CHARGED_MOON_CELL.get()))
            return stack.getItem() instanceof BlockItem ? InteractionResult.PASS : InteractionResult.TRY_WITH_EMPTY_HAND;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer viewer) || !MachinePorts.permitted(viewer, server, pos)) return InteractionResult.FAIL;
        if (!mount(server, pos, slot(hit), player.getItemInHand(hand), viewer)) {
            boolean plain = ItemStack.isSameItemSameComponents(stack, cartridge(stack.is(ContentRegistry.CHARGED_MOON_CELL.get())));
            viewer.sendOverlayMessage(plain ? readStatus(server, pos, state) : Component.translatable(STATUS + "named"));
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                        Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer viewer) || !MachinePorts.permitted(viewer, server, pos)
                || !(server.getBlockEntity(pos) instanceof Rotor rotor)
                || !PowerCableBlock.activePosition(server, pos) || !ComparatorOutput.canNotify(server, pos))
            return InteractionResult.FAIL;
        int seat = PhaseWheel.select(rotor.seats, slot(hit));
        if (seat == -1 || PhaseWheel.moving(rotor.last, server.getGameTime())) {
            viewer.sendOverlayMessage(readStatus(server, pos, state));
        } else {
            viewer.setItemInHand(InteractionHand.MAIN_HAND, cartridge(PhaseWheel.full(rotor.seats, seat)));
            rotor.change(server, PhaseWheel.raise(rotor.seats, seat), false);
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(level.getBlockEntity(pos) instanceof Rotor rotor)) return Component.translatable(STATUS + "empty");
        int charged = PhaseWheel.charged(rotor.seats);
        var bank = rotor.tap.read(level, pos);
        if (bank.racks() > 0) {
            int full = charged + bank.full();
            int ready = held(level, pos) ? 0 : full - bank.held();
            return Component.translatable(STATUS + "bank", bank.racks(), full, bank.cells() + PhaseWheel.cells(rotor.seats),
                    ready * Electrical.CELL_BATCH_J / 1_000);
        }
        if (rotor.seats == 0) return Component.translatable(STATUS + "empty");
        return Component.translatable(STATUS + (held(level, pos) ? "held" : "ready"), charged,
                PhaseWheel.cells(rotor.seats) - charged);
    }
}
