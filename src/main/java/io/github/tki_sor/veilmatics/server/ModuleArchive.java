package io.github.tki_sor.veilmatics.server;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tki_sor.veilmatics.server.ModuleDrawing.Part;
import io.github.tki_sor.veilmatics.server.ModuleRule.Note;
import io.github.tki_sor.veilmatics.server.ModuleShelf.Binding;
import io.github.tki_sor.veilmatics.server.ModuleShelf.Card;
import io.github.tki_sor.veilmatics.simulation.ModulePlot;
import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;

/// Per-player, per-world plans. Only the server can mint a saved page. Names
/// of blocks, item filters and roles survive numeric ID reassignment. There
/// are no absolute coordinates, sampled power, active claims or live cargo.
final class ModuleArchive extends SavedData {
    private static final int FORMAT = 1;
    private static final Rotation[] TURNS = Rotation.values();
    private static final Codec<Note> SETTINGS = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.listOf(0, Note.MAX_NUMBERS).fieldOf("knobs").forGetter(Note::numbers),
            Identifier.CODEC.listOf(0, Note.MAX_IDS).fieldOf("filters").forGetter(Note::ids)
    ).apply(i, Note::new));

    private record Jack(String name, Direction side) {
        static final Codec<Jack> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("role").forGetter(Jack::name),
                Direction.CODEC.fieldOf("face").forGetter(Jack::side)
        ).apply(i, Jack::new));
    }

    private record Panel(String type, Direction front, List<Jack> sockets) {
        static final Codec<Panel> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("model").forGetter(Panel::type),
                Direction.CODEC.fieldOf("front").forGetter(Panel::front),
                Jack.CODEC.listOf(0, MachinePorts.Role.values().length).fieldOf("sockets").forGetter(Panel::sockets)
        ).apply(i, Panel::new));

        static Panel cut(MachinePorts ports) {
            var sockets = new ArrayList<Jack>();
            for (var role : ports.type().roles()) sockets.add(new Jack(role.name(), ports.side(role)));
            return new Panel(ports.type().name(), ports.front(), sockets);
        }

        MachinePorts install(PortStencil stencil) {
            if (!stencil.name().equals(type)) throw new IllegalArgumentException("Changed port type");
            var seen = new HashSet<MachinePorts.Role>();
            var result = new MachinePorts(stencil, front, 0);
            for (var socket : sockets) {
                var role = MachinePorts.Role.valueOf(socket.name);
                if (!seen.add(role)) throw new IllegalArgumentException("Repeated port");
                result = result.with(role, socket.side);
            }
            if (!result.valid() || !seen.containsAll(stencil.roles())) throw new IllegalArgumentException("Missing port");
            return result;
        }
    }

    private record Cell(BlockPos delta, BlockState shell, Note note, Optional<Panel> panel, int open, int links) {
        static final Codec<Cell> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("offset").forGetter(Cell::delta),
                BlockState.CODEC.fieldOf("block").forGetter(Cell::shell),
                SETTINGS.fieldOf("settings").forGetter(Cell::note),
                Panel.CODEC.optionalFieldOf("panel").forGetter(Cell::panel),
                Codec.intRange(0, 63).fieldOf("ports").forGetter(Cell::open),
                Codec.intRange(0, 63).fieldOf("seams").forGetter(Cell::links)
        ).apply(i, Cell::new));

        static Cell cut(Part part) {
            return new Cell(part.offset(), part.shape(), part.note(), Optional.ofNullable(part.ports()).map(Panel::cut),
                    part.open(), part.links());
        }

        Part part() {
            var rule = ModuleDrawing.rule(shell);
            if (rule == null || rule.shell(shell) != shell)
                throw new IllegalArgumentException("Not a supported installable shell");
            var stencil = PortStencil.of(shell);
            if ((stencil != null) != panel.isPresent()) throw new IllegalArgumentException("Changed terminal");
            var ports = stencil == null ? null : panel.orElseThrow().install(stencil);
            return new Part(delta, rule, shell, note, ports, open, links);
        }
    }

    record Page(String title, Binding layout, ModuleDrawing drawing) {
        Card card(int slot) {
            var span = drawing.span.turn(layout.turns());
            var rot = TURNS[layout.turns()];
            int[] grid = new int[span.depth()];
            for (var part : drawing.parts) {
                var d = part.offset().rotate(rot);
                grid[d.getZ() - Math.min(0, span.z())] |= 1 << (d.getX() - Math.min(0, span.x()));
            }
            int icon = drawing.rated.isEmpty() ? Item.getId(drawing.bill.getFirst().item())
                    : drawing.rated.keySet().iterator().next();
            return new Card(slot, title, layout, icon, drawing.parts.size(), span.width(), span.height(),
                    span.depth(), drawing.drawWatts, Arrays.stream(grid).boxed().toList());
        }
    }

    private record Sheet(int version, String title, int turns, int gap, Direction repeat, int anchor,
                         BlockPos end, List<Cell> cells) {
        static final Codec<Sheet> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("version").forGetter(Sheet::version),
                Codec.string(0, ModuleShelf.NAME).fieldOf("title").forGetter(Sheet::title),
                Codec.intRange(0, 3).fieldOf("turns").forGetter(Sheet::turns),
                Codec.intRange(0, 32).fieldOf("gap").forGetter(Sheet::gap),
                Direction.CODEC.fieldOf("direction").forGetter(Sheet::repeat),
                Codec.intRange(-1, ModulePlot.ADDRESSES-1).optionalFieldOf("anchor",-1).forGetter(Sheet::anchor),
                BlockPos.CODEC.fieldOf("extent").forGetter(Sheet::end),
                Cell.CODEC.listOf(1, ModuleSpan.CELLS).fieldOf("parts").forGetter(Sheet::cells)
        ).apply(i, Sheet::new));

        static Sheet cut(Page page) {
            var span = page.drawing.span;
            return new Sheet(FORMAT, page.title, page.layout.turns(), page.layout.gap(), page.layout.repeat(), page.layout.anchor(),
                    new BlockPos(span.x(), span.y(), span.z()), page.drawing.parts.stream().map(Cell::cut).toList());
        }

        Page open() {
            if (version != FORMAT || !ModuleShelf.label(title)) throw new IllegalArgumentException("Unknown plan");
            var span = new ModuleSpan(end.getX(), end.getY(), end.getZ());
            var parts = new ArrayList<Part>(cells.size());
            var seen = new HashSet<BlockPos>();
            for (var cell : cells) {
                var p = cell.delta;
                if (!span.contains(p.getX(), p.getY(), p.getZ()) || !seen.add(p))
                    throw new IllegalArgumentException("Position outside drawing or used twice");
                parts.add(cell.part());
            }
            if (anchor >= 0) {
                int key = new ModulePlot(span,turns).resolve(anchor);
                if (key < 0 || !seen.contains(new BlockPos(span.dx(key),span.dy(key),span.dz(key))))
                    throw new IllegalArgumentException("Anchor must identify a real part");
            }
            // Re-price with the current installation rules, not a historic bill.
            return new Page(title, new Binding(turns, gap, repeat, anchor), new ModuleDrawing(span,parts));
        }
    }

    /// Isolate old records. If an adapter is removed, its card remains on
    /// the shelf intact and no other player's (or other slot's) data is lost.
    private record Pocket(int slot, CompoundTag record) {
        static final Codec<Pocket> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, ModuleShelf.SLOTS-1).fieldOf("slot").forGetter(Pocket::slot),
                CompoundTag.CODEC.fieldOf("pattern").forGetter(Pocket::record)
        ).apply(i, Pocket::new));

        Page unpack() {
            return readPrint(record);
        }
    }

    static CompoundTag print(Page page) {
        return (CompoundTag) Sheet.CODEC.encodeStart(NbtOps.INSTANCE,Sheet.cut(page)).getOrThrow();
    }

    static Page readPrint(CompoundTag print) {
        return Sheet.CODEC.parse(NbtOps.INSTANCE, print).getOrThrow().open();
    }

    static final Codec<ModuleArchive> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("revision").forGetter(ModuleArchive::revision),
            Pocket.CODEC.listOf(0, ModuleShelf.SLOTS).fieldOf("drawings").forGetter(ModuleArchive::pockets)
    ).apply(i, ModuleArchive::new));
    private long revision;
    private final Pocket[] records = new Pocket[ModuleShelf.SLOTS];
    private final Page[] pages = new Page[ModuleShelf.SLOTS];

    ModuleArchive() {}

    private ModuleArchive(long revision, List<Pocket> entries) {
        this.revision = Math.max(0,revision);
        for (var pocket : entries) {
            int slot = pocket.slot;
            records[slot] = pocket;
            try {
                pages[slot] = pocket.unpack();
            } catch (RuntimeException invalid) {
                pages[slot] = null;
            }
        }
    }

    static ModuleArchive shelf(ServerPlayer player) {
        var id = ModuleNet.id("modules/"+player.getUUID());
        var key = new SavedDataType<>(id,ModuleArchive::new,CODEC);
        return player.level().getServer().overworld().getDataStorage().computeIfAbsent(key);
    }

    long revision() { return revision; }
    @Nullable Page get(int slot) { return pages[slot]; }
    boolean occupied(int slot) { return records[slot] != null; }

    private List<Pocket> pockets() {
        return Arrays.stream(records).filter(java.util.Objects::nonNull).toList();
    }

    List<Card> cards() {
        var cards = new ArrayList<Card>();
        for (int i=0; i<records.length; i++) if (records[i] != null) {
            var page = pages[i];
            cards.add(page == null ? new Card(i, "", Binding.DEFAULT, 0, 0, 0, 0, 0, 0, List.of())
                    : page.card(i));
        }
        return List.copyOf(cards);
    }

    boolean replace(int slot, @Nullable Page value) {
        if (value == null) {
            records[slot] = null;
            pages[slot] = null;
        } else {
            try {
                var encoded = print(value);
                var record = new Pocket(slot,encoded);
                var page = record.unpack();
                if (!page.drawing.parts.equals(value.drawing.parts)) return false;
                records[slot] = record;
                pages[slot] = page;
            } catch (RuntimeException invalid) {
                return false;
            }
        }
        revision = revision == Long.MAX_VALUE ? 1L : revision+1L;
        setDirty();
        return true;
    }
}
