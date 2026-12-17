package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.PhaseWheel;
import java.util.Locale;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// A single return pocket keeps both ends of a closed route able to
/// exchange with a completely occupied shelf. No virtual freight:
/// the dock can reach a physical socket only on a touching rack.
public final class CellDockEntity extends BlockEntity {
    public enum State {
        IDLE, ACCEPTING, STORING, SHIPPING, SWAPPING, NO_RACK, FULL, JAMMED, HELD, PAUSED, UNLOADED;

        public boolean blocked() { return this == FULL || this == JAMMED; }
        public boolean ships() { return this == SHIPPING || this == SWAPPING; }
        public boolean stores() { return this == STORING || this == SWAPPING; }
        public boolean working() { return ships() || this == STORING || this == ACCEPTING; }
    }

    public static final int STROKE = PhaseWheel.RATCHET_TICKS;
    private static final Direction[] SIDES = Direction.values();
    private static final Direction[] EXITS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final String KEY = "status.veilmatics.cell_dock.";
    private int cargo, nextRack, nextExit, seat;
    private long started = -100;
    private Direction gate = Direction.UP, rack = Direction.DOWN;
    private State phase = State.IDLE;

    public CellDockEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.CELL_DOCK_LIFT.get(), pos, state);
    }

    public boolean loaded() { return cargo != 0; }
    public boolean charged() { return cargo == 2; }
    public long started() { return started; }
    public State phase() { return phase; }
    public Direction gate() { return gate; }
    public Direction rack() { return rack; }
    public int seat() { return seat; }
    public boolean exportFull() { return CellDockBlock.isFull(getBlockState()); }
    public boolean clearForRemoval() { return !loaded() && !phase.working(); }

    int signal() {
        if (phase.blocked()) return 15;
        return phase.working() ? 8 : loaded() ? 1 : 0;
    }

    public Component status() {
        var route = Component.translatable(KEY + (exportFull() ? "supply" : "return"));
        return Component.translatable(KEY + phase.name().toLowerCase(Locale.ROOT), route);
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) schedule(server, 1);
    }

    private void schedule(ServerLevel server, int delay) {
        if (!isRemoved()) server.scheduleTick(worldPosition, getBlockState().getBlock(), delay);
    }

    private boolean busy(ServerLevel server) {
        return phase.working() && PhaseWheel.moving(started, server.getGameTime());
    }

    private boolean accepts(ServerLevel server, ItemStack stack) {
        if (isRemoved() || loaded() || busy(server) || server != level
                || !TransportBlockEntity.available(server, worldPosition)
                || !ComparatorOutput.canNotify(server, worldPosition) || server.hasNeighborSignal(worldPosition)
                || !ItemStack.isSameItemSameComponents(stack, MoonCarouselBlock.cartridge(!exportFull()))) return false;
        for (var side : SIDES) {
            var p = worldPosition.relative(side);
            if (TransportBlockEntity.available(server, p)
                    && TransportBlockEntity.present(server, p) instanceof CellRackBlock.Shelf) return true;
        }
        return false;
    }

    boolean receive(ServerLevel server, ItemStack piece, Direction from, boolean commit) {
        if (!from.getAxis().isHorizontal() || piece.getCount() != 1 || !accepts(server, piece)) return false;
        if (commit) stage(server, from);
        return true;
    }

    private void stage(ServerLevel server, Direction from) {
        cargo = exportFull() ? 1 : 2;
        gate = from;
        begin(server, State.ACCEPTING);
    }

    void use(ServerLevel server, ServerPlayer player, ItemStack stack) {
        if (!ComparatorOutput.canNotify(server, worldPosition)) return;
        if (!stack.isEmpty()) {
            if (accepts(server, stack)) {
                stack.consume(1, player);
                stage(server, Direction.UP);
            } else if (!ItemStack.isSameItemSameComponents(stack, MoonCarouselBlock.cartridge(
                    stack.is(ContentRegistry.CHARGED_MOON_CELL.get())))) {
                player.sendOverlayMessage(Component.translatable("status.veilmatics.moon_carousel.named"));
                return;
            }
        } else if (loaded()) {
            player.setItemInHand(InteractionHand.MAIN_HAND, MoonCarouselBlock.cartridge(charged()));
            cargo = 0;
            phase = State.IDLE;
            publish(server);
            schedule(server, 1);
            return;
        } else if (!busy(server)) {
            var switched = getBlockState().cycle(CellDockBlock.EXPORT_FULL);
            if (!server.setBlock(worldPosition, switched, Block.UPDATE_ALL)) return;
            server.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS,
                    .4F, CellDockBlock.isFull(switched) ? .74F : .58F);
            phase = State.IDLE;
            publish(server);
            schedule(server, 1);
        }
        player.sendOverlayMessage(status());
    }

    private void begin(ServerLevel server, State next) {
        phase = next;
        started = server.getGameTime();
        publish(server);
        schedule(server, STROKE);
    }

    private void hold(ServerLevel server, State next, int delay) {
        if (phase != next) {
            phase = next;
            publish(server);
        }
        if (delay > 0) schedule(server, delay);
    }

    private void publish(ServerLevel server) {
        if (isRemoved()) return;
        var state = getBlockState();
        server.blockEntityChanged(worldPosition);
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        ComparatorOutput.update(server, worldPosition, state.getBlock());
    }

    private static int nearest(Direction face) {
        return switch (face) {
            case NORTH -> 2;
            case EAST -> 3;
            case WEST -> 1;
            default -> 0;
        };
    }

    void step(ServerLevel server) {
        if (busy(server)) {
            schedule(server, (int) (started + STROKE - server.getGameTime()));
            return;
        }
        if (!TransportBlockEntity.available(server, worldPosition) || !ComparatorOutput.canNotify(server, worldPosition)) {
            hold(server, State.UNLOADED, 20);
            return;
        }
        if (server.hasNeighborSignal(worldPosition)) {
            hold(server, State.PAUSED, 0);
            return;
        }

        boolean attached = false, held = false, outFull = exportFull();
        int outlet = -2, vacancy = -1;
        for (int i = 0; i < SIDES.length; i++) {
            int index = (nextRack + i) % SIDES.length;
            var face = SIDES[index];
            var p = worldPosition.relative(face);
            if (!TransportBlockEntity.available(server, p)
                    || !(TransportBlockEntity.present(server, p) instanceof CellRackBlock.Shelf shelf)) continue;
            attached = true;
            int before = shelf.seats();
            if (loaded() && vacancy < 0 && PhaseWheel.cells(before) < PhaseWheel.SEATS && shelf.canExchange(server, true))
                vacancy = index;
            int mask = outFull ? before >>> 4 : before & ~(before >>> 4);
            int selected = PhaseWheel.select(mask, nearest(face));
            if (selected < 0) continue;
            if (!shelf.canExchange(server, false)) {
                held = true;
                continue;
            }
            if (outlet == -2) outlet = exit(server, outFull);
            if (outlet < 0) continue;
            /// Exchange in the very socket just vacated. This also works
            /// with four occupied sockets and a cartridge in the pocket.
            int after = PhaseWheel.raise(before, selected);
            boolean swap = loaded() && charged() != outFull;
            if (swap) after = PhaseWheel.place(after, selected, charged());
            if (send(server, shelf, after, outlet, swap)) {
                nextRack = (index + 1) % SIDES.length;
                nextExit = (outlet + 1) % EXITS.length;
                rack = face;
                seat = selected;
                gate = EXITS[outlet];
                begin(server, swap ? State.SWAPPING : State.SHIPPING);
                shelf.publish(server);
                return;
            }
            outlet = -1;
        }

        if (vacancy >= 0) {
            var face = SIDES[vacancy];
            var p = worldPosition.relative(face);
            if (TransportBlockEntity.present(server, p) instanceof CellRackBlock.Shelf shelf) {
                int before = shelf.seats(), after = PhaseWheel.place(before, nearest(face), charged());
                if (before != after && shelf.canExchange(server, true)) {
                    cargo = 0;
                    shelf.move(server, after);
                    nextRack = (vacancy + 1) % SIDES.length;
                    rack = face;
                    seat = Integer.numberOfTrailingZeros(before ^ after);
                    begin(server, State.STORING);
                    shelf.publish(server);
                    return;
                }
            }
        }
        if (!attached) hold(server, State.NO_RACK, 20);
        else if (outlet == -1) hold(server, State.JAMMED, STROKE);
        else if (held) hold(server, State.HELD, STROKE);
        else if (loaded()) hold(server, State.FULL, STROKE);
        else hold(server, State.IDLE, STROKE);
    }

    private int exit(ServerLevel server, boolean full) {
        var item = MoonCarouselBlock.cartridge(full);
        for (int i = 0; i < EXITS.length; i++) {
            int index = (nextExit + i) & 3;
            var face = EXITS[index];
            var pos = worldPosition.relative(face);
            if (TransportBlockEntity.available(server, pos) && deliver(server, face, item, false)) return index;
        }
        return -1;
    }

    /// The dock feeds the receiving mouth one real cartridge at a time. Only
    /// the rope loader owns a batch, and it still observes its weight and timeout.
    private boolean deliver(ServerLevel server, Direction face, ItemStack item, boolean commit) {
        var target = TransportBlockEntity.present(server, worldPosition.relative(face));
        if (target instanceof TransportBlockEntity belt)
            return belt.getBlockState().getBlock() instanceof TransportBlock.Belt
                    && ConveyorGeometry.admits(belt.getBlockState(), face, false, false)
                    && belt.receivePick(server, worldPosition, face, item, commit);
        if (target instanceof RopeLoaderEntity loader) {
            if (!loader.accepts(server, worldPosition, item)) return false;
            if (commit) loader.collect(server, item);
            return true;
        }
        if (target instanceof FreightHubEntity hub) {
            var quote = hub.incoming(server, worldPosition, item, null, null);
            if (quote.room() <= 0) return false;
            if (commit) hub.collect(server, item, face.getOpposite(), quote, null);
            return true;
        }
        return false;
    }

    private boolean send(ServerLevel server, CellRackBlock.Shelf shelf, int after, int index, boolean swap) {
        var face = EXITS[index];
        int before = shelf.seats(), saved = cargo;
        /// Debit both physical origins before the receiver publishes a
        /// comparator update. A failed offer never wakes the destination.
        if (swap) cargo = 0;
        shelf.move(server, after);
        if (deliver(server, face, MoonCarouselBlock.cartridge(exportFull()), true)) return true;
        shelf.move(server, before);
        cargo = saved;
        return false;
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server && loaded()) {
            var piece = MoonCarouselBlock.cartridge(charged());
            cargo = 0;
            Block.popResource(server, pos, piece);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (loaded()) output.putInt("cell", cargo);
        output.putInt("next_rack", nextRack);
        output.putInt("next_exit", nextExit);
        if (phase.working()) {
            output.putInt("phase", phase.ordinal());
            output.putLong("started", started);
            output.putInt("gate", gate.get3DDataValue());
            output.putInt("rack", rack.get3DDataValue());
            output.putInt("seat", seat);
        }
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        cargo = Math.clamp(input.getIntOr("cell", 0), 0, 2);
        nextRack = Math.floorMod(input.getIntOr("next_rack", 0), SIDES.length);
        nextExit = input.getIntOr("next_exit", 0) & 3;
        started = input.getLongOr("started", -100);
        phase = State.values()[Math.clamp(input.getIntOr("phase", 0), 0, State.values().length - 1)];
        gate = Direction.from3DDataValue(input.getIntOr("gate", 1));
        rack = Direction.from3DDataValue(input.getIntOr("rack", 0));
        seat = input.getIntOr("seat", 0) & 3;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var data = new CompoundTag();
        if (loaded()) data.putInt("cell", cargo);
        data.putInt("phase", phase.ordinal());
        if (phase.working()) {
            data.putLong("started", started);
            data.putInt("gate", gate.get3DDataValue());
            data.putInt("rack", rack.get3DDataValue());
            data.putInt("seat", seat);
        }
        return data;
    }
}
