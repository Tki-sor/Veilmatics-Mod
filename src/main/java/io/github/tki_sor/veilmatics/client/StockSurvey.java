package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.AlloyFurnaceBlock;
import io.github.tki_sor.veilmatics.server.BeltCrown;
import io.github.tki_sor.veilmatics.server.CellEnvelope;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.server.CasingDie;
import io.github.tki_sor.veilmatics.server.CasingPressBlock;
import io.github.tki_sor.veilmatics.server.RollStandBlock;
import io.github.tki_sor.veilmatics.server.ConveyorGeometry;
import io.github.tki_sor.veilmatics.server.DemandFeederBlock;
import io.github.tki_sor.veilmatics.server.DemandFeederEntity;
import io.github.tki_sor.veilmatics.server.FreightGateBlock;
import io.github.tki_sor.veilmatics.server.FreightGateEntity;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.RestockGaugeBlock;
import io.github.tki_sor.veilmatics.server.RestockGaugeEntity;
import io.github.tki_sor.veilmatics.server.RestockReceipt;
import io.github.tki_sor.veilmatics.server.SpurArmBlock;
import io.github.tki_sor.veilmatics.server.StockInlets;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.WorksCrateBlock;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/// A receiving-bay sightline, not a second network. Follow only dedicated
/// physical lanes; an intervening selector makes the destination uncertain.
public final class StockSurvey extends StockInlets<ClientLevel> {
    private static final int MINT = 0xff72e6c5, COPPER = 0xffffb567;
    public record Count(Item item, int target, int received, int due, boolean stopped, @Nullable RestockReceipt kit) {}
    private record Link(Vec3 from, Vec3 to, int ink) {}
    private static WeakReference<RestockGaugeEntity> probe = new WeakReference<>(null);
    private static WeakReference<ClientLevel> world = new WeakReference<>(null);
    private static @Nullable StockSurvey last;
    private static long until;

    private final long time;
    private final BlockPos bay;
    private final Item sample;
    private final List<Link> links = new ArrayList<>();
    private final Vec3[] joins = new Vec3[DemandFeederEntity.REACH + 1];
    private int visited;
    private final boolean sound;
    private final boolean[] dock = new boolean[DemandFeederEntity.REACH + 1];

    private StockSurvey(ClientLevel level, BlockPos at, Item item) {
        time = level.getGameTime();
        bay = at.immutable();
        sample = item;
        joins[0] = Vec3.atCenterOf(bay);
        var block = PowerCableBlock.loaded(level, bay);
        sound = block != null && WorksCrateBlock.accepts(block) && scan(level, bay, null, true, 1);
    }

    public static boolean available() { return reading() != null; }

    private static @Nullable RestockGaugeEntity reading() {
        var level = Minecraft.getInstance().level;
        var meter = probe.get();
        if (level == null || meter == null || level != meter.getLevel() || meter.isRemoved()
                || level.getGameTime() > until || !ChunkView.loaded(level, meter.getBlockPos())
                || level.getBlockEntity(meter.getBlockPos()) != meter || !meter.linked() || meter.item() == Items.AIR)
            return null;
        return meter;
    }

    public static @Nullable Count measured() {
        var meter = reading();
        return meter == null ? null : new Count(meter.item(), meter.goal(), meter.received(), meter.due(), meter.stopped(), meter.tally());
    }

    static void draw(ClientLevel level, BlockPos at, BlockState state, boolean measuring) {
        var item = Items.AIR;
        if (level.getBlockEntity(at) instanceof RestockGaugeEntity meter) {
            item = meter.item();
            if (measuring) {
                if (probe.get() != meter) probe = new WeakReference<>(meter);
                until = level.getGameTime() + 1200;
            }
        }
        var face = state.getValue(RestockGaugeBlock.FACING);
        var bin = at.relative(face);
        var trail = last;
        if (trail == null || world.get() != level || !trail.bay.equals(bin) || trail.sample != item
                || level.getGameTime() - trail.time >= 8 || level.getGameTime() < trail.time) {
            if (world.get() != level) world = new WeakReference<>(level);
            last = trail = new StockSurvey(level, bin, item);
        }
        if (bin.getY() <= WorkshopCutaway.ceiling() && ChunkView.loaded(level, bin)) {
            int ink = trail.sound && !trail.links.isEmpty() ? MINT : COPPER;
            Gizmos.cuboid(new AABB(bin).deflate(.035), GizmoStyle.strokeAndFill(ink, 1.5F, 0)).setAlwaysOnTop();
        }
        for (var link : trail.links) {
            if (Math.max(link.from.y, link.to.y) > WorkshopCutaway.ceiling()+1.) continue;
            var a = link.from.lerp(link.to, .12);
            var b = link.from.lerp(link.to, .78);
            Gizmos.line(a, b, 0xb812232b, 3.25F).setAlwaysOnTop();
            Gizmos.arrow(a, b, link.ink, 1.5F).setAlwaysOnTop();
        }
    }

    @Override protected boolean segment(ClientLevel level, BlockPos pos, Direction flow, boolean up, boolean here, int depth) {
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null) return true;
        var next = joins[depth - 1];
        if (!pointsAlong(state, flow, up)) {
            // A feeder needs at least one belt; a freight gate may unload
            // against the side of the barrel itself. Neither feeds a drop.
            if (up || !flow.getAxis().isHorizontal() || depth > 1 && !dock[depth - 1]) return true;
            if (state.getBlock() instanceof AlloyFurnaceBlock && depth < DemandFeederEntity.REACH
                    && level.getBlockEntity(pos) instanceof ProcessBuffer furnace) {
                var front = state.getValue(AlloyFurnaceBlock.FACING);
                int ports = furnace.outlets();
                if (CellEnvelope.port(front, flow) != Port.product(ports)) return true;
                for (var side : Direction.Plane.HORIZONTAL) {
                    if (side == flow || CellEnvelope.port(front, side) != Port.residue(ports)) continue;
                    var inlet = pos.relative(side);
                    var belt = PowerCableBlock.loaded(level, inlet);
                    if (belt == null || !pointsAlong(belt, side.getOpposite(), false)
                            || ConveyorGeometry.slope(belt) != TransportBlock.Slope.FLAT) return true;
                    if (++visited > LIMIT) return false;
                    dock[depth] = true;
                    joins[depth] = Vec3.atCenterOf(pos);
                    int before = links.size();
                    if (!segment(level, inlet, side.getOpposite(), false, here, depth + 1)) return false;
                    if (links.size() > before) {
                        boolean held = !ChunkView.loaded(level, pos, 1) || level.hasNeighborSignal(pos)
                                || furnace.mode() == ProcessBuffer.JAMMED;
                        links.add(new Link(joins[depth], next, held ? COPPER : MINT));
                    }
                    break;
                }
                return true;
            }
            boolean caution;
            if (depth > 1 && state.getBlock() instanceof DemandFeederBlock
                    && state.getValue(DemandFeederBlock.FACING) == flow
                    && level.getBlockEntity(pos) instanceof DemandFeederEntity feeder) {
                caution = switch (feeder.phase()) {
                    case BRAKE, CLOSED, RACK, SHORT, STRAY, LINE, DOCK, DRIVE -> true;
                    default -> false;
                };
            } else if (state.getBlock() instanceof FreightGateBlock
                    && level.getBlockEntity(pos) instanceof FreightGateEntity gate && gate.face() == flow
                    && (sample == Items.AIR || gate.sample() == Items.AIR || gate.sample() == sample)) {
                caution = gate.blocked();
            } else if (depth > 1 && state.getBlock() instanceof TransportBlock.Belt
                    && SpurArmBlock.connected(PowerCableBlock.loaded(level, BlockPos.containing(next)), flow)) {
                var head = PowerCableBlock.loaded(level, pos.above());
                if (head == null || !SpurArmBlock.sampling(head) || !SpurArmBlock.sideTo(head, flow)) return true;
                caution = !ChunkView.loaded(level, pos.above(), 1) || level.hasNeighborSignal(pos.above());
            } else return true;
            links.add(new Link(Vec3.atCenterOf(pos), next, caution ? COPPER : MINT));
            return true;
        }
        if (depth > DemandFeederEntity.REACH) return true;
        if (++visited > LIMIT) return false;
        var slope = ConveyorGeometry.slope(state);
        if (slope != TransportBlock.Slope.FLAT && !level.isEmptyBlock(pos.above())) return true;
        var head = BeltCrown.head(level, pos, state);
        boolean pause = false;
        if (head != null) {
            if (!(head.getBlock() instanceof RollStandBlock)
                    && !(head.getBlock() instanceof CasingPressBlock
                        && level.getBlockEntity(pos.above()) instanceof CasingDie die && die.source() != Items.AIR)) return true;
            pause = !ChunkView.loaded(level, pos.above(), 1) || level.hasNeighborSignal(pos.above());
        }
        dock[depth] = flow.getAxis().isHorizontal() && slope != TransportBlock.Slope.DOWN;
        var at = Vec3.atBottomCenterOf(pos).add(0, slope == TransportBlock.Slope.FLAT ? .55 : .98, 0);
        joins[depth] = at;
        int before = links.size();
        if (!scan(level, pos, state, here, depth + 1)) return false;
        if (links.size() > before) links.add(new Link(at, next, pause ? COPPER : MINT));
        return true;
    }
}
