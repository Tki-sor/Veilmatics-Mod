package io.github.tki_sor.veilmatics.server;

import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.jspecify.annotations.Nullable;

/// Server-side transfer of installation details only. A drawing never
/// contains a BlockEntity, an inventory, or an unrestricted component tag.
/// Implementations are stateless. The owning server chooses the rule based
/// on a real block; a client may request a site but cannot supply a shell.
public interface ModuleRule {
    boolean matches(BlockState live);

    /// Start at defaultBlockState and keep only the physical design.
    /// Drop ongoing work, storage, charge, fluid, heat and live signals.
    BlockState shell(BlockState live);

    /// Reject a cut through a required assembly. inside means an actual
    /// supported member in this drawing, not just its enclosing cuboid.
    default boolean complete(Source source) { return true; }

    /// Opt-in to whole-cell recovery. The caller has checked the original
    /// shell and settings, permissions and neighbouring supports. Return true
    /// only if the installed unit is empty, settled, has no externally owned
    /// work and can be removed *without* dropping anything by itself. The
    /// refund is exactly material(shell,note) plus extras(shell,note).
    default boolean removable(Source source) { return false; }

    /// Whitelist controls (e.g. a recipe number and a plain item filter).
    default Note read(Source source) { return Note.EMPTY; }

    /// One normal placeable item per occupied position. Multi-block parts
    /// that are bought with the controller may override this with null.
    default @Nullable Item material(BlockState shell, Note note) { return shell.getBlock().asItem(); }

    /// Every copied physical component beyond the shell must be paid for.
    default List<Cost> extras(BlockState shell, Note note) { return List.of(); }

    /// The default turns all directions and axes, including individually
    /// named arms. A bespoke enum (e.g. a bend) may need a further turn.
    default BlockState rotate(BlockState shell, Rotation rotation) { return turn(shell, rotation); }

    /// Additional sockets on the unturned shell, packed as 1 << side.ordinal().
    /// MachinePorts are captured and rotated separately by the coordinator.
    default int sockets(BlockState shell, Note note) { return 0; }

    /// Pure site hooks. The plan includes all destination shells, already
    /// rotated, even when the physical blocks have not yet been installed.
    /// Keep neighbouring lines isolated; never write in a preview.
    default BlockState place(Site site) { return site.state(); }
    default boolean valid(Site site) { return true; }
    default ModuleIssue readiness(Site site) { return valid(site) ? ModuleIssue.CLEAR : ModuleIssue.SUPPORT; }
    default int conflict(Site site) { return 0; }

    /// Run only after every shell is present and machine ports are in place.
    /// Restore approved controls on the new unit only. Returning false
    /// aborts this installation; no delivery/production may be triggered.
    default boolean install(Site site) { return true; }

    /// Recheck calculated links after a successful installation. Keep
    /// construction completely separate from purchases and commissioning.
    default void ready(Site site) {}

    record Source(ServerLevel level, BlockPos pos, BlockState live, @Nullable MachinePorts ports,
                  Predicate<BlockPos> included) {
        public boolean inside(BlockPos p) { return included.test(p); }
    }

    interface Draft {
        @Nullable BlockState planned(BlockPos pos);
        @Nullable MachinePorts plannedPorts(BlockPos pos);
        default Note plannedNote(BlockPos pos) { return Note.EMPTY; }
    }

    /// state and ports are in destination coordinates. note is the original
    /// control specification. Use rotation for local arm destinations.
    record Site(ServerLevel level, BlockPos pos, BlockState state, Note note, Rotation rotation,
                @Nullable MachinePorts ports, Draft drawing) {
        public @Nullable BlockState planned(BlockPos other) { return drawing.planned(other); }
        public @Nullable MachinePorts plannedPorts(BlockPos other) { return drawing.plannedPorts(other); }
        public Note plannedNote(BlockPos other) { return drawing.plannedNote(other); }
        public boolean inside(BlockPos other) { return planned(other) != null; }
        public BlockPos relative(BlockPos sourceDelta) { return pos.offset(sourceDelta.rotate(rotation)); }
    }

    record Cost(Item item, int count) {
        public Cost {
            if (item == null || item == Items.AIR || count <= 0 || count > LoomContents.LIMIT * io.github.tki_sor.veilmatics.simulation.ModuleSpan.CELLS)
                throw new IllegalArgumentException("Invalid part cost");
        }
        public Cost(ItemLike part, int count) { this(part.asItem(), count); }
        public Cost(ItemLike part) { this(part, 1); }
    }

    /// Human setpoints and registered names only. The limits apply even
    /// to a saved drawing or an unexpectedly elaborate third-party filter.
    record Note(List<Integer> numbers, List<Identifier> ids) {
        public static final int MAX_NUMBERS = 2 + 4 * LoomContents.LIMIT, MAX_IDS = 32;
        public static final Note EMPTY = new Note(List.of(), List.of());

        public Note {
            if (numbers.size() > MAX_NUMBERS || ids.size() > MAX_IDS)
                throw new IllegalArgumentException("Too many drawing controls");
            numbers = List.copyOf(numbers);
            ids = List.copyOf(ids);
        }

        public static Note of(int... numbers) {
            return numbers.length == 0 ? EMPTY : new Note(java.util.Arrays.stream(numbers).boxed().toList(), List.of());
        }

        public int number(int index, int fallback) {
            return index >= 0 && index < numbers.size() ? numbers.get(index) : fallback;
        }

        public int number(int index) { return number(index, 0); }

        public @Nullable Identifier id(int index) {
            return index >= 0 && index < ids.size() ? ids.get(index) : null;
        }
    }

    static int bit(Direction direction) { return 1 << direction.ordinal(); }

    static int turn(int mask, Rotation rotation) {
        int result = 0;
        for (var side : Direction.values()) if ((mask & bit(side)) != 0)
            result |= bit(rotation.rotate(side));
        return result;
    }

    static BlockState turn(BlockState shell, Rotation rotation) {
        if (rotation == Rotation.NONE) return shell;
        return orient(shell,rotation::rotate);
    }

    static BlockState orient(BlockState shell, java.util.function.UnaryOperator<Direction> turn) {
        BlockState result = shell;
        for (var key : shell.getProperties()) {
            var value = shell.getValue(key);
            if (value instanceof Direction side) {
                result = set(result, key, turn.apply(side));
            } else if (value instanceof Direction.Axis axis && axis.isHorizontal()) {
                result = set(result, key, turn.apply(axis == Direction.Axis.X
                        ? Direction.EAST : Direction.NORTH).getAxis());
            } else {
                var side = switch (key.getName()) {
                    case "north" -> Direction.NORTH;
                    case "east" -> Direction.EAST;
                    case "south" -> Direction.SOUTH;
                    case "west" -> Direction.WEST;
                    default -> null;
                };
                if (side == null) continue;
                var target = shell.getBlock().getStateDefinition().getProperty(turn.apply(side).getSerializedName());
                if (target == null) throw new IllegalArgumentException("Incomplete compass: " + shell);
                result = set(result, target, value);
            }
        }
        return result;
    }

    private static <T extends Comparable<T>> BlockState set(BlockState state, Property<T> key, Object value) {
        for (T choice : key.getPossibleValues())
            if (choice.equals(value)) return state.setValue(key, choice);
        throw new IllegalArgumentException("Unsupported turn of " + state + ": " + key.getName());
    }

    /// Safe alternative to copying a live state then trying to subtract
    /// every piece of work-in-progress introduced in future versions.
    static BlockState keep(BlockState live, Property<?>... properties) {
        BlockState shell = live.getBlock().defaultBlockState();
        for (var key : properties) if (live.hasProperty(key)) shell = keep(live, shell, key);
        return shell;
    }

    private static <T extends Comparable<T>> BlockState keep(BlockState live, BlockState shell, Property<T> key) {
        return shell.setValue(key, live.getValue(key));
    }
}
