package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PrismFlight;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// The sender owns exactly one shipment until the foreign warehouse accepts
/// it. Mirrors know no inventory. No remote address, cross-world lookup,
/// chunk ticket or item entity is needed during normal operation.
public final class MoonPostEntity extends BlockEntity {
    private static final String TEXT = "status.veilmatics.prism.";
    private static final int INTERVAL = 4;
    private static final int IDLE = 20;
    public static final int RECEIPT = 10;

    public enum Status {
        READY, FLYING, STOPPED, EMPTY, NO_SENDER, NO_RECEIVER, NO_CELL, CELL_FULL,
        CELL_MIXED, FULL, INTERRUPTED, LATCHED, SLEEP, LOOP, UNKNOWN
    }

    private ItemStack cargo = ItemStack.EMPTY;
    private PrismFlight flight = PrismFlight.EMPTY;
    private Status status = Status.READY;
    private @Nullable Direction socket;
    private int reserveJ;
    private int elapsed;
    private long anchor;
    private long received = -1;

    public MoonPostEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.MOON_POST_ENTITY.get(), pos, state);
    }

    public static boolean resonant(Item article) {
        return article == Items.AMETHYST_SHARD || article == Items.QUARTZ || article == Items.LAPIS_LAZULI
                || article == ContentRegistry.MOON_STEEL.get() || article == ContentRegistry.ARCANE_CHIP.get()
                || article == ContentRegistry.ETCHED_CRYSTAL.get() || article == ContentRegistry.RESONANT_FLUX.get()
                || article == ContentRegistry.CHARGED_MOON_CELL.get() || article == ContentRegistry.MOON_CELL.get();
    }

    public Direction front() { return getBlockState().getValue(MoonPostBlock.FACING); }
    public boolean receiving() { return getBlockState().getValue(MoonPostBlock.RECEIVING); }
    public boolean laden() { return !cargo.isEmpty(); }
    public ItemStack cargo() { return cargo.copy(); }
    public PrismFlight flight() { return flight; }
    public int reserveJ() { return reserveJ; }
    public Status status() { return status; }
    public long received() { return received; }

    public Direction cellFace() {
        Direction.Axis axis = front().getAxis();
        if (socket != null && socket.getAxis() != axis) return socket;
        return axis.isVertical() ? Direction.SOUTH : Direction.UP;
    }

    public int signal(long now) {
        if (receiving()) return received >= 0 && now >= received && now - received < RECEIPT ? 15 : 0;
        return Math.min(15, Math.ceilDiv(reserveJ * 15, PrismFlight.CELL_J));
    }

    public float age(long now, float partial) {
        if (status != Status.FLYING) return elapsed;
        return Math.clamp(elapsed + (now - anchor) + partial, 0, flight.ticks());
    }

    private boolean live(ServerLevel server) {
        return !isRemoved() && level == server && TransportBlockEntity.present(server, worldPosition) == this;
    }

    private void publish(ServerLevel server, boolean comparator) {
        if (!live(server)) return;
        var state = getBlockState();
        server.blockEntityChanged(worldPosition);
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        if (comparator) ComparatorOutput.updateTransport(server, worldPosition, state.getBlock());
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            // Unloaded time is not travel, and a suspended order keeps its ray.
            anchor = server.getGameTime();
            if (received > anchor) received = -1;
            if (!receiving() || received >= 0) server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
        }
    }

    void adjusted(ServerLevel server) {
        status = Status.READY;
        received = -1;
        publish(server, true);
        if (!receiving() && live(server)) server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    Component aimCell(ServerLevel server, Direction face) {
        if (face.getAxis() == front().getAxis() || receiving())
            return Component.translatable(TEXT + "side");
        socket = face;
        publish(server, false);
        return Component.translatable(TEXT + "socket", PrismMirrorBlock.side(cellFace()));
    }

    private Component diagnostic() {
        return Component.translatable(TEXT + status.name().toLowerCase(Locale.ROOT));
    }

    public Component readout(ServerLevel server) {
        if (laden()) {
            return Component.translatable(TEXT + "cargo", cargo.getHoverName(), cargo.getCount(), diagnostic(),
                    EngineeringUnits.duration((flight.ticks() - age(server.getGameTime(), 0)) / 20.0));
        }
        if (receiving()) {
            return Component.translatable(TEXT + "receive", PrismMirrorBlock.side(front().getOpposite()),
                    signal(server.getGameTime()) > 0 ? Component.translatable(TEXT + "receipt")
                            : Component.translatable(TEXT + "waiting"));
        }
        var path = MoonPath.follow(server, worldPosition, front());
        if (!path.linked()) {
            var reason = Component.translatable(TEXT + "path." + path.result().name().toLowerCase(Locale.ROOT));
            return Component.translatable(TEXT + "reason", reason, path.stop().getX(), path.stop().getY(), path.stop().getZ());
        }
        return Component.translatable(TEXT + "route", path.flight().distance(), path.flight().turns(),
                PrismMirrorBlock.side(cellFace()), EngineeringUnits.energy(reserveJ), diagnostic());
    }

    private void acknowledge(ServerLevel server) {
        if (!live(server) || !receiving()) return;
        received = server.getGameTime();
        server.scheduleTick(worldPosition, getBlockState().getBlock(), RECEIPT);
        publish(server, true);
    }

    int step(ServerLevel server) {
        if (!live(server)) return 0;
        long now = server.getGameTime();
        if (receiving()) {
            if (received < 0) return 0;
            if (signal(now) != 0) return (int) (received + RECEIPT - now);
            received = -1;
            publish(server, true);
            return 0;
        }
        Status before = status;
        int held = reserveJ;
        if (laden() && before == Status.FLYING) {
            // While loaded we check every four ticks, including the exact last
            // partial stroke. Saving an interrupted flight must not rewind it.
            elapsed += Math.clamp(now - anchor, 0, Math.min(INTERVAL, flight.ticks() - elapsed));
            server.blockEntityChanged(worldPosition);
        }
        anchor = now;
        if (laden() != (flight.code() != 0) || laden() && CraneManifest.article(cargo) == null) status = Status.UNKNOWN;
        else if (!server.isAreaLoaded(worldPosition, 2)) status = Status.SLEEP;
        else if (server.hasNeighborSignal(worldPosition)) status = Status.STOPPED;
        else if (laden()) continueFlight(server);
        else dispatch(server);
        if (held != reserveJ || before != status) publish(server, held != reserveJ);
        if (status == Status.FLYING) return Math.clamp(flight.ticks() - elapsed, 1, INTERVAL);
        if (status == Status.READY) return 1;
        return laden() ? INTERVAL : IDLE;
    }

    private @Nullable Container receiver(ServerLevel server, MoonPath path) {
        var target = path.stop();
        if (!FreightBay.online(server, target) || !server.isAreaLoaded(target, 2)
                || !(TransportBlockEntity.present(server, target) instanceof MoonPostEntity post)
                || !post.receiving() || post.laden()) {
            status = Status.SLEEP;
            return null;
        }
        if (server.hasNeighborSignal(target)) {
            status = Status.LATCHED;
            return null;
        }
        var outlet = target.relative(path.incoming());
        if (outlet.equals(worldPosition.relative(front().getOpposite())) || outlet.equals(worldPosition.relative(cellFace()))) {
            status = Status.LOOP;
            return null;
        }
        var bay = FreightBay.find(server, outlet);
        if (bay == null) status = Status.NO_RECEIVER;
        return bay;
    }

    private void dispatch(ServerLevel server) {
        var origin = worldPosition.relative(front().getOpposite());
        var source = FreightBay.find(server, origin);
        if (source == null) {
            status = Status.NO_SENDER;
            return;
        }
        Container destination = null;
        PrismFlight route = PrismFlight.EMPTY;
        status = Status.EMPTY;
        for (int i = 0; i < source.getContainerSize(); i++) {
            var unit = source.getItem(i);
            var article = CraneManifest.article(unit);
            if (article == null || !resonant(article)) continue;
            if (destination == null) {
                var path = MoonPath.follow(server, worldPosition, front());
                if (!path.linked()) {
                    status = Status.INTERRUPTED;
                    return;
                }
                if (!PrismSelectorBlock.settled(server, worldPosition, path.flight())) {
                    status = Status.READY;
                    return;
                }
                destination = receiver(server, path);
                if (destination == null) return;
                route = path.flight();
            }
            int room = FreightBay.capacity(destination, unit);
            if (room <= 0) {
                status = Status.FULL;
                continue;
            }
            int count = Math.min(PrismFlight.BATCH, Math.min(room, unit.getCount()));
            int cost = route.joules(article == unit.getItem() ? count : CraneManifest.units(unit));
            if (reserveJ < cost) {
                // Exchange touches a real barrel, which can trigger neighbours.
                // Replan from scratch after the exchange, before lifting stock.
                recharge(server);
                return;
            }
            reserveJ -= cost;
            elapsed = 0;
            cargo = unit.copyWithCount(count);
            flight = route;
            status = Status.FLYING;
            source.setItem(i, unit.copyWithCount(unit.getCount() - count));
            return;
        }
    }

    private void recharge(ServerLevel server) {
        var pos = worldPosition.relative(cellFace());
        var box = FreightBay.find(server, pos);
        if (box == null) {
            status = Status.NO_CELL;
            return;
        }
        var plan = MoonCellBarrel.plan(server, pos, box);
        var exchange = plan.exchange();
        if (exchange == null) {
            status = switch (plan.phase()) {
                case "cell_barrel_full" -> Status.CELL_FULL;
                case "cell_barrel_wait" -> Status.NO_CELL;
                default -> Status.CELL_MIXED;
            };
            return;
        }
        reserveJ += PrismFlight.CELL_J;
        status = Status.READY;
        exchange.run();
    }

    private void continueFlight(ServerLevel server) {
        var path = MoonPath.follow(server, worldPosition, front());
        if (!path.linked() || !flight.equals(path.flight())) {
            status = Status.INTERRUPTED;
            return;
        }
        var destination = receiver(server, path);
        if (destination == null) return;
        if (elapsed < flight.ticks()) {
            status = Status.FLYING;
            return;
        }
        var paid = flight;
        var receiver = TransportBlockEntity.present(server, path.stop());
        if (!land(destination)) {
            status = Status.FULL;
            return;
        }
        PrismSelectorBlock.receipt(server, worldPosition, paid);
        if (receiver instanceof MoonPostEntity post) post.acknowledge(server);
    }

    /// The only two exits from a paid shipment are the exact signed route
    /// or an explicit recall to its original local bin. Neither refunds fuel.
    private boolean land(Container box) {
        int slot = FreightBay.landing(box, cargo);
        if (slot < 0) return false;
        var placed = cargo.copyWithCount(cargo.getCount() + box.getItem(slot).getCount());
        cargo = ItemStack.EMPTY;
        flight = PrismFlight.EMPTY;
        elapsed = 0;
        status = Status.READY;
        box.setItem(slot, placed);
        return true;
    }

    Component recall(ServerLevel server) {
        var box = FreightBay.find(server, worldPosition.relative(front().getOpposite()));
        if (!laden() || box == null || !land(box)) return Component.translatable(TEXT + "blocked_recall");
        publish(server, false);
        return Component.translatable(TEXT + "recalled");
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server && laden()) {
            var held = cargo;
            cargo = ItemStack.EMPTY;
            Block.popResource(server, pos, held);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("reserve", reserveJ);
        output.putString("mode", status.name());
        if (socket != null) output.putInt("tap", socket.get3DDataValue());
        if (received >= 0) output.putLong("receipt", received);
        if (laden()) {
            output.store("lot", ItemStack.CODEC, cargo);
            output.putInt("ray", flight.code());
            output.putLong("anchor", anchor);
            output.putInt("age", elapsed);
        }
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        cargo = input.read("lot", ItemStack.CODEC).orElse(ItemStack.EMPTY);
        int port = input.getIntOr("tap", -1);
        socket = port >= 0 && port < 6 ? Direction.from3DDataValue(port) : null;
        received = input.getLongOr("receipt", -1);
        anchor = input.getLongOr("anchor", 0);
        reserveJ = Math.clamp(input.getIntOr("reserve", 0), 0, PrismFlight.CELL_J + PrismFlight.MAX_COST_J - 1);
        try {
            flight = new PrismFlight(input.getIntOr("ray", 0));
            status = Status.valueOf(input.getStringOr("mode", "READY"));
        } catch (IllegalArgumentException invalid) {
            flight = PrismFlight.EMPTY;
            status = Status.UNKNOWN;
        }
        elapsed = Math.clamp(input.getIntOr("age", 0), 0, flight.ticks());
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        return saveCustomOnly(registries);
    }
}
