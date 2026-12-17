package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.RailBill;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DetectorRailBlock;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/// Feed the real inventory of a vanilla chest minecart at a dead-end track.
/// There is deliberately no second inventory, chunk ticket or remote destination.
public final class ShuttleDockEntity extends BlockEntity {
    public enum State { RAIL, FREE, ARRIVAL, WAIT, BAY, STOCK, FULL, ROOF, WRONG, HELD, JAM, LOW, STROKE, DEPART, SIDING, CONFLICT, THROUGH, BRAKE, FILTERS, PARTIAL }
    private static final String KEY = "status.veilmatics.shuttle_dock.";
    private ItemStack sample = ItemStack.EMPTY;
    private int dial = RailBill.DEFAULT;
    private int wallet;
    private int progress;
    private int signal;
    private State state = State.RAIL;
    private long moved = -1;
    private boolean outward;
    private boolean flexible;
    private ItemStack badge = ItemStack.EMPTY;
    // The receiving dock cannot launch an empty visitor until it has unloaded
    // something from that particular wagon. This also bounds two empty docks.
    private @Nullable UUID received;
    private @Nullable RailVisit visit;

    public ShuttleDockEntity(BlockPos pos, BlockState block) {
        super(ContentRegistry.SHUTTLE_DOCK_ENTITY.get(), pos, block);
    }

    int dial() { return dial; }
    boolean stowed() { return received == null && visit == null && wallet == 0; }

    /// Only a newly placed buffer may inherit the surveyor's settings.
    boolean prime(int order, boolean partial, @Nullable Item article) {
        if (!stowed() || state != State.RAIL || !sample.isEmpty() || order != RailBill.clamp(order)) return false;
        sample = article == null ? ItemStack.EMPTY : new ItemStack(article);
        dial = order;
        flexible = partial;
        return true;
    }

    public State state() { return state; }
    public boolean flexible() { return flexible; }
    public int signal() { return signal; }
    public int progress() { return progress; }
    public int limit() { return RailBill.target(dial); }
    public Direction face() { return getBlockState().getValue(ShuttleDockBlock.FACING); }
    public boolean outward() { return outward; }
    public ItemStack badge() { return badge.copy(); }
    public float stroke(long time, float partial) {
        return moved < 0 || moved > time ? 1 : Math.min(1, (time - moved + partial) / RailBill.PERIOD);
    }

    public Component readout() {
        var action = Component.translatable(KEY + state.name().toLowerCase(Locale.ROOT));
        var mode = limit() == 0 ? Component.translatable(KEY + "unload")
                : Component.translatable(KEY + "load", limit());
        var kind = sample.isEmpty() ? Component.translatable(KEY + "all") : sample.getHoverName();
        if (flexible && !armPresent()) mode = Component.translatable(KEY + "flexible", mode);
        return Component.translatable(KEY + "reading", mode, kind, progress, action);
    }

    private boolean armPresent() {
        return getLevel() != null && getLevel().getBlockState(worldPosition.above()).getBlock()
                instanceof WaysideLoaderBlock;
    }

    Component toggleReturn(ServerLevel server) {
        if (armPresent()) return Component.translatable(KEY + "terminal");
        flexible = !flexible;
        publish(server, false);
        return Component.translatable(KEY + (flexible ? "flow" : "hold"));
    }

    Component set(ServerLevel server, boolean inspect, ItemStack held) {
        if (inspect) {
            var test = CraneManifest.sample(held);
            if (test == null) return Component.translatable(KEY + "invalid");
            sample = RailWater.sample(server, this, test).copyWithCount(1);
        } else dial = RailBill.next(dial);
        received = null;
        if (visit != null) visit.remaining = 0;
        state = State.WAIT;
        signal = progress = 0;
        publish(server, true);
        return readout();
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) schedule(server, 2);
    }

    private void schedule(ServerLevel server, int time) {
        if (!isRemoved() && !server.getBlockTicks().hasScheduledTick(worldPosition, getBlockState().getBlock()))
            server.scheduleTick(worldPosition, getBlockState().getBlock(), time);
    }

    void returnToTerminal(ServerLevel server) {
        forgetVisit(server);
        schedule(server, 1);
    }

    private boolean live(ServerLevel server) {
        return FreightBay.online(server, worldPosition) && server == getLevel() &&
                TransportBlockEntity.present(server, worldPosition) == this;
    }

    private static boolean berth(ServerLevel server, BlockPos rail, Direction facing) {
        if (!TransportBlockEntity.available(server, rail)) return false;
        var track = server.getBlockState(rail);
        return track.is(Blocks.RAIL) && track.getValue(RailBlock.SHAPE) ==
                (facing.getAxis() == Direction.Axis.X ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH);
    }

    private static boolean aligned(MinecartChest cart, BlockPos rail, Direction facing) {
        if (!cart.isAlive() || cart.isPassenger() || cart.isVehicle() || !cart.isOnRails()
                || cart.getClass() != MinecartChest.class || cart.getContainerLootTable() != null
                || !rail.equals(cart.getCurrentBlockPosOrRailBelow())) return false;
        var velocity = cart.getDeltaMovement();
        double along = velocity.x * facing.getStepX() + velocity.z * facing.getStepZ();
        return along * along <= 0.0001 && velocity.lengthSqr() < .0004;
    }

    /// A terminal behind a buffer stop may work directly on a specified
    /// cargo in a stationary wagon. It must check the berth immediately
    /// before committing, never retain the cart, and return STROKE only
    /// after a successful handoff. Null selects the usual freight bay.
    interface Service {
        @Nullable State exchange(ServerLevel level, BlockPos pos, BlockState state, Direction front,
                                 MinecartChest cart, Item article, boolean load,
                                 BooleanSupplier charge, BooleanSupplier intact);
    }

    @Nullable Item ticket() { return sample.isEmpty() ? null : sample.getItem(); }

    private boolean accepts(ItemStack stack) {
        Item type = sample.isEmpty() ? CraneManifest.direct(stack) : CraneManifest.article(stack);
        return type != null && (sample.isEmpty() || sample.is(type));
    }

    private int count(Container inventory) {
        int articles = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var slot = inventory.getItem(i);
            if (accepts(slot)) articles += slot.getCount();
        }
        return articles;
    }

    private record Shift(int from, int to, ItemStack moved) {}

    private @Nullable Shift plan(Container source, Container receiver, int room) {
        for (int i = 0; i < source.getContainerSize(); i++) {
            var stack = source.getItem(i);
            if (!accepts(stack)) continue;
            int n = RailBill.stroke(stack.getCount(), FreightBay.capacity(receiver, stack), room);
            if (n == 0) continue;
            var lot = stack.copyWithCount(n);
            int slot = FreightBay.landing(receiver, lot);
            if (slot != -1) return new Shift(i, slot, lot);
        }
        return null;
    }

    private boolean charge(ServerLevel server) {
        if (wallet < RailBill.JOULES) {
            int paid = PowerCableBlock.transfer(server, worldPosition, null,
                    RailBill.JOULES - wallet, RailBill.JOULES, true);
            if (paid > 0) {
                wallet = Math.min(RailBill.JOULES, wallet + paid);
                server.blockEntityChanged(worldPosition);
            }
        }
        return wallet == RailBill.JOULES;
    }

    private static boolean exitClear(ServerLevel server, BlockPos rail, Direction facing, MinecartChest cart) {
        var next = rail.relative(facing);
        if (!TransportBlockEntity.available(server, next)) return false;
        var state = server.getBlockState(next);
        if (!(state.getBlock() instanceof BaseRailBlock track) || !BaseRailBlock.isRail(state)) return false;
        var shape = state.getValue(track.getShapeProperty());
        if (!appearsAtGrade(shape, facing)) return false;
        return server.getEntitiesOfClass(AbstractMinecart.class, new AABB(next).deflate(.01),
                other -> other != cart && other.isAlive()).isEmpty();
    }

    /// The second block is the first one that may bend or climb away.
    /// A neighboring parallel line must never be mistaken for a departure.
    static boolean appearsAtGrade(RailShape shape, Direction facing) {
        return switch (shape) {
            case ASCENDING_NORTH -> facing == Direction.NORTH;
            case ASCENDING_SOUTH -> facing == Direction.SOUTH;
            case ASCENDING_EAST -> facing == Direction.EAST;
            case ASCENDING_WEST -> facing == Direction.WEST;
            case NORTH_SOUTH -> facing.getAxis() == Direction.Axis.Z;
            case EAST_WEST -> facing.getAxis() == Direction.Axis.X;
            case SOUTH_EAST -> facing == Direction.NORTH || facing == Direction.WEST;
            case SOUTH_WEST -> facing == Direction.NORTH || facing == Direction.EAST;
            case NORTH_EAST -> facing == Direction.SOUTH || facing == Direction.WEST;
            case NORTH_WEST -> facing == Direction.SOUTH || facing == Direction.EAST;
        };
    }

    private boolean roomAbove(ServerLevel server, BlockPos rail) {
        return TransportBlockEntity.available(server, rail.above())
                && TransportBlockEntity.available(server, worldPosition.above())
                && server.getBlockState(rail.above()).getCollisionShape(server, rail.above()).isEmpty()
                && (server.getBlockState(worldPosition.above()).getBlock() instanceof DispatchMastBlock
                    || server.getBlockState(worldPosition.above()).getCollisionShape(server, worldPosition.above()).isEmpty());
    }

    /// Commit exactly once. Cart mutations do not notify blocks. Publish the
    /// warehouse change last, so synchronous comparator callbacks see the final state.
    private void exchange(ServerLevel server, MinecartChest cart, Container bay, Shift shift) {
        boolean load = limit() > 0;
        var source = load ? bay : cart;
        var target = load ? cart : bay;
        var delivery = shift.moved();
        var stored = target.getItem(shift.to());
        var merged = delivery.copyWithCount(stored.getCount() + delivery.getCount());
        var left = source.getItem(shift.from()).copy();
        left.shrink(delivery.getCount());
        badge = new ItemStack(delivery.getItem());
        outward = load;
        moved = server.getGameTime();
        wallet = 0;
        if (load) {
            target.setItem(shift.to(), merged);
            source.setItem(shift.from(), left);
        } else {
            if (visit == null) received = cart.getUUID();
            source.setItem(shift.from(), left);
            target.setItem(shift.to(), merged);
        }
        cart.setChanged();
        bay.setChanged();
        if (load) WagonLoad.aboard(server, worldPosition, cart, shift.to(), delivery.getItem());
        else WagonLoad.taken(server, cart);
    }

    /// The raised loader uses the detector's edge instead of polling an
    /// unoccupied line. A loaded cart is braked once and never teleported.
    int wayside(ServerLevel server, BlockState head) {
        if (!live(server)) return 0;
        var forward = face();
        var rail = worldPosition.relative(forward);
        var neighbor = rail.relative(forward);
        var above = worldPosition.above();
        var track = PowerCableBlock.loaded(server, rail);
        var shape = forward.getAxis() == Direction.Axis.Z ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
        if (track == null || !track.is(Blocks.DETECTOR_RAIL) || track.getValue(DetectorRailBlock.SHAPE) != shape
                || head.getValue(WaysideLoaderBlock.FACING) != forward) {
            forgetVisit(server);
            show(server, State.SIDING, 0, 0, false);
            return 0;
        }
        if (!track.getValue(DetectorRailBlock.POWERED)) {
            forgetVisit(server);
            show(server, State.FREE, 0, 0, false);
            return 0;
        }
        if (!TransportBlockEntity.available(server, neighbor.above())
                || !TransportBlockEntity.available(server, rail.above())) return RailBill.PERIOD;
        ShuttleDockEntity peer = null;
        if (server.getBlockState(neighbor).getBlock() instanceof ShuttleDockBlock
                && server.getBlockState(neighbor).getValue(ShuttleDockBlock.FACING) == forward.getOpposite()
                && server.getBlockState(neighbor.above()).getBlock() instanceof WaysideLoaderBlock) {
            if (!LoadingYokeBlock.coupled(server, worldPosition, forward)
                    || !(TransportBlockEntity.present(server, neighbor) instanceof ShuttleDockEntity twin)
                    || !twin.live(server)) {
                show(server, State.CONFLICT, 0, 0, false);
                return RailBill.PERIOD;
            }
            if (!LoadingYokeBlock.distinct(this, twin)) {
                show(server, State.FILTERS, 0, 0, false);
                return RailBill.PERIOD;
            }
            // Always run the same clock even if only the far chunk reloaded.
            if (forward.getAxisDirection() == Direction.AxisDirection.NEGATIVE) {
                WaysideLoaderBlock.wake(server, neighbor.above(), 1);
                return 0;
            }
            peer = twin;
        }
        var wagons = server.getEntitiesOfClass(AbstractMinecart.class, new AABB(rail).deflate(.02));
        if (wagons.isEmpty()) {
            forgetVisit(server);
            if (peer != null) peer.forgetVisit(server);
            if (peer != null) peer.show(server, State.FREE, 0, 0, false);
            show(server, State.FREE, 0, 0, false);
            // A second car can follow while the detector remains high.
            return 2;
        }
        if (wagons.size() != 1 || !(wagons.getFirst() instanceof MinecartChest cart)
                || !cart.isAlive() || cart.isPassenger() || cart.isVehicle()
                || cart.getClass() != MinecartChest.class || cart.getContainerLootTable() != null) {
            if (peer != null) peer.show(server, State.WRONG, 0, 0, false);
            show(server, State.WRONG, 0, 0, false);
            return 2;
        }
        if (visit != null && !visit.id.equals(cart.getUUID())) forgetVisit(server);
        if (peer != null && peer.visit != null && !peer.visit.id.equals(cart.getUUID())) peer.forgetVisit(server);
        if (visit != null && visit.released || peer != null && peer.visit != null && peer.visit.released) return 1;
        if (!cart.isOnRails() || !rail.equals(cart.getCurrentBlockPosOrRailBelow())) return 1;
        var other = peer == null ? null : peer.worldPosition.above();
        if (!server.getBlockState(rail.above()).getCollisionShape(server, rail.above()).isEmpty())
            return blocked(server, peer, State.ROOF);
        if (server.hasNeighborSignal(above) || other != null && server.hasNeighborSignal(other))
            return blocked(server, peer, State.HELD);

        long now = server.getGameTime();
        long first = visit == null ? now : visit.next;
        long second = peer == null || peer.visit == null ? now : peer.visit.next;
        long delay = Math.max(first, second) - now;
        if (delay > 0 && delay <= RailBill.PERIOD) return (int) delay;

        var bay = FreightBay.find(server, worldPosition.relative(forward.getOpposite()));
        var farBay = peer == null ? null : FreightBay.find(server, neighbor.relative(forward));
        if (bay == null || peer != null && farBay == null)
            return blocked(server, peer, State.BAY);
        var lead = new Arm(this, bay, head);
        var far = peer == null ? null : new Arm(peer, farBay, server.getBlockState(other));
        var job = visit != null ? visit : peer == null ? null : peer.visit;
        if (job == null) {
            var towards = forward.getClockWise();
            double v = cart.getDeltaMovement().x * towards.getStepX() + cart.getDeltaMovement().z * towards.getStepZ();
            if (Math.abs(v) < 1.0e-4) {
                show(server, State.ARRIVAL, count(cart), 0, false);
                if (peer != null) peer.show(server, State.ARRIVAL, peer.count(cart), 0, false);
                return 2;
            }
            if (v < 0) towards = towards.getOpposite();
            double offset = (cart.getX() - rail.getX() - .5) * towards.getStepX()
                    + (cart.getZ() - rail.getZ() - .5) * towards.getStepZ();
            if (offset < -.19) return 1;
            boolean skip = !lead.canMove(cart) && (far == null || !far.canMove(cart));
            if (!skip) {
                cart.setDeltaMovement(0, 0, 0);
                cart.needsSync = true;
            }
            lead.arrive(server, cart, towards, now, skip);
            if (far != null) far.arrive(server, cart, towards, now, skip);
            return 1;
        }
        if (job.heading.getAxis() == forward.getAxis() || !aligned(cart, rail, job.heading)) {
            forgetVisit(server);
            if (peer != null) peer.forgetVisit(server);
            return 1;
        }
        // Installing a new arm on a stopped car must never renew a partly
        // spent manifest. The new arm can take its first load on the next visit.
        if (visit == null) visit = new RailVisit(job.id, job.heading, 0, now, false);
        if (peer != null && peer.visit == null) peer.visit = new RailVisit(job.id, job.heading, 0, now, false);
        var left = visit;
        var right = peer == null ? null : peer.visit;
        var mate = peer;
        BooleanSupplier valid = () -> server.getBlockState(rail) == track && aligned(cart, rail, job.heading)
                && lead.intact(server, rail, left) && (far == null || far.intact(server, rail, right)
                && LoadingYokeBlock.coupled(server, worldPosition, forward) && LoadingYokeBlock.distinct(this, mate));
        if (!valid.getAsBoolean()) return 1;

        if (lead.canMove(cart) || far != null && far.canMove(cart)) {
            // Clear a full wagon before allocating its free slots. The two
            // mechanisms each pay their own 250 J from their own circuit.
            if (far != null && far.limit == 0) {
                far.stroke(server, cart, valid);
                if (valid.getAsBoolean()) lead.stroke(server, cart, valid);
            } else {
                lead.stroke(server, cart, valid);
                if (far != null && valid.getAsBoolean()) far.stroke(server, cart, valid);
            }
            return RailBill.PERIOD;
        }

        if (!exitClear(server, rail, job.heading, cart))
            return blocked(server, peer, State.JAM);
        if (!charge(server)) return blocked(server, peer, State.LOW);
        if (!valid.getAsBoolean() || lead.canMove(cart) || far != null && far.canMove(cart)
                || !exitClear(server, rail, job.heading, cart)) return 1;
        left.released = true;
        if (right != null) right.released = true;
        wallet = 0;
        moved = now;
        badge = ItemStack.EMPTY;
        cart.setDeltaMovement(.39 * job.heading.getStepX(), 0, .39 * job.heading.getStepZ());
        cart.needsSync = true;
        show(server, State.DEPART, count(cart), 15, true);
        if (peer != null) peer.show(server, State.DEPART, peer.count(cart), 15, true);
        return 1;
    }

    private int blocked(ServerLevel server, @Nullable ShuttleDockEntity twin, State cause) {
        show(server, cause, progress, signal, false);
        if (twin != null) twin.show(server, cause, twin.progress, twin.signal, false);
        return RailBill.PERIOD;
    }

    /// A short-lived view of one physical arm. There is no hidden inventory;
    /// only the remaining allowance and travel heading survive a reload.
    private record Arm(ShuttleDockEntity base, Container bin, BlockState head, int limit, @Nullable Item item) {
        Arm(ShuttleDockEntity base, Container bin, BlockState head) {
            this(base, bin, head, base.limit(), base.ticket());
        }

        private int allowance(MinecartChest cart) {
            return RailBill.allowance(limit, WaysideLoaderBlock.reserve(head), base.count(cart), base.count(bin));
        }

        private @Nullable Shift next(MinecartChest cart) {
            int room = allowance(cart);
            if (base.visit != null) room = Math.min(room, base.visit.remaining);
            if (room < 1) return null;
            return limit > 0 ? base.plan(bin, cart, room) : base.plan(cart, bin, room);
        }

        boolean canMove(MinecartChest cart) { return next(cart) != null; }

        void arrive(ServerLevel server, MinecartChest cart, Direction heading, long now, boolean skip) {
            base.visit = new RailVisit(cart.getUUID(), heading, allowance(cart), now, skip);
            base.show(server, skip ? State.THROUGH : State.BRAKE, base.count(cart), skip ? 0 : 1, true);
        }

        boolean intact(ServerLevel server, BlockPos rail, RailVisit job) {
            var seat = base.worldPosition;
            return base.live(server) && base.visit == job && base.limit() == limit && base.ticket() == item
                    && seat.relative(base.face()).equals(rail) && server.getBlockState(seat.above()) == head
                    && !server.hasNeighborSignal(seat.above())
                    && FreightBay.find(server, seat.relative(base.face().getOpposite())) == bin;
        }

        void stroke(ServerLevel server, MinecartChest cart, BooleanSupplier intact) {
            int n = base.count(cart);
            if (!canMove(cart)) {
                base.show(server, State.WAIT, n, 15, false);
                return;
            }
            if (!base.charge(server)) {
                base.show(server, State.LOW, n, RailBill.indication(n, limit, false), false);
                return;
            }
            if (!intact.getAsBoolean()) return;
            var shift = next(cart);
            if (shift == null) return;
            base.visit.remaining -= shift.moved().getCount();
            base.visit.next = server.getGameTime() + RailBill.PERIOD;
            base.exchange(server, cart, bin, shift);
            if (base.live(server)) base.show(server, State.STROKE, base.count(cart),
                    RailBill.indication(n, limit, false), true);
        }
    }

    private void forgetVisit(ServerLevel server) {
        if (visit == null) return;
        visit = null;
        server.blockEntityChanged(worldPosition);
    }


    /// The default waits for a full order. Mixed trains may explicitly
    /// return short, but only at an intact terminal. A broken/unloaded bay,
    /// a paid water stroke or an obstructed exit is not a short order.
    private void launch(ServerLevel server, MinecartChest cart, Direction facing, BlockPos rail,
                        int n, int meter, boolean partial, BooleanSupplier stillBlocked) {
        if (!DispatchMastBlock.permits(server, worldPosition.above(), rail, facing, cart, false)
                || !exitClear(server, rail, facing, cart)) {
            show(server, State.JAM, n, meter, false);
            return;
        }
        int setting = dial;
        var article = ticket();
        if (!charge(server)) {
            show(server, State.LOW, n, meter, false);
            return;
        }
        if (!live(server) || facing != face() || ticket() != article || !berth(server, rail, facing)
                || dial != setting || !roomAbove(server, rail)
                || server.hasNeighborSignal(worldPosition) || !aligned(cart, rail, facing)
                || !exitClear(server, rail, facing, cart) || count(cart) != n
                || partial && (!flexible || !stillBlocked.getAsBoolean())
                || !DispatchMastBlock.permits(server, worldPosition.above(), rail, facing, cart, true)) return;
        received = null;
        wallet = 0;
        moved = server.getGameTime();
        badge = ItemStack.EMPTY;
        cart.setDeltaMovement(.39 * facing.getStepX(), 0, .39 * facing.getStepZ());
        cart.needsSync = true;
        show(server, partial ? State.PARTIAL : State.DEPART, n, partial ? meter : 15, true);
    }

    private boolean hasFreight(MinecartChest cart) {
        for (int i = 0; i < cart.getContainerSize(); ++i) {
            if (CraneManifest.article(cart.getItem(i)) != null) return true;
        }
        return false;
    }

    void advance(ServerLevel server) {
        var head = PowerCableBlock.loaded(server, worldPosition.above());
        if (head != null && head.getBlock() instanceof WaysideLoaderBlock) {
            WaysideLoaderBlock.wake(server, worldPosition.above(), 1);
            return;
        }
        if (visit != null) forgetVisit(server);
        var facing = face();
        var rail = worldPosition.relative(facing);
        boolean attached = live(server) && berth(server, rail, facing);
        schedule(server, attached ? RailBill.PERIOD : 20);
        if (!attached) {
            show(server, State.RAIL, 0, 0, false);
            return;
        }
        var in = new AABB(rail).deflate(.02);
        var wagons = server.getEntitiesOfClass(AbstractMinecart.class, in);
        if (wagons.isEmpty()) {
            if (received != null) { received = null; server.blockEntityChanged(worldPosition); }
            show(server, State.FREE, 0, 0, false);
            return;
        }
        if (wagons.size() != 1 || !(wagons.getFirst() instanceof MinecartChest cart)
                || !aligned(cart, rail, facing)) {
            show(server, State.ARRIVAL, 0, 1, false);
            return;
        }
        int n = count(cart);
        boolean load = limit() > 0;
        boolean complete = load ? n >= limit() : n == 0 && cart.getUUID().equals(received);
        int meter = RailBill.indication(n, limit(), complete);
        if (server.hasNeighborSignal(worldPosition)) {
            show(server, State.HELD, n, meter, false);
            return;
        }
        if (!roomAbove(server, rail)) {
            show(server, State.ROOF, n, meter, false);
            return;
        }
        if (complete) {
            launch(server, cart, facing, rail, n, meter, false, () -> true);
            return;
        }
        var rear = worldPosition.relative(facing.getOpposite());
        var rearState = PowerCableBlock.loaded(server, rear);
        var article = ticket();
        if (!load && n == 0) {
            // A filling stop can send back its still empty shell when dry.
            // It is the only valid substitute at a water stop. A new empty
            // or unnamed cart never starts a shuttle on its own.
            if (flexible && article != null && rearState != null) {
                BooleanSupplier visiting = () -> rearState.getBlock() instanceof Service
                        ? RailWater.hasReturn(server, rear, rearState, article, cart)
                        : FreightBay.find(server, rear) != null && hasFreight(cart);
                if (visiting.getAsBoolean()) {
                    launch(server, cart, facing, rail, n, meter, true, visiting);
                    return;
                }
            }
            show(server, cart.isEmpty() ? State.WAIT : State.WRONG, n, meter, false);
            return;
        }
        if (article != null && rearState != null && rearState.getBlock() instanceof Service service) {
            int order = dial;
            var result = service.exchange(server, rear, rearState, facing, cart, article, load,
                    () -> charge(server),
                    () -> live(server) && face() == facing && dial == order && ticket() == article
                            && PowerCableBlock.loaded(server, rear) == rearState && berth(server, rail, facing)
                            && roomAbove(server, rail) && !server.hasNeighborSignal(worldPosition)
                            && aligned(cart, rail, facing) && count(cart) == n);
            if (result != null) {
                if (result == State.STROKE) {
                    badge = new ItemStack(article);
                    outward = load;
                    moved = server.getGameTime();
                    wallet = 0;
                    if (!load) received = cart.getUUID();
                    if (!live(server)) return;
                    int after = count(cart);
                    show(server, result, after, RailBill.indication(after, limit(),
                            load ? after >= limit() : after == 0), true);
                } else if (live(server)) {
                    if (flexible && result == State.WAIT
                            && RailWater.atCapacity(server, rear, rearState, load, article)) {
                        launch(server, cart, facing, rail, n, meter, true,
                                () -> RailWater.atCapacity(server, rear, rearState, load, article));
                    } else show(server, result, n, meter, false);
                }
                return;
            }
        }
        var bay = FreightBay.find(server, rear);
        if (bay == null) {
            show(server, State.BAY, n, meter, false);
            return;
        }
        var source = load ? bay : cart;
        var dest = load ? cart : bay;
        int room = load ? limit() - n : n;
        if (plan(source, dest, room) == null) {
            if (flexible && (n > 0 || article != null && hasFreight(cart))) {
                launch(server, cart, facing, rail, n, meter, true,
                        () -> FreightBay.find(server, rear) == bay && plan(source, dest, room) == null
                                && (n > 0 || hasFreight(cart)));
            } else show(server, load && count(source) == 0 ? State.STOCK : State.FULL, n, meter, false);
            return;
        }
        int setting = dial;
        if (!charge(server)) {
            show(server, State.LOW, n, meter, false);
            return;
        }
        if (!live(server) || facing != face() || !berth(server, rail, facing) || !roomAbove(server, rail)
                || dial != setting || server.hasNeighborSignal(worldPosition)
                || !aligned(cart, rail, facing) || FreightBay.find(server, rear) != bay || count(cart) != n) return;
        var fresh = plan(source, dest, room);
        if (fresh == null) return;
        exchange(server, cart, bay, fresh);
        if (!live(server)) return;
        int after = count(cart);
        show(server, State.STROKE, after, RailBill.indication(after, limit(),
                load ? after >= limit() : after == 0), true);
    }

    private void show(ServerLevel server, State next, int count, int reading, boolean force) {
        if (next != State.JAM && next != State.DEPART && next != State.PARTIAL && (next != state || next == State.FREE)) {
            var head = worldPosition.above();
            var cap = PowerCableBlock.loaded(server, head);
            if (cap != null && cap.getBlock() instanceof DispatchMastBlock)
                DispatchMastBlock.reset(server, head, cap);
        }
        boolean notify = reading != signal;
        if (!notify && state == next && count == progress && !force) return;
        state = next;
        progress = count;
        signal = reading;
        publish(server, notify);
    }

    private void publish(ServerLevel server, boolean notify) {
        if (!live(server)) return;
        server.blockEntityChanged(worldPosition);
        var block = getBlockState();
        server.sendBlockUpdated(worldPosition, block, block, Block.UPDATE_CLIENTS);
        if (notify) ComparatorOutput.updateTransport(server, worldPosition, block.getBlock());
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        if (visit != null) visit.write(out);
        out.putInt("step", dial);
        out.store("sample", ItemStack.OPTIONAL_CODEC, sample);
        out.putInt("traction", wallet);
        out.putInt("freight", progress);
        out.putInt("signal", signal);
        out.putString("state", state.name());
        out.putBoolean("forward", outward);
        if (flexible) out.putBoolean("short_return", true);
        out.putLong("moved", moved);
        out.store("stamp", ItemStack.OPTIONAL_CODEC, badge);
        if (received != null) {
            out.putLong("wagon1", received.getMostSignificantBits());
            out.putLong("wagon2", received.getLeastSignificantBits());
        }
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        visit = RailVisit.read(in);
        dial = RailBill.clamp(in.getIntOr("step", RailBill.DEFAULT));
        sample = in.read("sample", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        wallet = Math.clamp(in.getIntOr("traction", 0), 0, RailBill.JOULES);
        progress = Math.clamp(in.getIntOr("freight", 0), 0, 1728);
        signal = Math.clamp(in.getIntOr("signal", 0), 0, 15);
        outward = in.getBooleanOr("forward", false);
        flexible = in.getBooleanOr("short_return", false);
        moved = in.getLongOr("moved", -1);
        badge = in.read("stamp", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        try {
            state = State.valueOf(in.getStringOr("state", "RAIL"));
        } catch (IllegalArgumentException invalid) {
            state = State.RAIL;
        }
        long most = in.getLongOr("wagon1", 0), least = in.getLongOr("wagon2", 0);
        received = most != 0 || least != 0 ? new UUID(most, least) : null;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = saveCustomOnly(registries);
        tag.remove("wagon1");
        tag.remove("wagon2");
        RailVisit.redact(tag);
        return tag;
    }
}
