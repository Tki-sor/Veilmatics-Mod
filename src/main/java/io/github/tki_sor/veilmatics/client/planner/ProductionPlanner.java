package io.github.tki_sor.veilmatics.client.planner;

import static io.github.tki_sor.veilmatics.server.WorkshopCircuit.Resource.*;
import static io.github.tki_sor.veilmatics.server.WorkshopTicket.count;
import static io.github.tki_sor.veilmatics.simulation.Electrical.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.*;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.processscene.ProcessSceneScreen;
import io.github.tki_sor.veilmatics.server.KitOrder;
import io.github.tki_sor.veilmatics.server.WorkshopCircuit;
import io.github.tki_sor.veilmatics.server.WorkshopCircuit.ChipRoute;
import io.github.tki_sor.veilmatics.server.WorkshopCircuit.Meters;
import io.github.tki_sor.veilmatics.server.WorkshopCircuit.Resource;
import io.github.tki_sor.veilmatics.server.WorkshopFreight;
import io.github.tki_sor.veilmatics.server.WorkshopTicket;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.ReserveValve;
import io.github.tki_sor.veilmatics.simulation.planning.CondenserDuty;
import io.github.tki_sor.veilmatics.simulation.planning.ProductionLine;
import io.github.tki_sor.veilmatics.simulation.planning.ProductionLine.Plan;
import io.github.tki_sor.veilmatics.simulation.planning.SteamSupply;
import io.github.tki_sor.veilmatics.simulation.planning.SteamSupply.Drive;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/// The layout is a local estimate. The only exported value is the work order
/// a player explicitly copies; neither the inventory nor the power grid is changed.
public final class ProductionPlanner extends WorkshopBoard {
    public record Sheet(Plan<Resource> plan, int speedPercent, SteamSupply supply, boolean fromOre,
                        long surgeTanks, ReserveValve valve, @Nullable CondenserDuty cooler) {}

    private static final Map<ClientPacketListener, Map<Identifier, Sheet>> COPIED = new WeakHashMap<>();
    private static final Map<ClientPacketListener, List<KitOrder>> BILLS = new WeakHashMap<>();
    private static final String ETCHING = "electrolysis/etching", BOILER = "steam_power/boil_bucket";
    private static final String COOLING = "steam_power/surge_cooling", BUFFER = "pumping/surge_buffer";
    private static final String CHIP = "assembly/arcane_chip", QUAD = "assembly/arcane_chip_cell";

    private enum Page { FLOW, PICK, RUNS }
    private enum Trace { NONE, WATER, POWER, RESERVE, SHIPPING }
    private enum Period {
        SECOND(1, "s"), MINUTE(60, "min"), HOUR(3600, "h");
        final int seconds;
        final String unit;
        Period(int seconds, String unit) { this.seconds = seconds; this.unit = unit; }
        Period next() { return values()[(ordinal() + 1) % values().length]; }
    }

    private final Identifier recipe;
    private final Resource product;
    private final Map<Resource, Integer> pins = new EnumMap<>(Resource.class);
    private int speedPercent;
    private boolean fromOre;
    private ChipRoute chips;
    private SteamSupply supply;
    private @Nullable CondenserDuty cooler;
    private ReserveValve valve = ReserveValve.OPEN;
    private Period period = Period.MINUTE;
    private Page page = Page.FLOW;
    private Trace trace = Trace.NONE;
    private WorkshopFreight section = WorkshopFreight.ORDER;
    private WorkshopFreight.Shipment dispatch;
    private List<ItemStack> preview = List.of();
    private int elapsed = -1;
    private int downtime = 60, shipment = 1;
    private double target;
    private EditBox order;
    private boolean badInput;
    private @Nullable Tool scene;
    private int originalCount;
    private boolean originalBoost, originalLoop;
    private Plan<Resource> plan;
    private Meters gauges;
    private int copiedTicks, phase;

    private ProductionPlanner(Screen parent, Identifier id, boolean upgraded, int loadPercent) {
        super(parent, "title");
        recipe = id;
        String path = id.getPath();
        boolean boiler = path.equals(BOILER) || path.equals(COOLING);
        boolean chip = path.equals(CHIP) || path.equals(QUAD);
        product = boiler ? GRID : chip ? MODULE : CRYSTAL;
        chips = new ChipRoute(path.equals(QUAD), chip && upgraded && !path.equals(QUAD));
        speedPercent = !chip && upgraded && path.equals(ETCHING) ? 200 : 100;
        supply = new SteamSupply(boiler && upgraded, Drive.SHAFT);
        if (boiler) {
            target = STEAM_W * Math.clamp(loadPercent, 0, 100) / 100d;
        } else if (chip) {
            target = chips.output() / seconds(workshopTicks(chips.upgraded()));
        } else {
            target = path.equals(BUFFER) ? 1.5 : speedPercent / (100 * seconds(WORKSHOP_TICKS));
        }
        if (path.equals(BUFFER)) trace = Trace.RESERVE;
        compute();
    }

    public static boolean supports(Identifier id) {
        return id.getNamespace().equals(Veilmatics.MOD_ID) && switch (id.getPath()) {
            case ETCHING, BOILER, COOLING, BUFFER, CHIP, QUAD -> true;
            default -> false;
        };
    }

    /// Keep only the most recent explicitly chosen bill on this connection.
    /// A 3D layout can count wire and pipe segments. A throughput model cannot.
    public static boolean pinEquipment(Map<Item, Integer> needs) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection == null) return false;
        var orders = KitOrder.forEquipment(needs);
        BILLS.put(connection, orders);
        return !orders.isEmpty();
    }

    /// A player explicitly opens a stamped sheet, edits a docket or chooses a module equipment list.
    public static void adopt(io.github.tki_sor.veilmatics.server.KitDocketItem.Bill bill) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection != null) BILLS.put(connection, bill.rows());
    }

    public static List<KitOrder> equipment() {
        var connection = Minecraft.getInstance().getConnection();
        return connection == null ? List.of() : BILLS.getOrDefault(connection, List.of());
    }

    private static void registerEquipment(Sheet order) {
        Map<Item, Integer> needs = new HashMap<>();
        // Copper refining and etching use separate stations of the same type.
        var plan = order.plan();
        for (var step : List.of(CRYSTAL, COPPER, MODULE, FULL, GENERATION, WATER)) {
            int n = count(plan, step);
            if (n > 0) needs.merge(machine(step), n, Integer::sum);
        }
        // Reserve tanks cannot double as thermal jackets in this design.
        long tanks = plan.installed().getOrDefault(JACKET, 0L) + Math.max(0L, order.surgeTanks());
        if (tanks > 0) needs.put(ContentRegistry.SURGE_TANK_ITEM.get(), Math.clamp(tanks, 0, Integer.MAX_VALUE));
        pinEquipment(needs);
    }

    public static Optional<Sheet> lastCopied(Identifier id) {
        var connection = Minecraft.getInstance().getConnection();
        return connection == null ? Optional.empty() : Optional.ofNullable(COPIED.getOrDefault(connection, Map.of()).get(id));
    }

    public static void open(Screen parent, Identifier id) { open(parent, id, false, 100); }
    public static void open(Screen parent, Identifier id, boolean upgraded) { open(parent, id, upgraded, 100); }

    public static void open(Screen parent, Identifier id, boolean upgraded, int loadPercent) {
        if (!supports(id)) return;
        switch (id.getPath()) {
            case COOLING -> openCooling(parent, BUCKET_MB, 2, 0);
            case BUFFER -> openReserve(parent, 0);
            default -> display(new ProductionPlanner(parent, id, upgraded, loadPercent));
        }
    }

    private static Identifier id(String lane) { return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, lane); }

    public static void openCooling(Screen parent, int waterMb, int openFaces) { openCooling(parent, waterMb, openFaces, 0); }

    public static void openCooling(Screen parent, int waterMb, int openFaces, int heatJ) {
        openCooling(parent, new CondenserDuty(waterMb, openFaces, heatJ));
    }

    public static void openCooling(Screen parent, CondenserDuty setup) {
        var board = new ProductionPlanner(parent, id(COOLING), true, 100);
        board.cooler = setup;
        board.trace = Trace.POWER;
        board.compute();
        display(board);
    }

    public static void openReserve(Screen parent, int floorBuckets) {
        var board = new ProductionPlanner(parent, id(BUFFER), false, 100);
        board.valve = new ReserveValve(floorBuckets);
        display(board);
    }

    public static void openCircuit(Screen parent, int count, boolean boosted, boolean condense) {
        var board = new ProductionPlanner(parent, id(ETCHING), boosted, 100);
        board.originalCount = count;
        board.originalBoost = boosted;
        board.originalLoop = condense;
        board.acceptLayout(count, boosted, condense);
    }

    public boolean matchesLayout(int count, boolean boosted, boolean condense) {
        return product == CRYSTAL && !fromOre && !badInput && count(plan, CRYSTAL) == count
                && speedPercent == (boosted ? 200 : 100) && supply.condense() == condense
                && supply.drive() == Drive.SHAFT && plan.meetsTarget()
                && Math.abs(target - count / seconds(workshopTicks(boosted))) < 1e-8;
    }

    public boolean acceptLayout(int count, boolean boosted, boolean condense) {
        if (product != CRYSTAL || count < 1 || count > CABLE_W / workshopWatts(boosted)) return false;
        speedPercent = boosted ? 200 : 100;
        target = count / seconds(workshopTicks(boosted));
        supply = new SteamSupply(condense, Drive.SHAFT);
        pins.clear();
        fromOre = false;
        cooler = null;
        page = Page.FLOW;
        trace = Trace.NONE;
        badInput = false;
        compute();
        display(this);
        return true;
    }

    /// A floor layout represents a single powered bank, not a claim that a
    /// partial order, an upstream refinery or another branch has also been built.
    private @Nullable String layoutLimit() {
        if (badInput) return "invalid";
        if (fromOre) return "layout.ore";
        if (supply.drive() != Drive.SHAFT) return "layout.drive";
        if (speedPercent != 100 && speedPercent != 200) return "layout.speed";
        int cells = count(plan, CRYSTAL);
        if (target <= 0 || cells < 1) return "layout.empty";
        if (cells > CABLE_W / workshopWatts(speedPercent == 200)) return "layout.divide";
        if (!plan.meetsTarget() || count(plan, GENERATION) != 1) return "layout.balance";
        return null;
    }

    private boolean unchanged() {
        return originalCount > 0 && matchesLayout(originalCount, originalBoost, originalLoop);
    }

    private String layoutTitle() {
        if (split < 228) return "3D";
        return tr(ProcessSceneScreen.isCircuit(parent) && !unchanged() ? "layout.apply" : "layout");
    }

    private String layoutHint() {
        String limit = layoutLimit();
        if (limit != null) return tr(limit);
        if (unchanged()) return tr("layout.back");
        int cells = count(plan, CRYSTAL);
        String rate = amount(cells / seconds(workshopTicks(speedPercent == 200)));
        return tr(ProcessSceneScreen.isCircuit(parent) ? "layout.sync" : "layout.hint", cells, rate);
    }

    private void inspectLayout() {
        if (layoutLimit() != null) return;
        int cells = count(plan, CRYSTAL);
        boolean boost = speedPercent == 200;
        if (ProcessSceneScreen.isCircuit(parent)) {
            if (unchanged()) onClose();
            else ProcessSceneScreen.updateCircuit(parent, cells, boost, supply.condense());
        } else {
            ProcessSceneScreen.openCircuit(this, cells, boost, supply.condense());
        }
    }

    private int freightWidth() { return product == CRYSTAL && split < 228 ? 46 : 61; }

    private void compute() {
        plan = WorkshopCircuit.size(product, target, speedPercent, fromOre, supply, pins, chips, cooler);
        gauges = WorkshopCircuit.meters(plan, supply);
        var sections = WorkshopFreight.sections(plan);
        freight(sections.contains(section) ? section : sections.getFirst(), length);
        shipment = 1;
        copiedTicks = 0;
    }

    private void relayout() {
        compute();
        rebuildWidgets();
    }

    private String amount(double perSecond) {
        return product == GRID ? power(perSecond) : rate(perSecond);
    }

    private String rate(double perSecond) { return number(perSecond * period.seconds) + "/" + period.unit; }
    private String flowRate(double mb) { return fluid(mb * period.seconds) + "/" + period.unit; }
    private String input() { return number(target * (product == GRID ? .001 : period.seconds)); }

    private void readOrder(String value) {
        double n;
        try {
            n = Double.parseDouble(value.strip().replace(',', '.'));
        } catch (NumberFormatException e) {
            badInput = true;
            return;
        }
        double requested = product == GRID ? n * 1_000 : n / period.seconds;
        badInput = !Double.isFinite(n) || requested < 0 || requested > (product == GRID ? 10_000_000 : 1_000);
        if (!badInput) {
            target = requested;
            compute();
        }
    }

    private void period() {
        period = period.next();
        double exact = target;
        order.setValue(input());
        target = exact;
        badInput = false;
        compute();
    }

    private void look(Trace selection) {
        elapsed = -1;
        trace = selection == trace ? Trace.NONE : selection;
        page = Page.FLOW;
        rebuildWidgets();
    }

    private void page(Page selected) {
        page = selected;
        trace = Trace.NONE;
        rebuildWidgets();
    }

    @Override public void tick() {
        phase++;
        if (trace == Trace.SHIPPING && elapsed >= 0 && elapsed < WorkshopFreight.MINUTE) ++elapsed;
        if (copiedTicks > 0) copiedTicks--;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (order.isFocused() && event.isConfirmation()) {
            if (badInput) order.setValue(input());
            setFocused(null);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override void arrange() {
        scene = null;
        int inputW = Math.clamp(w / 6, 44, 80), inputX = w - 48 - inputW;
        order = field(inputX + 3, 10, inputW - 6, "target", input());
        order.setResponder(this::readOrder);
        button(w - 46, 5, 40, 18, () -> product == GRID ? "kW" : "/" + period.unit,
                () -> tr("period", period.unit), this::period);
        int tabs = (inputX - 46) / 3;
        for (Page p : Page.values()) {
            String key = switch (p) { case FLOW -> "line"; case PICK -> "pick"; case RUNS -> "compare"; };
            tap(43 + p.ordinal() * tabs, 5, tabs - 1, 18, key, () -> page(p)).when(() -> page == p);
        }

        if (page == Page.FLOW) arrangeTrace();
        if (page == Page.PICK) {
            button(9, h - 46, 18, 16, () -> "−", () -> tr("previous"), () -> shipment = Math.max(1, shipment - 1));
            button(75, h - 46, 18, 16, () -> "+", () -> tr("next"), () -> shipment = Math.min(999, shipment + 1));
            button(split - 72, h - 46, 64, 16, () -> tr(copiedTicks > 0 ? "copied" : "copy"),
                    () -> tr("copy.hint"), this::copy);
        }
        if (page == Page.RUNS) {
            var routes = candidates();
            int line = (h - 98) / routes.size();
            for (int i = 0; i < routes.size(); i++) {
                var candidate = routes.get(i);
                region(9, 53 + i * line, split - 16, line - 1,
                        () -> tr("adopt", candidate.label()), () -> choose(candidate));
            }
        }

        int row = rowHeight();
        for (int i = 0; i < stages().size(); i++) {
            Resource key = stages().get(i);
            int y = 44 + i * row;
            region(split + 3, y, w - split - 50, row - 2,
                    () -> details(key), () -> clear(key));
            button(w - 46, y, 13, row - 2, () -> "−", () -> tr("decrease", stageName(key)), () -> pin(key, -1));
            button(w - 32, y, 13, row - 2, () -> "+", () -> tr("increase", stageName(key)), () -> pin(key, 1));
            button(w - 18, y, 13, row - 2, () -> pins.containsKey(key) ? "×" : "·",
                    () -> tr("release", stageName(key)), () -> clear(key)).when(() -> pins.containsKey(key));
        }
        button(split + 2, 26, w - split - 7, 16,
                () -> tr(pins.isEmpty() ? "auto" : "unpin"), () -> tr("auto.hint"),
                () -> { pins.clear(); compute(); });
        region(split + 3, h - 78, w - split - 9, 16, () -> tr("water.hint"), () -> look(Trace.WATER));
        region(split + 3, h - 61, w - split - 9, 16, () -> tr("power.hint"), () -> look(Trace.POWER));
        region(split + 3, h - 43, w - split - 9, 17, () -> tr("shipment.hint"), () -> look(Trace.SHIPPING));

        int controls = product == GRID ? 3 : 5;
        int span = (w - 8) / controls, index = 0;
        if (product != GRID) {
            button(4 + index++ * span, h - 21, span - 1, 17,
                    () -> tr(fromOre ? "raw" : "ingot"), () -> tr("refine.hint"), () -> {
                        fromOre = !fromOre;
                        pins.remove(COPPER);
                        relayout();
                    }).when(() -> fromOre);
            int speedX = 4 + index++ * span;
            button(speedX, h - 21, 13, 17, () -> "−", () -> tr("slow"), () -> pace(-25));
            button(speedX + 13, h - 21, span - 27, 17, () -> speedPercent + "%",
                    () -> tr("speed.hint"), () -> pace(speedPercent == 100 ? 100 : 100 - speedPercent));
            button(speedX + span - 14, h - 21, 13, 17, () -> "+", () -> tr("fast"), () -> pace(25));
        }
        button(4 + index++ * span, h - 21, span - 1, 17,
                () -> tr(supply.condense() ? "return" : "vent"), () -> tr("recovery.hint"), () -> {
                    supply = new SteamSupply(!supply.condense(), supply.drive());
                    cooler = null;
                    relayout();
                }).when(supply::condense);
        button(4 + index++ * span, h - 21, span - 1, 17,
                () -> driveName(supply), () -> tr("drive.hint"), () -> {
                    supply = new SteamSupply(supply.condense(), Drive.values()[(supply.drive().ordinal() + 1) % 3]);
                    pins.remove(WATER);
                    relayout();
                });
        if (product == MODULE) {
            button(4 + index * span, h - 21, span - 1, 17, () -> chipLabel(chips),
                    () -> tr("chip.hint"), () -> {
                        chips = chips.quad() ? new ChipRoute(false, false) :
                                chips.upgraded() ? new ChipRoute(true, false) : new ChipRoute(false, true);
                        pins.remove(FULL);
                        relayout();
                    });
        } else {
            tap(4 + index * span, h - 21, span - 1, 17, "reserve",
                    () -> look(Trace.RESERVE)).when(() -> trace == Trace.RESERVE);
        }
    }

    private void arrangeTrace() {
        switch (trace) {
            case NONE -> {
                int mid = middle();
                region(9, 28, split / 2 - 10, mid - 32, () -> tr("power.hint"), () -> look(Trace.POWER));
                region(9, mid - 4, split - 24, 27, () -> tr("water.hint"), () -> look(Trace.WATER));
                region(9, mid + 24, split - 24, h - 70 - mid, () -> tr("pick"), () -> page(Page.PICK));
                if (product != GRID)
                    button(11, h - 45, freightWidth(), 16, () -> tr("freight"), () -> tr("shipment.hint"), () -> look(Trace.SHIPPING));
                if (product == CRYSTAL)
                    scene = button(14 + freightWidth(), h - 45, split < 228 ? 32 : 58, 16,
                            this::layoutTitle, this::layoutHint, this::inspectLayout);
            }
            case RESERVE -> {
                int bottom = h - 48;
                adjust(bottom, () -> tr("stop", downtime), () -> tr("stop.hint"), () -> {
                    downtime = Math.max(5, downtime - 5);
                }, () -> downtime = Math.min(600, downtime + 5));
                adjust(bottom - 19, () -> tr("floor", valve.floorBuckets()), () -> tr("floor.hint"),
                        () -> valve = new ReserveValve(valve.floorBuckets() - 1),
                        () -> valve = new ReserveValve(valve.floorBuckets() + 1));
            }
            case POWER -> {
                if (cooler != null) {
                    adjust(h - 46, () -> cooler.finFaces() == 0 ? tr("open", cooler.openFaces())
                                    : tr("draft", cooler.openFaces(), cooler.ducts()),
                            () -> cooler.finFaces() == 0 ? tr("open.hint")
                                    : tr("draft.hint", cooler.finFaces(), cooler.ducts(),
                                            power(cooler.atStart().rejectionW())),
                            () -> cool(-1, 0), () -> cool(1, 0));
                    adjust(h - 65, () -> tr("tank", fluid(cooler.waterMb())), () -> tr("tank.hint"),
                            () -> cool(0, -250), () -> cool(0, 250));
                }
            }
            case SHIPPING -> {
                var sections = WorkshopFreight.sections(plan);
                int step = (split - 40) / sections.size();
                int x = 10;
                for (var candidate : sections) {
                    button(x, 28, step - 1, 15, () -> tr(candidate.key()), () -> tr(candidate.key() + ".hint"),
                            () -> freight(candidate, length)).when(() -> section == candidate);
                    x += step;
                }
                int gap = (h - 118) / 2;
                region(11, 67, split - 23, gap, () -> shippingHint(dispatch.normal()), this::trial);
                region(11, 67 + gap, split - 23, gap, () -> shippingHint(dispatch.fast()), this::trial);
                adjust(h - 46, () -> tr("length", length), () -> tr("length.hint"),
                        () -> freight(section, length - 1), () -> freight(section, length + 1));
            }
            default -> {}
        }
        if (trace != Trace.NONE)
            button(split - 28, 28, 18, 14, () -> "×", () -> tr("line"), () -> look(trace));
    }

    private int length = 5;

    private void freight(WorkshopFreight next, int distance) {
        length = Math.clamp(distance, 1, 256);
        section = next;
        dispatch = section.quote(plan, length);
        preview = dispatch.sample().stream().map(key -> stock(key).getDefaultInstance()).toList();
        elapsed = -1;
    }

    private void trial() {
        if (!preview.isEmpty()) elapsed = elapsed < 0 ? 0 : -1;
    }

    private String shippingHint(WorkshopFreight.Bank bank) {
        if (bank.parallel() == 0) return tr("idle");
        if (elapsed >= 0) return tr("haul.stop");
        String advice = bank.coldLanes().isEmpty() ? tr("haul.too.far")
                : tr("haul.first", bank.coldLanes().getAsLong());
        return tr("haul.hint", bank.parallel(), bank.dedicated()) + " " + advice + "\n" + tr("haul.try");
    }

    private void adjust(int y, Supplier<String> name, Supplier<String> help, Runnable minus, Runnable plus) {
        button(13, y, 18, 16, () -> "−", help, minus);
        button(32, y, split - 68, 16, name, help, plus);
        button(split - 35, y, 18, 16, () -> "+", help, plus);
    }

    private void cool(int faces, int water) {
        cooler = cooler.adjust(faces, water);
        compute();
    }

    private void pace(int delta) { speedPercent = Math.clamp(speedPercent + delta, 25, 200); compute(); }
    private void clear(Resource key) { pins.remove(key); compute(); }
    private void pin(Resource key, int delta) {
        pins.put(key, Math.clamp(count(plan, key) + delta, 0, 100_000));
        compute();
    }

    private String details(Resource key) {
        var bank = plan.banks().get(key);
        return tr("stage.hint", stageName(key), bank.needed(), bank.count(),
                amount(bank.ceiling()), number(plan.utilization(bank) * 100) + "%");
    }

    private int middle() { return 26 + (h - 49) * 35 / 100; }
    private int rowHeight() { return Math.clamp((h - 124) / Math.max(1, stages().size()), 14, 26); }

    private List<Resource> stages() {
        return List.of(MODULE, FULL, CRYSTAL, COPPER, GENERATION, GRID, WATER)
                .stream().filter(plan.banks()::containsKey).toList();
    }

    private String stageName(Resource key) {
        return tr(switch (key) {
            case CRYSTAL -> "etch";
            case COPPER -> "refine";
            case MODULE -> "assembly";
            case FULL -> "resonance";
            case GRID -> "wire";
            case WATER -> "pump";
            case GENERATION -> "steam";
            default -> throw new IllegalArgumentException("No machine for " + key);
        });
    }

    private static String driveName(SteamSupply source) {
        return tr(switch (source.drive()) {
            case SHAFT -> "axial";
            case ELECTRIC -> "electric";
            case HAND -> "manual";
        });
    }

    private static String chipLabel(ChipRoute route) {
        return tr(route.quad() ? "quad" : route.upgraded() ? "turbo" : "single");
    }

    @Override void draw(GuiGraphicsExtractor g) {
        icon(g, stock(product), 33, 14);
        fill(g, order.getX() - left - 3, 22, w - 48, 23, badInput ? RED : order.isFocused() ? MINT : RIM);
        if (badInput) hint(g, order.getX() - left - 3, 5, order.getWidth() + 5, 18, tr("invalid"));
        int row = rowHeight(), y = 44;
        for (var key : stages()) {
            var bank = plan.banks().get(key);
            boolean shortfall = bank.shortfall() || cooler != null && cooler.continuousW() == 0 && key == GENERATION;
            int accent = shortfall ? RED : bank.fixed() ? AMBER : plan.limits(bank) ? MINT : SILVER;
            String quantity = (bank.fixed() ? "=" : "×") + bank.count();
            int space = w - 48 - split - 5;
            String caption = stageName(key);
            int textY = y + (row - 10) / 2;
            if (space - font.width(quantity) >= 19) {
                text(g, fit(caption, space - font.width(quantity) - 3), split + 5, textY, shortfall ? RED : PAPER);
            } else {
                icon(g, machine(key), split + 10, textY + 3);
            }
            end(g, quantity, w - 48, textY, accent);
            gauge(g, split + 5, y + row - 3, w - split - 53, plan.utilization(bank), accent);
            y += row;
        }
        int rail = w - split - 6;
        if (h - 78 - y > 15) {
            String status = plan.delivered() < target ? tr("short", amount(target - plan.delivered()))
                    : tr("room", amount(plan.capacity() - plan.delivered()));
            center(g, fit(status, rail), split + rail / 2, y + 5, warning(plan.delivered() < target));
        }
        amountRow(g, h - 78, "water", flowRate(gauges.freshMb()), WATER_BLUE);
        amountRow(g, h - 61, "power", power(gauges.generatedW()), AMBER);
        amountRow(g, h - 43, "net", amount(plan.delivered()), warning(plan.delivered() < target));
        switch (page) {
            case FLOW -> {
                switch (trace) {
                    case NONE -> diagram(g);
                    case WATER -> drawWater(g);
                    case POWER -> drawPower(g);
                    case RESERVE -> drawReserve(g);
                    case SHIPPING -> drawFreight(g);
                }
            }
            case PICK -> drawTicket(g);
            case RUNS -> drawChoices(g);
        }
    }

    private void amountRow(GuiGraphicsExtractor g, int y, String key, String value, int ink) {
        int x = split + 5, right = w - 10;
        String name = tr(key);
        if (right - x - font.width(value) >= font.width(name) + 4)
            text(g, name, x, y + 4, SILVER);
        else fill(g, x, y + 5, x + 3, y + 11, ink);
        end(g, fit(value, right - x - 5), right, y + 4, ink);
    }

    private static Item stock(Resource key) {
        return switch (key) {
            case CRYSTAL -> ContentRegistry.ETCHED_CRYSTAL.get();
            case MODULE -> ContentRegistry.ARCANE_CHIP.get();
            case STEEL -> ContentRegistry.MOON_STEEL.get();
            case FULL -> ContentRegistry.CHARGED_MOON_CELL.get();
            case EMPTY -> ContentRegistry.MOON_CELL.get();
            case DRIVE -> ContentRegistry.MOON_DRIVE.get();
            case FUEL -> Items.COAL;
            case COPPER -> Items.COPPER_INGOT;
            case RAW -> Items.RAW_COPPER;
            case NUGGET -> Items.COPPER_NUGGET;
            case SHARD -> Items.AMETHYST_SHARD;
            case GRID -> ContentRegistry.POWER_CABLE_ITEM.get();
            case GENERATION -> ContentRegistry.STEAM_GENERATOR_ITEM.get();
            case WATER, JACKET -> ContentRegistry.RIVER_PUMP_ITEM.get();
        };
    }

    private static Item machine(Resource key) {
        return switch (key) {
            case MODULE -> ContentRegistry.ARCANE_ASSEMBLER_ITEM.get();
            case FULL -> ContentRegistry.MOON_RESONATOR_ITEM.get();
            case CRYSTAL, COPPER -> ContentRegistry.ELECTROLYSIS_CELL_ITEM.get();
            default -> stock(key);
        };
    }

    private void diagram(GuiGraphicsExtractor g) {
        int middle = middle(), x = split / 2;
        int high = 46, low = middle + (h - 58 - middle) / 2 + 6;
        int inlet = 25, outlet = split - 30;
        boolean running = plan.delivered() > 0;
        var ink = new CircuitInk(this, g, phase);
        int powerColor = running ? AMBER : RIM;
        ink.belt(inlet + 12, x - 12, high, false, running);
        ink.channel(x + 10, high, outlet - 11, high, AMBER, running);
        ink.arrow(outlet - 13, high, powerColor);
        icon(g, Items.COAL, inlet, high);
        icon(g, machine(GENERATION), x, high);
        icon(g, machine(GRID), outlet, high);
        center(g, fit(rate(gauges.fuel()), x - 19), (inlet + x) / 2, high + 12, SILVER);
        center(g, fit(power(gauges.generatedW()), x - 20), (outlet + x) / 2, high - 13, powerColor);
        double burns = gauges.fuel();
        int boilers = count(plan, GENERATION);
        String per = burns == 0 ? tr("idle") : duration(boilers / burns);
        center(g, fit(per, x - 20), (outlet + x) / 2, high + 10, PAPER);
        hint(g, x + 11, high + 8, outlet - x, 12, tr("burn.hint", boilers, per));

        int feedY = middle + 3;
        boolean flow = gauges.freshMb() > 0;
        if (supply.condense()) {
            ink.channel(x - 11, high + 5, x - 11, feedY - 9, WATER_BLUE, running);
            ink.channel(x - 11, feedY - 9, x + 11, feedY - 9, WATER_BLUE, running);
            ink.channel(x + 11, feedY - 9, x + 11, high + 5, WATER_BLUE, running);
        } else {
            ink.channel(x, feedY, x, high + 10, WATER_BLUE, running);
        }
        ink.channel(inlet + 10, feedY, x, feedY, WATER_BLUE, flow);
        icon(g, machine(WATER), inlet, feedY);
        if (supply.manual()) text(g, tr("manual"), 11, feedY + 11, SILVER);
        if (product == GRID) {
            String load = amount(plan.delivered());
            int deck = Math.max(feedY + 27, low - 7);
            int rail = split - 38;
            text(g, tr("dispatch"), 18, deck + 1, SILVER);
            end(g, load, split - 20, deck + 1, MINT);
            gauge(g, 18, deck + 15, rail, plan.utilization(plan.banks().get(GENERATION)), AMBER);
            pair(g, tr("burn"), energy(STEAM_BATCH_J), 18, deck + 23, rail, PAPER);
            end(g, fit(supply.condense() ? tr("loop", flowRate(gauges.recycledMb()))
                    : flowRate(gauges.boilerMb()), x - 5), split - 10, feedY - 3, WATER_BLUE);
            return;
        }
        ink.channel(x, feedY, x, low - 10, WATER_BLUE, running);
        end(g, fit(flowRate(gauges.freshMb()), x - 18), split - 13, feedY - 3, WATER_BLUE);
        ink.channel(x + 14, high, x + 14, low - 9, AMBER, running);
        ink.channel(x + 14, low - 9, x + 6, low - 9, AMBER, running);
        ink.belt(inlet + 17, x - 12, low, false, running);
        ink.belt(x + 12, outlet - 15, low, speedPercent > 100, running);
        icon(g, stock(fromOre ? RAW : COPPER), inlet - 5, low);
        icon(g, Items.AMETHYST_SHARD, inlet + 10, low);
        icon(g, machine(CRYSTAL), x, low);
        icon(g, stock(product), outlet - 4, low);
        icon(g, Items.COPPER_NUGGET, outlet + 12, low);
        int print = low + 12;
        String beat = duration(plan.banks().get(CRYSTAL).process().seconds());
        center(g, fit(beat, x / 2), x, print, SILVER);
        if (product == MODULE) icon(g, machine(MODULE), (outlet + x) / 2, low - 1);
        end(g, fit(amount(plan.delivered()), x - 17), split - 13, print, warning(plan.delivered() < target));
        int statusWidth = split - 94;
        if (scene != null) {
            scene.setVisible(layoutLimit() == null);
            int x0 = scene.getX() - left;
            statusWidth = split - x0 - scene.getWidth() - 18;
            if (!scene.isVisible()) {
                center(g, "3D", x0 + scene.getWidth() / 2, h - 41, RIM);
                hint(g, x0, h - 45, scene.getWidth(), 16, layoutHint());
            }
        }
        end(g, fit(tr("ceiling", amount(plan.capacity())), statusWidth), split - 14, h - 41, SILVER);
    }

    private void heading(GuiGraphicsExtractor g, String key) {
        text(g, fit(tr(key), split - 52), 14, 32, PAPER);
    }

    private void drawWater(GuiGraphicsExtractor g) {
        heading(g, "balance");
        int x = 15, width = split - 31;
        int gap = Math.min(25, (h - 90) / 5);
        double total = gauges.freshMb();
        double[] amounts = {gauges.etchingMb(), gauges.refiningMb(), gauges.boilerMb(), gauges.recycledMb()};
        String[] keys = {"etch", "refine", "boiler", "looped"};
        int[] colors = {MINT, 0xffa6a0ff, WATER_BLUE, SILVER};
        int cursor = x;
        for (int i = 0; i < amounts.length; i++) {
            int y = 71 + i * gap;
            pair(g, tr(keys[i]), flowRate(amounts[i]), x + 8, y, width - 8, colors[i]);
            fill(g, x, y + 1, x + 3, y + 7, colors[i]);
            if (i != 3 && amounts[i] > 0) {
                int end = Math.min(x + width, cursor + (int) Math.round(width * amounts[i] / total));
                fill(g, cursor, 61, end - 1, 65, colors[i]);
                cursor = end;
            }
        }
        pair(g, tr("fresh"), flowRate(total), x, 48, width, WATER_BLUE);
        pair(g, tr("prime"), fluid(gauges.primeMb()), x, 71 + gap * 4, width, PAPER);
        pair(g, driveName(supply), supply.electricPump() ? power(gauges.pumpW()) :
                supply.manual() ? tr("manual") : "×" + count(plan, WATER), x, h - 43, width, AMBER);
        hint(g, x, 69, width, 4 * gap, tr("water.hint"));
    }

    private void drawPower(GuiGraphicsExtractor g) {
        heading(g, "power.hint.short");
        int width = split - 31;
        pair(g, tr("gross"), power(gauges.generatedW()), 15, 47, width, AMBER);
        if (cooler == null) {
            double[] values = {gauges.etchingW(), gauges.refiningW(), gauges.assemblyW() + gauges.chargingW(),
                    gauges.pumpW(), product == GRID ? gauges.workingW() : 0};
            String[] keys = {"etch", "refine", "assembly", "pump", "dispatch"};
            int gap = (h - 121) / values.length;
            for (int i = 0; i < values.length; i++) {
                int y = 65 + i * gap;
                pair(g, tr(keys[i]), power(values[i]), 15, y, width, values[i] > 0 ? PAPER : RIM);
                double ratio = gauges.generatedW() == 0 ? 0 : values[i] / gauges.generatedW();
                gauge(g, 15, y + 11, width, ratio, i == 3 ? WATER_BLUE : AMBER);
            }
            pair(g, tr("wire"), count(plan, GRID) + " × " + power(CABLE_W), 15, h - 42, width, SILVER);
        } else {
            int gap = (h - 131) / 5;
            String hot = energy(cooler.heatJ()) + " / " + energy(cooler.atStart().capacityJ());
            pair(g, tr("heat"), hot, 15, 63, width, PAPER);
            pair(g, tr("conduct"), power(cooler.continuousW()), 15, 63 + gap, width, WATER_BLUE);
            String stall = cooler.firstStopTicks() < 0 ? tr("never") : duration(seconds(cooler.firstStopTicks()));
            pair(g, tr("pause"), stall, 15, 63 + gap * 2, width, AMBER);
            String wait = cooler.waitTicks() < 0 ? tr("closed") : duration(seconds(cooler.waitTicks()));
            pair(g, tr("cool"), wait, 15, 63 + gap * 3, width, warning(cooler.waitTicks() < 0));
            gauge(g, 15, 63 + gap * 4, width, cooler.heatJ() / Math.max(1d, cooler.atStart().capacityJ()), AMBER);
        }
    }

    private WorkshopTicket.Backup reserve() {
        return WorkshopTicket.backup(plan, supply, valve, downtime);
    }

    private void drawReserve(GuiGraphicsExtractor g) {
        heading(g, "buffer");
        var budget = reserve();
        int width = split - 31, row = (h - 119) / 5;
        String units = budget.tanks().isEmpty() ? tr("closed") : "×" + budget.tanks().getAsLong();
        pair(g, tr("demand"), fluid(budget.totalMb()), 15, 50, width, WATER_BLUE);
        pair(g, tr("onboard"), fluid(budget.onBoardMb()), 15, 50 + row, width, SILVER);
        pair(g, tr("draw"), fluid(budget.drawMb()), 15, 50 + row * 2, width, PAPER);
        pair(g, tr("usable"), fluid(budget.usableMb()), 15, 50 + row * 3, width, SILVER);
        pair(g, tr("tanks"), units, 15, 50 + row * 4, width, warning(budget.tanks().isEmpty()));
        hint(g, 15, 49, width, row * 5, tr("buffer.hint", downtime, budget.flowTanks()));
    }

    private void drawFreight(GuiGraphicsExtractor g) {
        String rate = number(dispatch.perMinute()) + "/min";
        int part = (split - 35 - font.width(rate)) / dispatch.cargo().size();
        int x = 15;
        for (var cargo : dispatch.cargo()) {
            icon(g, stock(cargo.item()), x + 8, 55);
            String count = number(cargo.perMinute());
            if (dispatch.cargo().size() > 1 && font.width(count) <= part - 20)
                text(g, count, x + 18, 51, SILVER);
            if (hovered(g, x, 46, part, 18))
                hint(g, x, 46, part, 18, stock(cargo.item()).getDefaultInstance().getHoverName().getString() + "  " + count + "/min");
            x += part;
        }
        end(g, rate, split - 16, 51, PAPER);
        int gap = (h - 118) / 2;
        drawBank(g, 68, gap, false, dispatch.normal());
        drawBank(g, 68 + gap, gap, true, dispatch.fast());
    }

    private void drawBank(GuiGraphicsExtractor g, int y, int gap, boolean fast, WorkshopFreight.Bank bank) {
        int wide = split - 31, badge = fast ? MINT : SILVER;
        boolean mixed = dispatch.cargo().size() > 1;
        String share = tr(mixed ? "haul.pooled" : "haul.single", bank.parallel(), BeltTransfer.itemsPerMinute(fast));
        if (mixed) share += "   " + tr("haul.split", bank.dedicated());
        pair(g, tr(fast ? "moon" : "normal"), share, 15, y, wide, badge);

        MovingFreight.draw(this, g, bank, preview, elapsed < 0 ? phase : elapsed, elapsed >= 0, y, gap);
        String first = bank.parallel() == 0 ? tr("idle") : tr("first", duration(bank.firstTicks() / (double) TICKS_PER_SECOND));
        String result = tr("first.minute", bank.firstMinute());
        if (elapsed >= 0) {
            first = tr("haul.elapsed", duration(elapsed / (double) TICKS_PER_SECOND));
            result = tr("haul.delivered", bank.delivered(elapsed), bank.firstMinute());
        }
        pair(g, first, result, 15, y + gap - 14, wide,
                warning(bank.coldLanes().orElse(Long.MAX_VALUE) > bank.parallel()));
    }

    private WorkshopTicket ticket() {
        return WorkshopTicket.issue(plan, supply, ProductionLine.roundUp(target * period.seconds), shipment);
    }

    private record Note(String key, String value, int ink, Resource item) {}

    private List<Note> notes(WorkshopTicket ticket) {
        var rows = new ArrayList<Note>();
        var lot = ticket.lot();
        if (product != GRID) {
            Resource base = fromOre ? RAW : COPPER;
            rows.add(new Note(tr(fromOre ? "raw" : "ingot"), "×" + lot.inputs().getOrDefault(base, 0L), PAPER, base));
            rows.add(new Note(tr("shard"), "×" + lot.inputs().getOrDefault(SHARD, 0L), PAPER, SHARD));
        }
        if (product == MODULE) {
            rows.add(new Note(tr("steel"), "×" + lot.inputs().getOrDefault(Resource.STEEL, 0L), PAPER, Resource.STEEL));
            if (chips.quad())
                rows.add(new Note(tr("swap"), "×" + lot.runs(FULL), MINT, EMPTY));
        }
        rows.add(new Note(tr("fuel"), "×" + ticket.fuel(), PAPER, FUEL));
        rows.add(new Note(tr("fresh"), fluid(ticket.deliveryMb()), WATER_BLUE, WATER));
        if (product != GRID)
            rows.add(new Note(tr("residue"), "×" + lot.byproducts().getOrDefault(NUGGET, 0L), MINT, NUGGET));
        rows.add(new Note(tr("leftover"), energy(ticket.storedJ()), AMBER, GRID));
        if (ticket.retainedMb() > 0) rows.add(new Note(tr("extra"), fluid(ticket.retainedMb()), WATER_BLUE, WATER));
        return rows;
    }

    private void drawTicket(GuiGraphicsExtractor g) {
        WorkshopTicket ticket = ticket();
        String size = product == GRID ? energy(ticket.quantity()) : "×" + ticket.quantity();
        pair(g, tr("quota", period.seconds), size, 13, 33, split - 27, PAPER);
        List<Note> rows = notes(ticket);
        int gap = Math.min(21, (h - 99) / rows.size());
        for (int i = 0; i < rows.size(); i++) {
            var note = rows.get(i);
            int y = 49 + i * gap;
            if (gap >= 16) icon(g, stock(note.item), 20, y + 4);
            int l = gap >= 16 ? 33 : 14;
            pair(g, note.key, note.value, l, y, split - 15 - l, note.ink);
            hint(g, 11, y - 2, split - 24, gap, stock(note.item).getDefaultInstance().getHoverName().getString() + "   " + note.value);
        }
        center(g, "#" + shipment, 51, h - 42, MINT);
        hint(g, 28, h - 47, 44, 18, tr("carry.hint"));
    }

    private void copy() {
        if (badInput) return;
        var ticket = ticket();
        var text = new StringBuilder();
        text.append(stock(product).getDefaultInstance().getHoverName().getString()).append("   ").append(amount(target));
        text.append("   ").append(tr("quota", period.seconds)).append("  #").append(shipment).append('\n');
        for (Resource key : stages()) {
            text.append(stageName(key)).append(" × ").append(count(plan, key)).append("  ");
        }
        text.append('\n').append(tr(supply.condense() ? "return" : "vent")).append("   ")
                .append(driveName(supply)).append("   ").append(power(gauges.generatedW())).append("   ")
                .append(flowRate(gauges.freshMb())).append('\n');
        for (var note : notes(ticket)) text.append(note.key).append("   ").append(note.value).append('\n');
        for (var equipment : plan.installed().entrySet()) {
            text.append(tr("kept")).append(": ");
            if (equipment.getKey() == WATER) text.append(fluid(equipment.getValue()));
            else if (equipment.getKey() == JACKET) text.append(tr("tanks")).append(" × ").append(equipment.getValue());
            else text.append(stock(equipment.getKey()).getDefaultInstance().getHoverName().getString()).append(" × ").append(equipment.getValue());
            text.append('\n');
        }
        var budget = reserve();
        if (budget.drawMb() != 0) {
            text.append(tr("stop", downtime)).append("   ").append(tr("tanks")).append(": ")
                    .append(budget.tanks().isEmpty() ? tr("closed") : budget.tanks().getAsLong())
                    .append("   ").append(tr("floor", valve.floorBuckets()));
        }
        minecraft.keyboardHandler.setClipboard(text.toString().strip());
        var connection = minecraft.getConnection();
        if (connection != null) {
            var saved = new Sheet(plan, speedPercent, supply, fromOre, budget.tanks().orElse(-1), valve, cooler);
            COPIED.computeIfAbsent(connection, ignored -> new HashMap<>()).put(recipe, saved);
            registerEquipment(saved);
        }
        copiedTicks = TICKS_PER_SECOND * 2;
    }

    private record Alternative(String label, int speed, SteamSupply supply, ChipRoute route) {}

    private List<Alternative> candidates() {
        var choices = new ArrayList<Alternative>();
        if (product == MODULE) {
            for (var variant : List.of(new ChipRoute(false, false), new ChipRoute(false, true), new ChipRoute(true, false)))
                choices.add(new Alternative(chipLabel(variant), speedPercent, supply, variant));
        } else {
            for (boolean condense : List.of(false, true)) {
                var option = new SteamSupply(condense, supply.drive());
                String mode = tr(condense ? "return" : "vent");
                if (product == GRID) {
                    choices.add(new Alternative(mode + "   " + driveName(option), 100, option, chips));
                    var other = new SteamSupply(condense, supply.electricPump() ? Drive.SHAFT : Drive.ELECTRIC);
                    choices.add(new Alternative(mode + "   " + driveName(other), 100, other, chips));
                } else {
                    for (int speed : new int[]{100, 200})
                        choices.add(new Alternative(mode + "   " + speed + "%", speed, option, chips));
                }
            }
        }
        return choices;
    }

    private void choose(Alternative candidate) {
        supply = candidate.supply;
        speedPercent = candidate.speed;
        cooler = null;
        chips = candidate.route;
        pins.clear();
        page = Page.FLOW;
        trace = Trace.NONE;
        relayout();
    }

    private void drawChoices(GuiGraphicsExtractor g) {
        heading(g, "alternatives");
        var options = candidates();
        int line = (h - 98) / options.size();
        for (int i = 0; i < options.size(); i++) {
            var route = options.get(i);
            var p = WorkshopCircuit.size(product, target, route.speed, fromOre, route.supply, Map.of(), route.route, null);
            var m = WorkshopCircuit.meters(p, route.supply);
            int y = 54 + i * line;
            boolean selected = route.speed == speedPercent && route.supply.equals(supply) && route.route.equals(chips)
                    && cooler == null && pins.isEmpty();
            int units = p.banks().values().stream().mapToInt(b -> b.count()).sum() - count(p, GRID);
            pair(g, route.label(), tr("units", units), 14, y, split - 28, selected ? MINT : PAPER);
            pair(g, flowRate(m.freshMb()), power(m.generatedW()), 14, y + 12, split - 28, AMBER);
            if (selected) fill(g, 9, y, 11, y + 20, MINT);
        }
        center(g, fit(tr("compare.hint"), split - 16), split / 2, h - 39, SILVER);
    }
}
