package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.research.TechTree;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// A spring-loaded indexing head, not a second inventory. A row is bound
/// to the die that acknowledged it, never to a stream of observed item IDs.
/// Removing the head leaves that one job, its spent power and its parts intact.
public final class DieDrumEntity extends BlockEntity {
    public enum Phase {
        EMPTY, TURN, WORK, STOP, NO_TABLE, BUSY, SPARES, CLEAR, UNSUPPORTED, LOST, DONE, RESEARCH,
        READY, NO_BIN, NO_ROOM, DRY, SHELF, RETURNING
    }
    public static final int TURN = 16;
    private static final String KEY = "status.veilmatics.die_drum.";

    private KitDocketItem.@Nullable Bill bill;
    private int row, size, skipped;
    private long enteredAt = -100, ticket;
    private boolean issued, busy, inherited;
    private Phase phase = Phase.EMPTY;
    private Item sign = Items.AIR;
    private String project = "";
    private @Nullable Direction warehouse;
    // Count shipments made after engagement, not stock left in the
    // receiving bay. Never infer intent from the operator's hand on reload.
    private boolean extra;
    // An attached rack keeps the physical docket. Identify its one run even
    // if an operator immediately mounts another copy of the same order.
    private long rackRun;
    private int shutters, sector;
    private Item needed = Items.AIR;
    private int shortBy;
    private StudyFeed supply = StudyFeed.OPEN;

    public DieDrumEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.DIE_HEAD.get(), pos, state);
    }

    boolean stowed(long now) {
        // Clearing a trained order explicitly releases its place in the
        // sequence. Demolition must not do this on the operator's behalf.
        return !busy && bill == null && ticket == 0 && AssemblyRecovery.still(now, enteredAt, TURN);
    }

    public Phase phase() { return phase; }
    public StudyFeed supply() { return supply; }
    public int shutters() { return shutters; }
    public int sector() { return restocking() ? sector : row; }
    public boolean restocking() { return warehouse != null; }
    public boolean studyOrder() { return !project.isEmpty(); }
    public int line() { return row; }
    public int length() { return size; }
    public int skipped() { return skipped; }
    public long enteredAt() { return enteredAt; }
    public Item sign() { return sign; }

    private Direction side() { return getBlockState().getValue(DieDrumBlock.FACING); }

    int signal() {
        if (size == 0) return 0;
        if (restocking()) return phase == Phase.READY ? 15 : 1 + 12 * Integer.bitCount(shutters) / size;
        if (row == size) return skipped == 0 ? 15 : 14;
        return 1 + 12 * row / size;
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) wake(server, 2);
    }

    void wake(ServerLevel server, int ticks) {
        if (!busy && bill != null && row < size && !isRemoved())
            server.scheduleTick(worldPosition, getBlockState().getBlock(), ticks);
    }

    private boolean active(ServerLevel level) {
        return this.level == level && !isRemoved() && FreightBay.online(level, worldPosition)
                && level.getBlockEntity(worldPosition) == this;
    }

    boolean allowed(ServerLevel server, ServerPlayer viewer) {
        var press = worldPosition.relative(side());
        return active(server) && viewer.mayBuild() && !viewer.isSpectator()
                && viewer.isWithinBlockInteractionRange(worldPosition, 0)
                && server.mayInteract(viewer, worldPosition) && server.mayInteract(viewer, press);
    }

    private void publish(ServerLevel server) {
        if (!active(server)) return;
        var state = getBlockState();
        server.blockEntityChanged(worldPosition);
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        ComparatorOutput.updateTransport(server, worldPosition, state.getBlock());
    }

    private void engage(ServerLevel server) {
        issued = false;
        supply = StudyFeed.OPEN;
        if (bill == null || row >= size) {
            sign = Items.AIR;
            phase = bill == null ? Phase.EMPTY : Phase.DONE;
        } else {
            sign = bill.rows().get(row).item();
            enteredAt = server.getGameTime();
            phase = Phase.TURN;
            server.playSound(null, worldPosition, net.minecraft.sounds.SoundEvents.ITEM_FRAME_ROTATE_ITEM,
                    net.minecraft.sounds.SoundSource.BLOCKS, .32F, .92F + .04F * (row % 4));
        }
    }

    boolean accepted(long id) {
        return id != 0 && rackRun == id && bill != null && row < size;
    }

    boolean file(ServerLevel server, KitDocketItem.Bill sheet, long id, boolean fresh) {
        if (id == 0 || busy || !active(server) || bill != null && row < size) return false;
        var die = worldPosition.relative(side());
        if (!(TransportBlockEntity.present(server, die) instanceof JigTableEntity table) || !table.active(server))
            return false;
        mount(server, sheet, fresh);
        rackRun = id;
        setChanged();
        return true;
    }

    Component mount(ServerLevel server, KitDocketItem.Bill sheet) {
        return mount(server, sheet, false);
    }

    Component mount(ServerLevel server, KitDocketItem.Bill sheet, boolean additional) {
        return mount(server, sheet, "", null, additional);
    }

    Component restock(ServerLevel server, ServerPlayer viewer, KitDocketItem.Bill sheet) {
        if (busy || bill != null && row < size) return read();
        BlockPos bench = worldPosition.relative(side());
        if (!(TransportBlockEntity.present(server, bench) instanceof JigTableEntity table) || !table.active(server))
            return Component.translatable(KEY + "no_table");
        var bin = StockSchedule.at(server, table, null);
        if (bin == null || !server.mayInteract(viewer, bench.relative(bin.side())))
            return Component.translatable(KEY + "no_bin");
        if (!bin.fits(sheet)) return Component.translatable(KEY + "capacity");
        for (var line : sheet.rows()) {
            if (drawing(server, line) == null)
                return Component.translatable(KEY + "no_pattern", line.item().getDefaultInstance().getHoverName());
        }
        mount(server, sheet, "", bin.side(), false);
        return Component.translatable(KEY + "reserve", sheet.rows().size());
    }

    Component study(ServerLevel server, KitDocketItem.Bill sheet) {
        if (busy || bill != null && row < size) return read();
        var book = ResearchLedger.get(server);
        var topic = book.tech();
        if (topic == null) return Component.translatable(KEY + "no_study");
        var lines = sheet.rows().stream().filter(r -> book.requested(r.item()) > 0).toList();
        if (lines.isEmpty()) return Component.translatable(KEY + "no_samples", topic.title());
        mount(server, new KitDocketItem.Bill(lines), topic.id(), null, false);
        return Component.translatable(KEY + "following", topic.title(), lines.size());
    }

    private Component mount(ServerLevel server, KitDocketItem.Bill sheet, String topic,
                            @Nullable Direction store, boolean additional) {
        if (busy || bill != null && row < size) return read();
        rackRun = 0;
        extra = additional;
        project = topic;
        warehouse = store;
        shutters = sector = 0;
        inherited = false;
        bill = sheet;
        size = sheet.rows().size();
        row = skipped = 0;
        ticket = 0;
        engage(server);
        publish(server);
        wake(server, TURN);
        return read();
    }

    Component touch(ServerLevel server, boolean unclip) {
        if (busy || bill == null) return read();
        if (unclip) {
            rackRun = 0;
            bill = null;
            project = "";
            warehouse = null;
            extra = false;
            shutters = sector = 0;
            inherited = false;
            ticket = 0;
            size = row = skipped = 0;
        } else if (phase == Phase.UNSUPPORTED && !issued && !restocking()) {
            skipped++;
            row++;
        } else return read();
        engage(server);
        publish(server);
        wake(server, TURN);
        return unclip ? Component.translatable(KEY + "released") : read();
    }

    @Nullable ReturnLoop loop(ServerLevel server, BlockPos bin, Container spare) {
        if (warehouse == null || bill == null || row >= size || !active(server)
                || server.hasNeighborSignal(worldPosition)
                || !(TransportBlockEntity.present(server, worldPosition.relative(side())) instanceof JigTableEntity jig)
                || !jig.active(server) || ticket != 0 && !jig.signed(ticket)) return null;
        var stock = StockSchedule.at(server, jig, warehouse);
        return stock == null ? null : ReturnLoop.connect(server, bin, spare, stock, jig, bill.rows());
    }

    private @Nullable ReturnLoop loop(ServerLevel server) {
        return ReturnLoop.find(server, worldPosition.relative(side().getOpposite()));
    }

    boolean monitors(ServerLevel server, JigTableEntity table) {
        return restocking() && bill != null && row < size && active(server)
                && worldPosition.relative(side()).equals(table.getBlockPos())
                && (ticket == 0 || table.signed(ticket));
    }

    Item shortage() { return phase == Phase.DRY && shortBy > 0 ? needed : Items.AIR; }

    List<KitOrder> requests(ServerLevel server, JigTableEntity table) {
        if (phase != Phase.DRY || busy || bill == null || warehouse == null || !monitors(server, table)
                || server.hasNeighborSignal(worldPosition)
                || table.booked() || !table.isEmpty()
                || !table.canReturnOffcut(server, worldPosition.relative(side().getOpposite()))) return List.of();
        var at = StockSchedule.at(server, table, warehouse);
        return at == null ? List.of() : at.requests(server, bill, row, loop(server));
    }

    private static @Nullable JigPattern drawing(ServerLevel server, KitOrder row) {
        return row.tool() == 0 ? JigPattern.find(server, row.item(), null) : DieMark.resolve(server, row);
    }

    private Phase inspect(ServerLevel server, KitOrder line) {
        Direction forward = side();
        BlockPos press = worldPosition.relative(forward);
        if (!FreightBay.online(server, press) || !(server.getBlockEntity(press) instanceof JigTableEntity table)
                || !table.active(server)) return Phase.NO_TABLE;
        if (ticket != 0 && !table.signed(ticket)) return Phase.LOST;
        if (server.hasNeighborSignal(worldPosition)) return Phase.STOP;
        JigPattern change = null;
        if (restocking()) {
            var stock = StockSchedule.at(server, table, warehouse);
            if (stock == null) {
                shutters = 0;
                return Phase.NO_BIN;
            }
            if (issued) {
                if (table.product() != line.item() || table.dialGoal() > line.target()) return Phase.LOST;
                if (table.dialFilled() < table.dialGoal() && !table.defer(server, ticket))
                    return table.phase() == JigTableEntity.Phase.BLOCKED ? Phase.NO_ROOM : Phase.WORK;
            }
            if (table.booked()) return Phase.BUSY;
            if (phase == Phase.TURN && server.getGameTime() - enteredAt < TURN) return Phase.TURN;
            int cursor = issued ? (row + 1) % size : row;
            var next = stock.next(server, table, bill, cursor, loop(server));
            issued = false;
            shutters = next.filled();
            if (next.gap() != null) {
                needed = next.gap().part();
                shortBy = next.gap().units();
            }
            boolean changed = next.index() != row;
            row = next.index();
            line = bill.rows().get(row);
            sign = line.item();
            if (next.phase() == Phase.DRY && sign != table.product()
                    && !table.canReturnOffcut(server, worldPosition.relative(forward.getOpposite())))
                return Phase.SPARES;
            if (next.phase() != Phase.WORK) return next.phase();
            if (changed && table.product() != sign) {
                sector = (sector + 1) & 7;
                engage(server);
                return Phase.TURN;
            }
            line = line.resize(next.target());
            change = next.change();
        } else if (issued) {
            if (table.dialGoal() != line.target() || table.product() != line.item()) return Phase.LOST;
            supply = table.supply();
            if (table.dialFilled() < table.dialGoal() && supply != StudyFeed.SETTLED)
                return Phase.WORK;
            row++;
            engage(server);
            return phase;
        }
        if (server.getGameTime() - enteredAt < TURN) return Phase.TURN;
        if (studyOrder()) {
            supply = StudyFeed.demand(server, project, line.item());
            if (supply == StudyFeed.SETTLED) {
                row++;
                engage(server);
                return phase;
            }
            if (supply != StudyFeed.OPEN) return Phase.BUSY;
        }
        if (table.booked()) return Phase.BUSY;
        // An issued die belongs to the old workshop, not to today's unlock
        // catalogue. Only a change of product needs a newly learned pattern.
        // Leave the previous offcut in its slide until the change can start.
        if (!inherited && table.product() != line.item() && Manufacturing.missing(server, line.item()) != null)
            return Phase.RESEARCH;
        var pattern = drawing(server, line);
        if (pattern == null) return Phase.UNSUPPORTED;
        if (table.product() != line.item() || line.tool() != 0 && !table.holds(pattern)) {
            if (!table.isEmpty()) return Phase.CLEAR;
            if (table.slide() > 0 && !table.returnOffcut(server, worldPosition.relative(forward.getOpposite())))
                return Phase.SPARES;
        }
        if (!active(server) || !table.active(server) || ticket != 0 && !table.signed(ticket))
            return Phase.LOST;

        // Only mint a new serial on handoff. A reload or another controller
        // must never silently re-issue a job whose outlet has been emptied.
        long serial = UUID.randomUUID().getLeastSignificantBits() | 1L;
        if (!table.index(server, line, serial, inherited ? ticket : 0, project, warehouse, change, extra)) return Phase.BUSY;
        issued = true;
        ticket = serial;
        return Phase.WORK;
    }

    void step(ServerLevel server) {
        if (busy || !active(server) || bill == null || row >= size) return;
        busy = true;
        try {
            Phase old = phase;
            int prior = row, lamps = shutters, count = shortBy;
            Item material = needed;
            needed = Items.AIR;
            shortBy = 0;
            long serial = ticket;
            boolean accepted = issued;
            var previous = supply;
            supply = StudyFeed.OPEN;
            phase = inspect(server, bill.rows().get(row));
            if (old != phase || prior != row || lamps != shutters || previous != supply
                    || needed != material || count != shortBy) publish(server);
            else if (serial != ticket || accepted != issued) server.blockEntityChanged(worldPosition);
        } finally {
            busy = false;
        }
        wake(server, switch (phase) {
            case TURN -> (int) Math.clamp(TURN - (server.getGameTime() - enteredAt), 1, TURN);
            case WORK -> 5;
            case UNSUPPORTED, LOST, STOP -> 80;
            default -> 20;
        });
    }

    public Component stage() {
        if (supply == StudyFeed.SWITCHED) {
            var original = TechTree.find(project);
            if (original != null) return Component.translatable(KEY + "resume", original.title());
        }
        if (supply != StudyFeed.OPEN) return supply.label();
        if (extra && phase == Phase.WORK) return Component.translatable(KEY + "delivering");
        if (restocking() && phase == Phase.WORK) return Component.translatable(KEY + "restocking");
        if (phase == Phase.DRY && needed != Items.AIR && shortBy > 0)
            return Component.translatable(KEY + "missing", needed.getDefaultInstance().getHoverName(), shortBy);
        if (studyOrder() && phase == Phase.DONE && skipped == 0) return Component.translatable(KEY + "study_done");
        if (studyOrder() && phase == Phase.WORK) return Component.translatable(KEY + "study_work");
        if (phase == Phase.RESEARCH) {
            var tech = TechTree.forItem(sign);
            if (tech != null) return Component.translatable(KEY + "research", tech.title());
            return Component.translatable(KEY + "busy");
        }
        return Component.translatable(KEY + phase.name().toLowerCase(Locale.ROOT));
    }

    Component read() {
        if (bill == null || row >= size) return skipped == 0
                ? stage()
                : Component.translatable(KEY + "skipped", skipped, size);
        if (restocking() && phase == Phase.READY) return Component.translatable(KEY + "full", size);
        return Component.translatable(KEY + (studyOrder() ? "limit" : restocking() ? "floor" : extra ? "extra" : "row"),
                row + 1, size,
                sign.getDefaultInstance().getHoverName(),
                bill.rows().get(row).target(), stage());
    }

    /// The drum reads an order by reference: the player keeps the paper.
    /// A fresh run always starts at the first row with no shipment ticket.
    boolean controls(JigTableEntity jig) {
        return bill != null && ticket != 0 && jig.signed(ticket) && worldPosition.relative(side()).equals(jig.getBlockPos());
    }

    /// Never let a copied stock roll adopt an unrelated output chest.
    /// A plain roll keeps its original one-number-per-item format. An
    /// optional last field selects restocking (0) or an additional run (1).
    /// Never copy a receipt, remaining quantity or reservation.
    ModuleRule.Note blueprint(ModuleRule.Source source) {
        if (bill == null || studyOrder()) return ModuleRule.Note.EMPTY;
        var limits = new java.util.ArrayList<Integer>(bill.rows().size() + 1);
        // The product id is already in the plan. Carry only the chosen
        // whitelist index above the quantity; old zero-prefixed plans stand.
        for (var row : bill.rows()) limits.add(row.target() | row.tool() << 20);
        if (warehouse != null) {
            var press = worldPosition.relative(side());
            if (!source.inside(press) || !source.inside(press.relative(warehouse))
                    || !(TransportBlockEntity.present(source.level(), press) instanceof JigTableEntity jig))
                return ModuleRule.Note.EMPTY;
            var stock = StockSchedule.at(source.level(), jig, warehouse);
            if (stock == null || !stock.fits(bill)) return ModuleRule.Note.EMPTY;
            limits.add(0);
        } else if (extra) limits.add(1);
        return new ModuleRule.Note(limits,
                bill.rows().stream().map(row -> BuiltInRegistries.ITEM.getKey(row.item())).toList());
    }

    private static boolean mode(ModuleRule.Note note, int marker) {
        int count = note.ids().size();
        return count > 0 && note.numbers().size() == count + 1 && note.number(count) == marker;
    }

    /// Use the turned plan's product port, not the drum's orientation or
    /// a world address from the source plant. This is also checked when
    /// loading a previously archived drawing.
    static boolean fitsPlan(ModuleRule.Site site) {
        var note = site.note();
        if (!mode(note, 0)) return note.numbers().size() == note.ids().size() || mode(note, 1);
        var press = site.pos().relative(site.state().getValue(DieDrumBlock.FACING));
        var jig = site.planned(press);
        var ports = site.plannedPorts(press);
        if (ports == null || jig == null || !(jig.getBlock() instanceof JigTableBlock)) return false;
        var outlet = press.relative(ports.side(MachinePorts.Role.PRODUCT));
        var bin = site.planned(outlet);
        if (bin == null) return false;
        if (WorksCrateBlock.accepts(bin)) return true;
        if (!(bin.getBlock() instanceof PalletRackBlock)) return false;
        // Labels can be installed after the drum. Check the planned filter
        // here instead of depending on the order of placement.
        var label = AssemblyModules.item(site.plannedNote(outlet), 0);
        if (label == Items.AIR) return true;
        for (int i = 0; i < note.ids().size(); i++)
            if (AssemblyModules.item(note, i) != label) return false;
        return true;
    }

    boolean installRoll(ModuleRule.Site site) {
        if (bill != null || !fitsPlan(site)) return false;
        var note = site.note();
        if (note.ids().isEmpty()) return true;
        var server = site.level();
        var rows = new java.util.ArrayList<KitOrder>();
        KitDocketItem.Bill roll;
        try {
            for (int i = 0; i < note.ids().size(); i++) {
                int word = note.number(i);
                rows.add(new KitOrder(AssemblyModules.item(note, i), word & KitOrder.AMOUNT, word >>> 20));
            }
            roll = new KitDocketItem.Bill(rows);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
        if (mode(note, 0)) {
            var press = worldPosition.relative(side());
            if (!(server.getBlockEntity(press) instanceof JigTableEntity jig)) return false;
            var planned = site.plannedPorts(press);
            if (planned == null) return false;
            var bin = StockSchedule.at(server, jig, planned.side(MachinePorts.Role.PRODUCT));
            if (bin == null || !bin.fits(roll)) return false;
            warehouse = bin.side();
        }
        extra = mode(note, 1);
        bill = roll;
        inherited = false;
        size = rows.size();
        sign = rows.getFirst().item();
        enteredAt = server.getGameTime();
        phase = Phase.TURN;
        return true;
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        if (bill == null) return;
        out.store("sheet", KitDocketItem.Bill.CODEC, bill);
        if (extra) out.putBoolean("extra", true);
        if (studyOrder()) out.putString("study", project);
        if (warehouse != null) {
            out.putString("shelf", warehouse.getSerializedName());
            out.putInt("shutters", shutters);
            out.putInt("sector", sector);
        }
        out.putInt("row", row);
        out.putInt("missed", skipped);
        if (rackRun != 0) out.putLong("rack_run", rackRun);
        out.putLong("signed", ticket);
        out.putBoolean("inherited", inherited);
        out.putBoolean("active", issued);
        out.putLong("turned", enteredAt);
        out.putInt("mode", phase.ordinal());
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        enteredAt = input.getLongOr("turned", -100);
        project = input.getStringOr("study", "");
        warehouse = project.isEmpty() ? input.read("shelf", Direction.CODEC).orElse(null) : null;
        extra = warehouse == null && project.isEmpty() && input.getBooleanOr("extra", false);
        shutters = input.getIntOr("shutters", 0) & ((1 << KitOrder.LINES) - 1);
        sector = input.getIntOr("sector", 0) & 7;
        supply = StudyFeed.read(input.getIntOr("supply", 0));
        phase = Phase.values()[Math.clamp(input.getIntOr("mode", 0), 0, Phase.values().length - 1)];
        if (input.getBooleanOr("cap", false)) {
            size = Math.clamp(input.getIntOr("n", 0), 0, KitOrder.LINES);
            row = Math.clamp(input.getIntOr("i", 0), 0, size);
            skipped = Math.clamp(input.getIntOr("missed", 0), 0, row);
            sign = input.read("mark", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
            needed = input.read("part", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
            shortBy = input.getIntOr("short", 0);
            return;
        }
        bill = input.read("sheet", KitDocketItem.Bill.CODEC).orElse(null);
        size = bill == null ? 0 : bill.rows().size();
        row = Math.clamp(input.getIntOr("row", 0), 0, size);
        shutters &= (1 << size) - 1;
        skipped = Math.clamp(input.getIntOr("missed", 0), 0, row);
        ticket = input.getLongOr("signed", 0);
        rackRun = input.getLongOr("rack_run", 0);
        issued = input.getBooleanOr("active", false);
        // Before research existed a signed sheet could already be halfway
        // through a multi-die run. Its matching bench may finish this roll
        // only. A blank drum, fresh docket or copied layout gets no permit.
        inherited = ticket != 0 && row < size && phase != Phase.RESEARCH && input.getBooleanOr("inherited", true);
        sign = bill == null || row >= size ? Items.AIR : bill.rows().get(row).item();
        if (row == size) phase = bill == null ? Phase.EMPTY : Phase.DONE;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        // The client needs the public plate, not an operator's full order.
        var out = new CompoundTag();
        out.putBoolean("cap", true);
        if (extra) out.putBoolean("extra", true);
        if (studyOrder()) out.putString("study", project);
        if (warehouse != null) {
            out.putString("shelf", warehouse.getSerializedName());
            out.putInt("shutters", shutters);
            out.putInt("sector", sector);
        }
        if (supply != StudyFeed.OPEN) out.putInt("supply", supply.ordinal());
        out.putInt("mode", phase.ordinal());
        out.putInt("i", row);
        out.putInt("n", size);
        if (skipped > 0) out.putInt("missed", skipped);
        out.putLong("turned", enteredAt);
        if (phase == Phase.DRY && needed != Items.AIR) {
            out.putString("part", BuiltInRegistries.ITEM.getKey(needed).toString());
            out.putInt("short", shortBy);
        }
        if (sign != Items.AIR) out.putString("mark", BuiltInRegistries.ITEM.getKey(sign).toString());
        return out;
    }
}
