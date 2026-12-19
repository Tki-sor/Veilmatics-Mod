package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;

import io.github.tki_sor.veilmatics.server.ModuleDrawing.Part;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import io.github.tki_sor.veilmatics.simulation.AssemblyClock;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.FeedLimit;
import io.github.tki_sor.veilmatics.simulation.press.RollPass;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/// Read a captured, server-authored module, not a client's proposed geometry
/// or the contents of its original bins. Rotation preserves all relative links.
public final class ModuleForecast {
    /// Indices refer to the drawing. materialId == 0 is a mixed feed cut;
    /// limiting marks one contributing throat, not necessarily the only one.
    public record Line(int terminal, int limiting, int materialId, int itemId, int ratedMilli, int ceilingMilli) {}

    /// Fronts which draw the same part from one identifiable press use its
    /// minutes once. A blocked branch may yield all of the flow to its sibling;
    /// this describes a combined ceiling, not a promised split per machine.
    public record Bottleneck(List<Line> stations, int ratedMilli, int ceilingMilli) {
        public Line first() { return stations.getFirst(); }
        public boolean shared() { return stations.size() > 1; }
        public boolean outlet() { return first().itemId() == first().materialId(); }
    }

    private record Supply(int source, int product, int material) {}

    public static List<Bottleneck> group(List<Line> lines, IntPredicate press) {
        var sources = new LinkedHashMap<Supply, List<Line>>();
        for (var line : lines) {
            // Only a proved single-source cut through a splitter may point
            // back to a press. Mixed feeds keep their own downstream mark.
            int key = line.materialId() > 0 && press.test(line.limiting())
                    ? line.limiting() : -1 - line.terminal();
            var source = new Supply(key, line.itemId(), line.materialId());
            sources.computeIfAbsent(source, unused -> new ArrayList<>()).add(line);
        }
        var result = new ArrayList<Bottleneck>(sources.size());
        for (var set : sources.values()) {
            int rated = 0, best = 0;
            for (var line : set) {
                rated += line.ratedMilli();
                // The most efficient mould bounds the whole stream even
                // when two compatible variants use different ratios.
                best = Math.max(best, line.ceilingMilli());
            }
            result.add(new Bottleneck(List.copyOf(set), rated, best));
        }
        return List.copyOf(result);
    }

    private static final Direction[] SIDES = Direction.values();
    private static final int MINUTE = 60_000 * Electrical.TICKS_PER_SECOND;
    private final List<Part> parts;
    private final Map<BlockPos, Integer> at = new HashMap<>();

    private final Map<Integer, Rolling> rollers;

    private ModuleForecast(List<Part> parts, Map<Integer, Rolling> rollers) {
        this.parts = parts;
        this.rollers = rollers;
        for (int i = 0; i < parts.size(); i++) at.put(parts.get(i).offset(), i);
    }

    static List<Line> evaluate(ServerLevel level, ModuleDrawing group) {
        var map = new ModuleForecast(group.parts, group.rollers);
        var limits = new ArrayList<Line>();
        for (int i = 0; i < map.parts.size(); i++) {
            var jig = map.parts.get(i);
            var roll = group.rollers.get(i);
            if (roll != null) {
                var limit = roll.limit(i, jig);
                if (limit != null) limits.add(limit);
                continue;
            }
            if (!(jig.shape().getBlock() instanceof JigTableBlock) || jig.ports() == null) continue;
            var line = map.assembly(level, i, jig);
            var discharge = map.slide(i, jig);
            if (discharge != null && (line == null || discharge.ceilingMilli() < line.ceilingMilli()))
                line = discharge;
            if (line != null) limits.add(line);
        }
        return List.copyOf(limits);
    }

    /// The hand-off itself takes a stroke per extra unit. Do not charge
    /// a store this delay, or assume a belt on an unselected external port.
    private @Nullable Line slide(int index, Part jig) {
        var side = jig.ports().side(PRODUCT);
        var end = at.get(jig.offset().relative(side));
        if (end == null) return null;
        var part = parts.get(end);
        boolean wings = part.shape().getBlock() instanceof TwinOutfeedBlock && part.ports() != null
                && part.ports().side(FEED) == side.getOpposite();
        if (!wings && (!side.getAxis().isHorizontal() || !(part.shape().getBlock() instanceof TransportBlock.Belt)
                || !ConveyorGeometry.takesFromMachine(part.shape(), part.offset(), jig.offset(),
                TransportBlock.output(part.shape()).getOpposite()))) return null;
        var note = jig.note();
        int batch = AssemblyModules.batchSize(note);
        if (batch < 2) return null;
        var nominal = ModuleDemand.read(jig.shape(), note);
        if (nominal.itemId() <= 0) return null;
        // Both wings return before the die's next unpaid release stroke.
        int visits = wings ? Math.ceilDiv(batch, 2) : batch;
        int ticks = AssemblyClock.dispatchTicks(AssemblyModules.paired(note), visits, true);
        int rate = Math.ceilDiv(MINUTE * batch, ticks);
        return rate >= nominal.milliItemsPerMinute() ? null
                : new Line(index, end, nominal.itemId(), nominal.itemId(), nominal.milliItemsPerMinute(), rate);
    }

    private @Nullable Line assembly(ServerLevel level, int index, Part jig) {
        var note = jig.note();
        var demand = ModuleDemand.read(jig.shape(), note);
        if (demand.itemId() <= 0 || demand.milliItemsPerMinute() <= 0
                || note.ids().size() != 1 && note.ids().size() != PickSheet.AREA + 1) return null;
        Item[] exact = null;
        if (note.ids().size() > 1) {
            exact = new Item[PickSheet.AREA];
            for (int i = 0; i < exact.length; i++) exact[i] = AssemblyModules.item(note, i + 1);
        }
        var die = JigPattern.find(level, AssemblyModules.item(note, 0), exact);
        if (die == null || die.amount() != AssemblyModules.batchSize(note)) return null;

        Part bed = jig;
        var sides = EnumSet.allOf(Direction.class);
        if (AssemblyModules.paired(note)) {
            var face = jig.ports().side(FEED);
            var mate = at.get(jig.offset().relative(face));
            if (mate == null) return null;
            bed = parts.get(mate);
            if (!(bed.shape().getBlock() instanceof LocatorTableBlock) || !sends(bed, face.getOpposite())) return null;
            var ports = bed.ports();
            if (ports == null) return null;
            sides = EnumSet.of(ports.side(FEED), ports.side(REAGENT), ports.side(MEDIUM));
        }
        var lanes = new ArrayList<Lane>(sides.size());
        for (var side : sides) {
            var inlet = source(bed.offset(), side);
            if (inlet == null) {
                if ((bed.links() & ModuleRule.bit(side)) != 0) return null; // unquoted external feed
                continue;
            }
            var lane = lane(inlet, side);
            if (lane != null) lanes.add(lane);
            else if (bed != jig || mayFeed(parts.get(inlet), side.getOpposite())) return null;
        }
        if (lanes.isEmpty()) return null;
        int recipe = 0;
        for (int i = 0; i < PickSheet.AREA; i++) if (!die.empty(i)) recipe |= 1 << i;
        if (recipe == 0) return null;
        var feeds = new FeedLimit.Channel[lanes.size()];
        for (int i = 0; i < feeds.length; i++) feeds[i] = lanes.get(i).offer(die, recipe);
        var cut = FeedLimit.measure(recipe, die.amount(), demand.milliItemsPerMinute(), feeds);
        if (cut.channels() == 0 || cut.ceiling() <= 0) return null;
        int marker = Integer.numberOfTrailingZeros(cut.channels());
        for (int i = marker + 1; i < lanes.size(); i++) {
            if ((cut.channels() & 1 << i) != 0 && lanes.get(i).rate < lanes.get(marker).rate) marker = i;
        }
        int material = 0;
        for (int k = cut.pockets(); k != 0; k &= k - 1) {
            int id = Item.getId(die.icon(Integer.numberOfTrailingZeros(k)));
            if (material != 0 && id != material) { material = 0; break; }
            material = id;
        }
        var chosen = lanes.get(marker);
        boolean exclusive = material != 0 && Integer.bitCount(cut.channels()) == 1;
        int throat = chosen.split >= 0 && !exclusive ? chosen.split : chosen.index;
        return new Line(index, throat, material, demand.itemId(),
                demand.milliItemsPerMinute(), cut.ceiling());
    }

    private record Lane(int index, int rate, Item filter, int pocket, int split) {
        Lane(int index, int rate, Item filter, int pocket) {
            this(index, rate, filter, pocket, -1);
        }

        FeedLimit.Channel offer(JigPattern die, int recipe) {
            int slots = pocket < 0 ? recipe : recipe & 1 << pocket;
            if (filter != Items.AIR) {
                var sample = filter.getDefaultInstance();
                for (int k = slots; k != 0; k &= k - 1) {
                    int slot = Integer.numberOfTrailingZeros(k);
                    if (!die.fits(slot, sample)) slots &= ~(1 << slot);
                }
            }
            return new FeedLimit.Channel(rate, slots);
        }

        Lane through(int at, int limit) {
            return limit >= rate ? this : new Lane(at, limit, filter, pocket);
        }

        Lane supplied(int at, int limit, Item item) {
            return new Lane(rate <= limit ? index : at, Math.min(rate, limit),
                    filter == Items.AIR ? item : filter, pocket);
        }
    }

    private static boolean sends(Part part, Direction face) {
        return part.ports() != null && part.ports().type().roles().contains(PRODUCT)
                && part.ports().side(PRODUCT) == face;
    }

    private static boolean mayFeed(Part part, Direction toward) {
        return part.shape().getBlock() instanceof TransportBlock || sends(part, toward)
                || part.shape().getBlock() instanceof TwinOutfeedBlock && part.ports() != null
                && part.ports().side(BYPRODUCT) == toward
                || part.shape().is(net.minecraft.world.level.block.Blocks.HOPPER);
    }

    /// An uphill belt is one block below the socket. Do not cross-connect to a
    /// level run on the floor underneath a viaduct.
    private @Nullable Integer source(BlockPos target, Direction side) {
        var from = target.relative(side);
        var neighbor = at.get(from);
        if (neighbor != null || !side.getAxis().isHorizontal()) return neighbor;
        var below = at.get(from.below());
        if (below == null) return null;
        var state = parts.get(below).shape();
        return state.getBlock() instanceof TransportBlock.Belt
                && ConveyorGeometry.slope(state) == Slope.UP
                && TransportBlock.output(state) == side.getOpposite() ? below : null;
    }

    /// A direct pickup and an arm discovered upstream must use the same
    /// installed cycle, not a second clock local to either traversal.
    static int armRate(Part arm) {
        return MINUTE / AssemblyClock.armTicks(AssemblyModules.fastGrip(arm.note()));
    }

    private @Nullable Lane lane(int index, Direction side) {
        var first = parts.get(index);
        Lane bound;
        if (first.shape().getBlock() instanceof PickerArmBlock && sends(first, side.getOpposite())) {
            bound = new Lane(index, armRate(first), AssemblyModules.item(first.note(), 0), first.note().number(1, -1));
            side = first.ports().side(FEED);
            var entry = at.get(first.offset().relative(side));
            if (entry == null) return bound;
            index = entry;
        } else bound = new Lane(index, Integer.MAX_VALUE, Items.AIR, -1);
        return trace(index, side, bound, true);
    }

    /// A plain splitter can be traced through its back only if the vertical
    /// inlets are empty of alternative transport and inside the same drawing.
    /// Descend at most once: no recursion through arbitrary factories or loops.
    private Lane branch(int index, Part splitter, Direction read, Lane lower) {
        var front = TransportBlock.output(splitter.shape());
        if (!SplitIndex.opens(splitter.note().number(1), front, read.getOpposite())) return lower;
        var rear = front.getOpposite();
        if (!read.getAxis().isHorizontal() || read == front || !splitter.note().ids().isEmpty()
                || (splitter.links() & (ModuleRule.bit(rear) | ModuleRule.bit(Direction.UP)
                | ModuleRule.bit(Direction.DOWN))) != 0) return lower;
        for (var side : new Direction[]{Direction.UP, Direction.DOWN}) {
            var other = at.get(splitter.offset().relative(side));
            if (other != null && mayFeed(parts.get(other), side.getOpposite())) return lower;
        }
        var feed = at.get(splitter.offset().relative(rear));
        if (feed == null) return lower;
        var head = parts.get(feed).shape();
        if (!(head.getBlock() instanceof TransportBlock.Belt) || TransportBlock.output(head) != front
                || ConveyorGeometry.slope(head) != Slope.FLAT) return lower;
        var press = trace(feed, rear, lower, false);
        if (press == null || !(parts.get(press.index).shape().getBlock() instanceof MechanicalPressBlock))
            return lower;
        return new Lane(press.index, press.rate, press.filter, press.pocket, index);
    }

    /// A clip-on fork has no second source. Its side lane may consume the
    /// full feed if the straight line stops, but the pair still share one
    /// upstream press. Match the exact bed and direction used at hand-off.
    private boolean spur(Part upstream, Direction flow, BlockPos target) {
        if (!upstream.offset().relative(flow).equals(target)) return false;
        var clamp = at.get(upstream.offset().above());
        if (clamp == null) return false;
        var head = parts.get(clamp).shape();
        return SpurArmBlock.sideTo(head, flow) && SpurArmBlock.fits(head, upstream.shape());
    }

    /// A recipe inferred only from a copied inlet stencil. No live item,
    /// work-in-progress or power state enters the forecast.
    record Rolling(Item feed, Item product, int limiting, int milli) {
        ModuleDemand rating(Part part) {
            return ModuleDemand.roll(part.note(), product);
        }

        @Nullable Line limit(int terminal, Part part) {
            var rate = rating(part);
            return milli >= rate.milliItemsPerMinute() ? null
                    : new Line(terminal, limiting, Item.getId(feed), rate.itemId(), rate.milliItemsPerMinute(), milli);
        }
    }

    static Map<Integer, Rolling> rollers(List<Part> parts) {
        if (parts.stream().noneMatch(part -> part.shape().getBlock() instanceof RollStandBlock)) return Map.of();
        var model = new ModuleForecast(parts, Map.of());
        var result = new HashMap<Integer, Rolling>();
        for (int i = 0; i < parts.size(); i++) {
            var start = parts.get(i);
            if (!BeltCrown.goodBed(start.shape()) || start.note().ids().isEmpty()) continue;
            var stock = model.at.get(start.offset().relative(TransportBlock.output(start.shape()).getOpposite()));
            if (stock == null || !TransportBlockEntity.storeMouth(parts.get(stock).shape())) continue;
            var item = AssemblyModules.item(start.note(), 0);
            if (item != Items.AIR) model.followStrip(result, stock, i, item);
        }
        return Map.copyOf(result);
    }

    /// Trace the stamped stock forward. Only the pickup belt spends an
    /// extra operation pulling from storage; consecutive stands overlap.
    private void followStrip(Map<Integer, Rolling> result, int previous, int index, Item item) {
        int rate = Integer.MAX_VALUE, marker = index;
        for (int step = 0; step < parts.size(); step++) {
            var cell = parts.get(index);
            var state = cell.shape();
            if (!(state.getBlock() instanceof TransportBlock.Belt)) return;
            var output = TransportBlock.output(state);
            var feed = inlet(cell, output.getOpposite());
            if (feed == null || feed.index != previous) return;
            var head = at.get(cell.offset().above());
            var headState = head == null ? null : parts.get(head).shape();
            if (headState != null && headState.getBlock() instanceof RollStandBlock
                    && RollStandBlock.product(headState,item.getDefaultInstance()) != null
                    && (!RollStandBlock.fits(headState,state) || !io.github.tki_sor.veilmatics.simulation.MillTooling.fitsRolls(
                            headState.getValue(RollStandBlock.LIFTED),headState.getValue(RollStandBlock.FINISH)))) return;
            var made = headState != null && headState.getBlock() instanceof RollStandBlock
                    && RollStandBlock.fits(headState, state)
                    ? RollStandBlock.product(headState, item.getDefaultInstance()) : null;
            boolean fast = state.getValue(TransportBlock.UPGRADED);
            int ticks = made == null ? TransportBlock.interval(state) * (step == 0 ? 2 : 1)
                    : step == 0 ? RollPass.cribTicks(fast) : RollPass.ticks(fast);
            if (MINUTE / ticks < rate) {
                rate = MINUTE / ticks;
                marker = made == null || step == 0 ? index : head;
            }
            if (made != null) {
                result.put(head, new Rolling(item, made, marker, rate));
                item = made;
            }
            var next = at.get(ConveyorGeometry.outlet(cell.offset(), output, ConveyorGeometry.slope(state)));
            if (next == null) return;
            previous = index;
            index = next;
        }
    }

    private record Feed(int index, Direction side) {}

    private @Nullable Feed inlet(Part cell, Direction side) {
        var state = cell.shape();
        var output = side.getOpposite();
        // Follow only unambiguous feeders. At a merge retain the downstream
        // belt limit; neither branch's filter can constrain the other branch.
        if ((cell.links() & ~ModuleRule.bit(output)) != 0) return null;
        var entry = ConveyorGeometry.slope(state) == Slope.DOWN ? cell.offset().above() : cell.offset();
        Integer incoming = null;
        Direction read = side;
        for (var face : SIDES) {
            if (face == output) continue;
            var next = source(entry, face);
            if (next == null) continue;
            var upstream = parts.get(next);
            var other = upstream.shape();
            var intake = face;
            if (other.getBlock() instanceof TransportBlock.Belt) {
                var travel = TransportBlock.output(other);
                if (travel != face.getOpposite()) {
                    if (face != side || ConveyorGeometry.slope(state) != Slope.FLAT
                            || !spur(upstream, output, entry)) continue;
                    intake = travel.getOpposite();
                } else if (!ConveyorGeometry.outlet(upstream.offset(), travel,
                        ConveyorGeometry.slope(other)).equals(entry)) continue;
            } else if (!mayFeed(upstream, face.getOpposite())
                    && !(face == side && WorksCrateBlock.accepts(other))) continue;
            if (incoming != null) return null;
            incoming = next;
            read = intake;
        }
        return incoming == null ? null : new Feed(incoming, read);
    }

    private @Nullable Lane trace(int index, Direction side, Lane bound, boolean allowBranch) {
        for (int count = 0; count < parts.size(); count++) {
            var cell = parts.get(index);
            var state = cell.shape();
            var output = side.getOpposite();
            if (!(state.getBlock() instanceof TransportBlock.Belt) || TransportBlock.output(state) != output)
                return bound.rate == Integer.MAX_VALUE ? null : bound;
            bound = bound.through(index, MINUTE / TransportBlock.interval(state));

            if (!rollers.isEmpty()) {
                var head = at.get(cell.offset().above());
                var rolled = head == null ? null : rollers.get(head);
                if (rolled != null) {
                    if (bound.filter != Items.AIR && bound.filter != rolled.product) return null;
                    return bound.supplied(rolled.limiting, rolled.milli, rolled.product);
                }
            }
            var feed = inlet(cell, side);
            if (feed == null) return bound;
            int incoming = feed.index;
            var read = feed.side;
            var upstream = parts.get(incoming);
            if (upstream.shape().getBlock() instanceof TransportBlock.Splitter)
                return allowBranch ? branch(incoming, upstream, read, bound) : bound;
            if (TransportBlockEntity.storeMouth(upstream.shape())) {
                // Only the active pull from a store is screened. A side
                // merger above has already forced an unrestricted estimate.
                int pull = 1_000 * BeltTransfer.itemsPerMinute(state.getValue(TransportBlock.UPGRADED));
                if (cell.note().ids().isEmpty()) return bound.through(index, pull);
                var sample = AssemblyModules.item(cell.note(), 0);
                if (sample == Items.AIR || bound.filter != Items.AIR && bound.filter != sample)
                    return null;
                return bound.supplied(index, pull, sample);
            }
            if (upstream.shape().getBlock() instanceof MechanicalPressBlock) {
                var press = ModuleDemand.read(upstream.shape(), upstream.note());
                if (press.itemId() > 0) {
                    var product = Item.byId(press.itemId());
                    if (bound.filter != Items.AIR && bound.filter != product) return null;
                    return bound.supplied(incoming, press.milliItemsPerMinute(), product);
                }
            }
            if (upstream.shape().getBlock() instanceof PickerArmBlock)
                return bound.supplied(incoming, armRate(upstream), AssemblyModules.item(upstream.note(), 0));
            side = read;
            index = incoming;
        }
        return bound;
    }
}
