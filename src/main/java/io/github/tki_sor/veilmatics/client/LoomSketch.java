package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.WorkshopPlan.Cell;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Status;
import io.github.tki_sor.veilmatics.server.Conduits;
import io.github.tki_sor.veilmatics.server.LoomGeometry;
import io.github.tki_sor.veilmatics.server.LoomOrder;
import io.github.tki_sor.veilmatics.server.LoomHarness;
import io.github.tki_sor.veilmatics.server.RackGauge;
import io.github.tki_sor.veilmatics.server.LoomPart;
import io.github.tki_sor.veilmatics.server.LoomPart.Kind;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/// A cable tray has a single datum across the *whole* stroke. The nine
/// points are a picking guide, not nine abstract networks or storage slots.
record LoomSketch(Level world, List<BlockPos> path, Kind kind, Direction along,
                  int snap, int choices, int need, int adjustments, int available, List<LoomPart> parts,
                  List<Cell> cells, long sample, long survey, boolean clear, boolean inReach,
                  LoomHarness.@Nullable Plan bundle, List<Integer> demand, List<Integer> stock) {
    private static final Kind[] KINDS = Kind.values();

    static @Nullable Kind kind(ItemStack stack) {
        if (stack.isEmpty() || !stack.isComponentsPatchEmpty()) return null;
        for (var kind : KINDS) if (stack.is(kind.item())) return kind;
        return null;
    }

    static Direction direction(BlockPos from, BlockPos to) {
        if (to.getY() != from.getY()) return to.getY() > from.getY() ? Direction.UP : Direction.DOWN;
        if (to.getX() != from.getX()) return to.getX() > from.getX() ? Direction.EAST : Direction.WEST;
        return to.getZ() > from.getZ() ? Direction.SOUTH : Direction.NORTH;
    }

    static int axisMask(Direction dir) { return 1 << dir.ordinal() | 1 << dir.getOpposite().ordinal(); }

    static int arms(List<BlockPos> run, int i, Direction along) {
        if (run.size() == 1) return axisMask(along);
        var p = run.get(i);
        if (i == 0) return axisMask(direction(p, run.get(1)));
        if (i == run.size() - 1) return axisMask(direction(p, run.get(i - 1)));
        return 1 << direction(p, run.get(i - 1)).ordinal() | 1 << direction(p, run.get(i + 1)).ordinal();
    }

    static LoomPart guide(Kind kind, Direction along, int slot, int exits) {
        int u = 3 + Math.floorMod(slot, 3) * 5, v = 3 + slot / 3 * 5;
        return switch (along.getAxis()) {
            case X -> new LoomPart(0, kind, 8, v, u, exits, 0, 63, 63, true);
            case Y -> new LoomPart(0, kind, u, 8, v, exits, 0, 63, 63, true);
            case Z -> new LoomPart(0, kind, u, v, 8, exits, 0, 63, 63, true);
        };
    }

    static Vec3 center(BlockPos p, LoomPart part) {
        return Vec3.atLowerCornerOf(p).add(LoomGeometry.centre(part).scale(1/16d));
    }

    /// Closest point in the projected cross-section, not the screen corner.
    /// This also works for vertical runs and at an arbitrary camera bearing.
    static int underCursor(BlockPos p, Direction axis, Kind kind, Vec3 from, Vec3 ray) {
        int slot = 4;
        double nearest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < 9; i++) {
            var vector = center(p, guide(kind, axis, i, axisMask(axis))).subtract(from);
            double d = vector.distanceToSqr(ray.scale(vector.dot(ray)));
            if (d < nearest) {
                slot = i;
                nearest = d;
            }
        }
        return slot;
    }

    static int supply(Minecraft mc, Kind kind) {
        if (mc.player.hasInfiniteMaterials()) return Integer.MAX_VALUE;
        int stock = 0;
        var inv = mc.player.getInventory();
        for (int i = 0; i < 36; i++) {
            var stack = inv.getItem(i);
            if (kind(stack) == kind) stock += stack.getCount();
        }
        var off = mc.player.getOffhandItem();
        return kind(off) == kind ? stock + off.getCount() : stock;
    }

    static LoomSketch survey(Minecraft mc, @Nullable LoomSketch prior, List<BlockPos> run, Kind kind,
                             Direction along, int snap) {
        var level = mc.level;
        int count = supply(mc, kind);
        long now = level.getGameTime();
        boolean unchanged = prior != null && level == prior.world && kind == prior.kind && along == prior.along
                && prior.path.equals(run) && now >= prior.sample && now - prior.sample < 4;
        boolean pull = snap < 0 && run.size() > 1 && LoomHarness.equipped(mc.player);
        var gauge = pull ? RackGauge.read(mc.player.getOffhandItem()) : null;
        if (unchanged && prior.snap == snap) {
            if (!pull && prior.bundle == null && prior.available == count) return prior;
            if (pull && prior.bundle != null && prior.stock.equals(balance(mc))
                    && java.util.Objects.equals(prior.bundle.gauge(),gauge)) return prior;
        }
        var path = List.copyOf(run);
        boolean connected = LoomOrder.continuous(path);
        for (var p : path)
            if (!level.isInWorldBounds(p) || !level.getWorldBorder().isWithinBounds(p) || !ChunkView.loaded(level, p)) {
                connected = false;
                break;
            }
        if (connected && pull) {
            var plan = LoomHarness.quote(level,path,kind,gauge);
            if (plan != null) return surveyRack(mc,path,kind,along,now,plan);
        }
        var parts = connected ? Conduits.route(level, path, kind, along, snap) : List.<LoomPart>of();
        boolean legal = !parts.isEmpty() && parts.size() == path.size();
        int choices = 0;
        // Only the precision tool needs the rest of the palette. A change
        // of the selected peg can reuse the validity of an unchanged guide.
        if (snap >= 0 && connected) {
            if (unchanged && prior.snap >= 0) choices = prior.choices;
            else for (int i = 0; i < 9; i++)
                if (i == snap ? legal : Conduits.route(level, path, kind, along, i).size() == path.size()) choices |= 1 << i;
        }
        var preview = new ArrayList<Cell>(path.size());
        var pieces = new ArrayList<LoomPart>(path.size());
        var state = ((BlockItem) kind.item()).getBlock().defaultBlockState();
        int need = 0, adjustments = 0;
        boolean marked = false, inReach = true;
        var reach = LoomOrder.previewReach(mc.player);
        for (int i = 0; i < path.size(); ++i) {
            var p = path.get(i);
            var part = legal ? parts.get(i) : guide(kind, along, snap < 0 ? 4 : snap, arms(path, i, along));
            boolean old = legal && part.id() > 0;
            boolean changed = old && !Conduits.preview(level,p).contains(part);
            if (!old) ++need;
            else if (changed) ++adjustments;
            boolean blocked = !connected || !legal && !Conduits.fits(level, p, part);
            marked |= blocked;
            var status = blocked ? Status.BLOCKED : !reach.test(p) ? Status.FAR
                    : old && !changed ? Status.BUILT : need > count ? Status.MISSING : Status.READY;
            if (status == Status.FAR) inReach = false;
            pieces.add(part);
            preview.add(new Cell(p, state, status));
        }
        // A turn can fail continuity even if every single length would fit.
        if (!legal && !marked) for (int i = 0; i < path.size(); i++)
            preview.set(i, new Cell(path.get(i), state, Status.BLOCKED));
        return new LoomSketch(level, path, kind, along, snap, choices, need, adjustments, count,
                List.copyOf(pieces), List.copyOf(preview), unchanged ? prior.sample : now,
                legal ? LoomOrder.runStamp(level, path, parts) : 0L, legal, inReach,null,List.of(),List.of());
    }

    private static List<Integer> balance(Minecraft mc) {
        return perService(k -> supply(mc, k));
    }

    /// The bill and inventory must use the same enum order as the saved template.
    /// A three-service plan still has a fourth, zero-cost control row.
    static List<Integer> perService(java.util.function.ToIntFunction<Kind> amount) {
        var values = new ArrayList<Integer>(KINDS.length);
        for (var kind : KINDS) values.add(amount.applyAsInt(kind));
        return List.copyOf(values);
    }

    private static LoomSketch surveyRack(Minecraft mc, List<BlockPos> path, Kind kind, Direction along,
                                          long now, LoomHarness.Plan plan) {
        var stock = balance(mc);
        var counts = new int[KINDS.length];
        var preview = new ArrayList<Cell>();
        var lead = new ArrayList<LoomPart>();
        var reach = LoomOrder.previewReach(mc.player);
        var state = ((BlockItem) kind.item()).getBlock().defaultBlockState();
        boolean inReach = true;
        int need = 0;
        for (int i = 0; i < path.size(); ++i) {
            var pos = path.get(i);
            var row = plan.rows().get(i);
            int old = need;
            boolean available = true;
            for (var line : row) if (line.id() == 0) {
                int k = line.kind().ordinal();
                if (++counts[k] > stock.get(k)) available = false;
                ++need;
            }
            var status = i == plan.clash() ? Status.BLOCKED : !reach.test(pos) ? Status.FAR
                    : old == need ? Status.BUILT : !available ? Status.MISSING : Status.READY;
            inReach &= status != Status.FAR;
            preview.add(new Cell(pos,state,status));
            lead.add(row.getFirst());
        }
        int bought = 0;
        for (int k=0; k<counts.length; ++k) bought += Math.min(stock.get(k),counts[k]);
        return new LoomSketch(mc.level,path,kind,along,-1,0,need,0,bought,List.copyOf(lead),
                List.copyOf(preview),now,plan.stamp(),plan.clash()<0,inReach,plan,
                perService(k -> counts[k.ordinal()]),stock);
    }

    /// Opening two existing end fittings is a real operation, not a new length.
    /// An unchanged line remains a no-op even if the player has spare stock.
    static boolean canApply(boolean clear, boolean inReach, int need, int adjustments, int available) {
        return clear && inReach && (need > 0 || adjustments > 0) && need <= available;
    }

    boolean ready() { return canApply(clear,inReach,need,adjustments,available); }

    boolean same(@Nullable LoomSketch other) {
        return other != null && kind == other.kind && snap == other.snap && along == other.along
                && (bundle == null) == (other.bundle == null) && survey == other.survey && adjustments == other.adjustments && clear == other.clear && path.equals(other.path) && parts.equals(other.parts) && cells.equals(other.cells);
    }
}
