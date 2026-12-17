package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.research.ResearchClock;
import io.github.tki_sor.veilmatics.research.ResearchRoute;
import io.github.tki_sor.veilmatics.research.ResearchView;
import io.github.tki_sor.veilmatics.research.ResearchView.Book;
import io.github.tki_sor.veilmatics.research.ResearchView.Meter;
import io.github.tki_sor.veilmatics.research.ResearchView.Status;
import io.github.tki_sor.veilmatics.research.ResearchView.Supply;
import io.github.tki_sor.veilmatics.research.TechTree;
import io.github.tki_sor.veilmatics.research.Technology;
import io.github.tki_sor.veilmatics.server.ResearchNetwork.Action;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.neoforged.neoforge.common.NeoForge;
import org.jspecify.annotations.Nullable;

/// As with the plant's engineering records, dimensions and players share the
/// overworld's knowledge. Only deliveries made by a real analyzer count.
public final class ResearchLedger extends SavedData {
    public static final int SAMPLE_J = ResearchView.SAMPLE_J;
    private static final int VERSION = 2;
    private static final BigInteger LIMIT = BigInteger.valueOf(Integer.MAX_VALUE);
    private static final SavedDataType<ResearchLedger> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "research"),
            () -> new ResearchLedger(Book.EMPTY), Book.CODEC.xmap(ResearchLedger::new, ResearchLedger::book));

    public record Sample(String tech, Item item, int joules) {}
    private record Station(long time, @Nullable Sample sample, int charged, int watts, int rated, boolean paused,
                           boolean supplied, @Nullable Technology project, int[] slides) {}

    private static final Comparator<Station> LEAD = Comparator
            .comparingInt((Station station) -> station.watts > 0 ? 1 : 0)
            .thenComparingInt(Station::charged).thenComparingInt(Station::watts).reversed();

    private final Set<String> known = new LinkedHashSet<>();
    private final List<Technology> awards = new ArrayList<>();
    private final List<String> queue = new ArrayList<>();
    private @Nullable Set<Item> queuedParts;
    private final Map<String, Map<String, BigInteger>> receipts = new LinkedHashMap<>();
    private final Map<Item, BigInteger> need = new LinkedHashMap<>();
    private final Map<GlobalPos, Station> stations = new HashMap<>();
    final SampleDispatch dispatch = new SampleDispatch();
    private final Map<Item, Set<GlobalPos>> powering = new HashMap<>();
    private long lastSweep;
    private int version;
    private @Nullable Technology technology;
    private List<Item> ingredients = List.of();
    private boolean paused;
    private long revision;
    private boolean changed, received;
    private Meter sent = Meter.IDLE;

    ResearchLedger(Book book) {
        version = book.version();
        known.addAll(book.known());
        book.samples().forEach((id, counts) -> receipts.put(id, new LinkedHashMap<>(counts)));
        if (version == 1) {
            ResearchInheritance.restore(book.known(), known, receipts);
            version = 2;
        }
        // A definition may have acquired a prerequisite while this world
        // was closed. Keep the player's destinations and insert only missing
        // steps, rather than throwing out the route or resuming a paused lab.
        var order = new LinkedHashSet<String>();
        var project = TechTree.find(book.project());
        if (project != null) ResearchRoute.include(project, known::contains, order);
        for (String id : book.queue()) {
            var step = TechTree.find(id);
            if (step != null) ResearchRoute.include(step, known::contains, order);
        }
        queue.addAll(order);
        advance();
        paused = technology != null && book.paused();
        if (version != book.version() || !awards.isEmpty() || !book.project().equals(project())
                || !book.queue().equals(queue) || paused != book.paused()) controlsChanged();
    }

    public static ResearchLedger get(ServerLevel level) {
        var ledger = level.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);
        // A lower price can complete one or more previously paid orders on
        // load. Fire only once the ledger is installed and can be re-entered.
        ledger.announce(level);
        return ledger;
    }

    public static boolean has(ServerLevel level, String id) { return get(level).known.contains(id); }
    public boolean paused() { return paused; }
    public @Nullable Technology tech() { return technology; }
    public List<Item> requirements() { return ingredients; }
    public List<Item> missing() { return List.copyOf(need.keySet()); }

    private String project() { return technology == null ? "" : technology.id(); }

    Book book() {
        return new Book(version, project(), paused, queue, List.copyOf(known), receipts);
    }

    /// Prior factories prove what they could build. Run exactly once, before
    /// new milestones can be mistaken for research on a subsequent login.
    void migrate(ServerPlayer player) {
        if (version != 0) return;
        long past = PlantMilestone.records(player.level()) | FrontierOrders.plantHistory(player);
        if (past != 0) {
            for (var tech : TechTree.all()) {
                for (var mark : PlantMilestone.values()) {
                    if (mark.name().equals(tech.milestone()) && mark.done(past)) {
                        known.addAll(ResearchRoute.to(tech, known::contains));
                        break;
                    }
                }
            }
        }
        version = VERSION;
        prune();
        advance();
        controlsChanged();
        announce(player.level());
    }

    private boolean available(Technology value) {
        return !known.contains(value.id()) && TechTree.ready(value, known::contains);
    }

    private void choose(@Nullable Technology value) {
        if (technology != value) powering.clear();
        technology = value;
        paused = false;
        need.clear();
        ingredients = List.of();
        if (value == null) return;
        for (var cost : value.costs()) need.put(cost.item(), cost.total());
        ingredients = List.copyOf(need.keySet());
        var already = receipts.getOrDefault(value.id(), Map.of());
        need.replaceAll((item, total) -> total.subtract(already.getOrDefault(ResearchView.key(item), BigInteger.ZERO)));
        need.values().removeIf(number -> number.signum() <= 0);
    }

    /// Removing one prerequisite affects its dependants, not unrelated branches.
    private void prune() {
        var reachable = new HashSet<>(known);
        if (technology != null) reachable.add(technology.id());
        queue.removeIf(id -> {
            var step = TechTree.find(id);
            return step == null || !TechTree.ready(step, reachable::contains) || !reachable.add(id);
        });
    }

    private void advance() {
        while (technology == null || known.contains(technology.id()) || need.isEmpty()) {
            if (technology != null && known.add(technology.id())) awards.add(technology);
            choose(null);
            if (queue.isEmpty()) return;
            var next = TechTree.find(queue.removeFirst());
            if (next != null && available(next)) choose(next);
        }
    }

    /// A workbench refresh can immediately consult the same ledger. Clear
    /// the pending events first. Restored grants and old milestone evidence
    /// are already in known and therefore never reach this method again.
    private void announce(ServerLevel level) {
        if (awards.isEmpty()) return;
        var earned = List.copyOf(awards);
        awards.clear();
        PlantMilestone.RESEARCH.earn(level);
        for (var entry : earned) NeoForge.EVENT_BUS.post(new ResearchUnlockedEvent(level, entry));
    }

    boolean select(long expected, Action action, String id) {
        if (expected != revision) return false;
        switch (action) {
            case START -> {
                var selected = TechTree.find(id);
                if (selected == null || !available(selected)) return false;
                // Promote a queued study without discarding the chain that
                // was waiting on the current one. A lone project can still
                // be replaced outright and resumed later from its receipts.
                if (technology != null && technology != selected && !queue.isEmpty()) queue.addFirst(project());
                choose(selected);
                prune();
            }
            case PAUSE, RESUME -> {
                if (technology == null || paused == (action == Action.PAUSE)) return false;
                paused = action == Action.PAUSE;
            }
            case ENQUEUE, PLAN -> {
                var selected = TechTree.find(id);
                if (selected == null || known.contains(id) || id.equals(project()) || queue.contains(id)) return false;
                var steps = ResearchRoute.to(selected, known::contains);
                for (var step : steps) {
                    if (step.equals(project()) || queue.contains(step)) continue;
                    if (action == Action.ENQUEUE && !step.equals(id)) return false;
                    queue.add(step);
                }
            }
            case EARLIER, LATER -> {
                int delta = action == Action.EARLIER ? -1 : 1;
                if (!ResearchRoute.movable(queue, id, delta)) return false;
                int at = queue.indexOf(id);
                java.util.Collections.swap(queue, at, at + delta);
            }
            case PROMOTE, DEFER -> {
                int destination = ResearchRoute.limit(queue, id, action == Action.PROMOTE ? -1 : 1);
                int at = queue.indexOf(id);
                if (destination < 0 || at == destination) return false;
                queue.add(destination, queue.remove(at));
            }
            case REMOVE -> {
                if (!queue.remove(id)) return false;
                prune();
            }
            case CLEAR -> {
                if (queue.isEmpty()) return false;
                queue.clear();
            }
        }
        advance();
        controlsChanged();
        return true;
    }

    private void controlsChanged() {
        queuedParts = null;
        revision++;
        changed = true;
        setDirty();
    }

    /// Never send stock for a queued study down the scrap return. Rebuild
    /// the unpaid part index once per change of plan, not once per carousel.
    boolean reserved(Item part) {
        if (need.containsKey(part)) return true;
        if (queue.isEmpty()) return false;
        if (queuedParts == null) {
            queuedParts = new HashSet<>();
            for (var id : queue) {
                var tech = TechTree.find(id);
                if (tech == null || known.contains(id)) continue;
                var paid = receipts.getOrDefault(id, Map.of());
                for (var cost : tech.costs()) {
                    var count = paid.getOrDefault(ResearchView.key(cost.item()), BigInteger.ZERO);
                    if (count.compareTo(cost.total()) < 0) queuedParts.add(cost.item());
                }
            }
        }
        return queuedParts.contains(part);
    }

    /// A worker packing a satchel wants the same physical count shown in
    /// the research book, including specimens at unpowered benches. Automatic
    /// feeders instead keep a live lab supplied even if another is disabled.
    int carryShort(Item item) {
        int slot = ingredients.indexOf(item);
        if (slot < 0) return 0;
        long due = (long) requested(item) - dispatch.scheduled(item);
        for (var station : stations.values()) {
            if (due <= 0) return 0;
            if (station.project == technology) due -= station.slides[slot];
        }
        return (int) Math.max(due, 0L);
    }

    public int requested(Item item) {
        var left = need.get(item);
        return left == null ? 0 : left.min(LIMIT).intValue();
    }

    /// Count a position only while it is actually drawing for this project.
    /// The next bill is checked on the server thread, immediately before
    /// power transfer. Never reserve stock just because it entered a hopper.
    public int unclaimed(Item item) {
        var active = powering.get(item);
        return Math.max(0, requested(item) - (active == null ? 0 : active.size()));
    }

    public int unclaimed(ServerLevel level, BlockPos pos, Item item) {
        var active = powering.get(item);
        int own = active != null && active.contains(GlobalPos.of(level.dimension(), pos)) ? 1 : 0;
        return Math.max(0, requested(item) + (own - (active == null ? 0 : active.size())));
    }

    boolean awaitingSamples() {
        for (Item item : need.keySet()) if (unclaimed(item) > 0) return true;
        return false;
    }

    public @Nullable Sample request() {
        return need.isEmpty() ? null : request(need.keySet().iterator().next());
    }

    public @Nullable Sample request(Item item) {
        return !paused && need.containsKey(item) ? new Sample(project(), item, SAMPLE_J) : null;
    }

    /// A partly processed sample stays with its original project on pause
    /// or a change of orders. A second bench may have filled that quota.
    public boolean outstanding(Sample sample) {
        if (sample.joules() != SAMPLE_J || known.contains(sample.tech())) return false;
        if (sample.tech().equals(project())) return need.containsKey(sample.item());
        var tech = TechTree.find(sample.tech());
        if (tech == null) return false;
        var done = receipts.getOrDefault(sample.tech(), Map.of())
                .getOrDefault(ResearchView.key(sample.item()), BigInteger.ZERO);
        return done.compareTo(tech.samples(sample.item())) < 0;
    }

    public boolean active(Sample sample) {
        return !paused && sample.joules() == SAMPLE_J && sample.tech().equals(project()) && need.containsKey(sample.item());
    }

    /// The caller retains its one paid item until this final check. Two benches
    /// racing for the last slot cannot both withdraw it, even on the same tick.
    public boolean complete(ServerLevel level, Sample sample) {
        if (!active(sample)) return false;
        var remaining = need.get(sample.item()).subtract(BigInteger.ONE);
        receipts.computeIfAbsent(project(), ignored -> new LinkedHashMap<>())
                .merge(ResearchView.key(sample.item()), BigInteger.ONE, BigInteger::add);
        if (remaining.signum() == 0) need.remove(sample.item());
        else need.put(sample.item(), remaining);
        if (need.isEmpty()) {
            advance();
            controlsChanged();
            announce(level);
        } else {
            received = true;
            setDirty();
        }
        return true;
    }

    /// Short leases reflect loaded benches only. Neither this map nor its
    /// partially spent energy is credited to the persistent research ledger.
    void observe(ServerLevel level, AnalyzerEntity bench, @Nullable Sample sample, int progressJ, int watts) {
        record(level, bench, sample, progressJ, watts, false);
    }

    void observePaused(ServerLevel level, AnalyzerEntity bench, @Nullable Sample sample, int progressJ) {
        record(level, bench, sample, progressJ, 0, true);
    }

    private void record(ServerLevel level, AnalyzerEntity bench, @Nullable Sample sample, int progressJ, int watts, boolean held) {
        long now = level.getServer().overworld().getGameTime();
        expire(now);
        var key = GlobalPos.of(level.dimension(), bench.getBlockPos());
        var old = stations.get(key);
        // Sample at the existing power cadence. Do not keep the block entity
        // alive or discover distant storage by traversing the delivery network.
        boolean current = old != null && old.project == technology;
        if (old != null && !current) releaseTray(old);
        int[] slides = current ? old.slides : new int[ingredients.size()];
        // Reserve live stock across a global pause. A locally disabled or
        // unpowered bench, on the other hand, must not starve its neighbors.
        boolean supplied = held ? paused : sample == null || watts > 0;
        var reading = new Station(now, sample, Math.clamp(progressJ, 0, SAMPLE_J), Math.max(0, watts), bench.ratedWatts(), held,
                supplied, technology, slides);
        recount(bench, reading, current && old.supplied);
        stations.put(key, reading);
        if (old != null && (watts <= 0 || !java.util.Objects.equals(sample, old.sample))) release(key, old);
        if (watts > 0 && sample != null && active(sample))
            powering.computeIfAbsent(sample.item(), ignored -> new HashSet<>()).add(key);
    }

    /// Close the gap between accepting a piece and the next power reading.
    /// Another feeder can run on the very same tick, even in another dimension.
    void inventoryChanged(ServerLevel level, AnalyzerEntity bench) {
        if (technology == null || bench.isRemoved()) return;
        var recorded = stations.get(GlobalPos.of(level.dimension(), bench.getBlockPos()));
        if (recorded == null || recorded.project != technology) {
            record(level, bench, null, 0, 0, level.hasNeighborSignal(bench.getBlockPos()));
        } else recount(bench, recorded, recorded.supplied);
    }

    private void recount(AnalyzerEntity bench, Station station, boolean wasAvailable) {
        for (int i = 0; i < ingredients.size(); i++) {
            Item item = ingredients.get(i);
            int before = wasAvailable ? station.slides[i] : 0;
            int count = bench.available(this, item);
            station.slides[i] = count;
            dispatch.stored(item, (station.supplied ? count : 0) - before);
        }
    }

    /// Keep the previous physical count through a rapid A -> B -> A until
    /// the bench has actually reported what it can offer the new project.
    private void releaseTray(Station station) {
        if (!station.supplied || station.project == null) return;
        for (int i = 0; i < station.slides.length; i++)
            dispatch.stored(station.project.costs().get(i).item(), -station.slides[i]);
    }

    private void release(GlobalPos pos, Station station) {
        if (station.sample == null) return;
        var group = powering.get(station.sample.item());
        if (group != null) group.remove(pos);
    }

    /// A disconnected bench can never hold up the rest of the factory.
    /// Sweep as a batch, including when the server has no online players.
    private void expire(long now) {
        if (now >= lastSweep && now - lastSweep < 10) return;
        lastSweep = now;
        dispatch.expire(now);
        stations.entrySet().removeIf(entry -> {
            var station = entry.getValue();
            if (now >= station.time && now - station.time <= 20) return false;
            release(entry.getKey(), station);
            releaseTray(station);
            return true;
        });
    }

    private Meter meter(ServerLevel level) {
        long now = level.getServer().overworld().getGameTime();
        expire(now);
        int loaded = stations.size();
        if (loaded == 0) return technology == null ? Meter.IDLE
                : new Meter(paused ? Status.PAUSED : Status.NO_LAB, 0, 0, 0, 0);
        long energy = 0, watts = 0, demand = 0, rated = 0;
        if (technology == null) {
            for (var station : stations.values()) rated += station.rated;
            return new Meter(Status.IDLE, loaded, 0, 0, 0, 0, 0, 0, 0, List.of(), rated);
        }
        int busy = 0, held = 0, waiting = 0, offline = 0, lastSlideTicks = 0;
        boolean currentReadings = true, missingBoundSample = false;
        long idleCredit = 0;
        boolean needsMaterial = !paused && awaitingSamples();
        var processing = new HashMap<Item, List<Station>>();
        int[] present = new int[ingredients.size()];
        for (var station : stations.values()) {
            rated += station.rated;
            if (station.project == technology)
                for (int i = 0; i < present.length; i++) present[i] += station.slides[i];
            if (paused || station.paused) held++;
            var sample = station.sample;
            if (sample == null || !sample.tech().equals(project()) || !need.containsKey(sample.item())) {
                // Spare machines are idle, not starved, when the last samples
                // have already been picked up elsewhere in the factory.
                if (needsMaterial && !station.paused) waiting++;
                continue;
            }
            processing.computeIfAbsent(sample.item(), k -> new ArrayList<>()).add(station);
        }
        // If several benches hold the final specimen, only one can settle it.
        // Never project the duplicates as usable progress or simultaneous speed.
        var supply = new ArrayList<Supply>(ingredients.size());
        for (int cost = 0; cost < ingredients.size(); cost++) {
            var item = ingredients.get(cost);
            var line = processing.getOrDefault(item, List.of());
            int cap = requested(item);
            int before = busy;
            if (line.size() > cap) line.sort(LEAD);
            for (int i = 0; i < Math.min(cap, line.size()); i++) {
                var bench = line.get(i);
                energy += bench.charged;
                if (paused || bench.paused || bench.watts == 0) {
                    // Energy paid on a physical slide stays at this bench. No powered
                    // neighbour may inherit it when processing a replacement specimen.
                    idleCredit += bench.charged;
                    if (bench.charged > 0 && !dispatch.covered(item, cap)) missingBoundSample = true;
                }
                if (paused || bench.paused) continue;
                // The tail of a partial sample may need less than one
                // half-second at rated power. That is not a brownout.
                long requestedW = Math.min(bench.rated, (SAMPLE_J - bench.charged) * 2);
                demand += requestedW;
                if (bench.watts > 0) {
                    watts += bench.watts;
                    busy++;
                    int ticks = ResearchClock.settleTicks(bench.sample.joules() - bench.charged, bench.watts, now - bench.time);
                    if (ticks == 0) currentReadings = false;
                    else lastSlideTicks = Math.max(lastSlideTicks, ticks);
                } else if (requestedW > 0) offline++;
            }
            int active = busy - before;
            supply.add(new Supply(active, Math.max(0, present[cost] - active), dispatch.scheduled(item)));
        }
        var status = paused || held == loaded ? Status.PAUSED : busy > 0 ? Status.WORKING
                : offline > 0 ? Status.OFFLINE : waiting > 0 ? Status.MISSING : Status.PAUSED;
        return new Meter(status, loaded, busy, watts, energy, waiting, offline, held, demand, supply, rated,
                missingBoundSample || !currentReadings ? ResearchClock.UNKNOWN : lastSlideTicks, idleCredit);
    }

    ResearchNetwork.Snapshot snapshot(ServerLevel level) {
        return new ResearchNetwork.Snapshot(revision, book(), meter(level));
    }

    void publish(ServerLevel level) {
        announce(level);
        if (!changed && !received && stations.isEmpty() && sent.equals(Meter.IDLE)) return;
        var live = meter(level);
        if (changed) {
            ResearchNetwork.share(level, new ResearchNetwork.Snapshot(revision, book(), live));
        } else if (received || !live.equals(sent)) {
            Map<String, BigInteger> totals = received ? receipts.getOrDefault(project(), Map.of()) : Map.of();
            ResearchNetwork.share(level, new ResearchNetwork.Reading(revision, live, totals));
        }
        changed = received = false;
        sent = live;
    }
}
