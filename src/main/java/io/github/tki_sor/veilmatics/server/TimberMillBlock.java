package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A dry resaw cuts a fifth plank from the flitches. A player-laid crown
/// recovers the fibres left in the kerf. A shared or partly unloaded crown
/// stops the saw instead of silently switching back to the dry recipe.
public final class TimberMillBlock extends MineralMillBlock {
    public static final int WORK_J = 6000, CYCLE = 60, CAPACITY_MB = 4000, PLANKS = 5, MAX = 8;
    private static final int ROW = MAX + 1;
    private static final int ERROR = 110;
    private static final VoxelShape BED = Block.box(0, 0, 0, 16, 13, 16);
    static final PlantShape CROWN = new PlantShape(MAX, 6,
            s -> s.getBlock() instanceof TimberMillBlock,
            s -> s.getBlock() instanceof PulpScreenBlock,
            (from, face, to) -> from.getBlock() instanceof PulpScreenBlock || face == Direction.UP);

    public record Species(Item log, Item wood, Item peeled, Item heart, Item planks) {
        boolean matches(Item item) {
            return item == log || item == wood || item == peeled || item == heart;
        }
    }

    public static final java.util.List<Species> TREES = java.util.List.of(
            new Species(Items.OAK_LOG, Items.OAK_WOOD, Items.STRIPPED_OAK_LOG,
                    Items.STRIPPED_OAK_WOOD, Items.OAK_PLANKS),
            new Species(Items.SPRUCE_LOG, Items.SPRUCE_WOOD, Items.STRIPPED_SPRUCE_LOG,
                    Items.STRIPPED_SPRUCE_WOOD, Items.SPRUCE_PLANKS),
            new Species(Items.BIRCH_LOG, Items.BIRCH_WOOD, Items.STRIPPED_BIRCH_LOG,
                    Items.STRIPPED_BIRCH_WOOD, Items.BIRCH_PLANKS),
            new Species(Items.JUNGLE_LOG, Items.JUNGLE_WOOD, Items.STRIPPED_JUNGLE_LOG,
                    Items.STRIPPED_JUNGLE_WOOD, Items.JUNGLE_PLANKS),
            new Species(Items.ACACIA_LOG, Items.ACACIA_WOOD, Items.STRIPPED_ACACIA_LOG,
                    Items.STRIPPED_ACACIA_WOOD, Items.ACACIA_PLANKS),
            new Species(Items.DARK_OAK_LOG, Items.DARK_OAK_WOOD, Items.STRIPPED_DARK_OAK_LOG,
                    Items.STRIPPED_DARK_OAK_WOOD, Items.DARK_OAK_PLANKS),
            new Species(Items.MANGROVE_LOG, Items.MANGROVE_WOOD, Items.STRIPPED_MANGROVE_LOG,
                    Items.STRIPPED_MANGROVE_WOOD, Items.MANGROVE_PLANKS),
            new Species(Items.CHERRY_LOG, Items.CHERRY_WOOD, Items.STRIPPED_CHERRY_LOG,
                    Items.STRIPPED_CHERRY_WOOD, Items.CHERRY_PLANKS),
            new Species(Items.PALE_OAK_LOG, Items.PALE_OAK_WOOD, Items.STRIPPED_PALE_OAK_LOG,
                    Items.STRIPPED_PALE_OAK_WOOD, Items.PALE_OAK_PLANKS));

    private static int species(Item wood) {
        for (var i = 0; i < TREES.size(); ++i) if (TREES.get(i).matches(wood)) return i + 1;
        return 0;
    }

    public TimberMillBlock(BlockBehaviour.Properties properties) {
        super(properties, WORK_J, CYCLE, 0);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return BED;
    }

    @Override public int tankCapacity() { return CAPACITY_MB; }
    @Override boolean accepts(Item material) { return species(material) != 0; }
    @Override Cuts cuts(BlockState state, Item material) {
        int type = species(material);
        return new Cuts(pack(type, 0), TREES.get(type - 1).planks(), PLANKS, null, 0);
    }

    @Override int tooling(Level level, BlockPos pos) { return screens(level, pos); }
    @Override int rinse(int tooling) { return water(tooling); }
    @Override int idleProgram(int tooling) { return pack(0, tooling); }

    @Override Cuts finish(Cuts dry, int tooling) {
        if (tooling == 0) return dry;
        return new Cuts(pack(unpack(dry.program()) / ROW, tooling), dry.product(), PLANKS,
                Items.PAPER, sheets(tooling));
    }

    public static int sheets(int plates) { return plates >= 4 ? 2 : plates > 0 ? 1 : 0; }
    public static int water(int plates) { return plates > 0 ? 1100 - 100 * Math.min(MAX, plates) : 0; }

    public static int screens(Level level, BlockPos pos) {
        var view = CROWN.read(level, pos);
        return switch (view.status()) {
            case READY -> view.parts().size();
            case EMPTY -> 0;
            case TOO_LARGE -> -1;
            case CONFLICT -> -2;
            default -> -3;
        };
    }

    // MachinePortsMenu shares a single program byte. Bit 2 belongs to PAID.
    private static int pack(int species, int plates) {
        int raw = plates < 0 ? ERROR - plates : species * ROW + plates;
        return (raw & 3) | (raw & ~3) << 1;
    }

    private static int unpack(int code) { return (code & 3) | (code & 248) >>> 1; }
    public static int screens(int program) {
        int raw = unpack(program);
        return raw > ERROR ? ERROR - raw : raw % ROW;
    }
    public static Species wood(int program) {
        int n = unpack(program) / ROW;
        return TREES.get(n > 0 && n <= TREES.size() ? n - 1 : 0);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state, level, pos, old, moved);
        if (!old.is(this)) CROWN.changed(level, pos);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        CROWN.changed(level, pos);
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
    }

    @Override int strokeMark(int beforeJ, int endPercent) { return 100 * beforeJ / WORK_J; }

    @Override int program(Cuts cut, MachinePorts ports) {
        var entry = CellEnvelope.port(ports.front(), ports.side(MachinePorts.Role.FEED));
        return cut.program() | (1 + entry.ordinal()) << 8;
    }

    public static int colorIndex(int program) { return Math.clamp(unpack(program) / ROW - 1, 0, TREES.size() - 1); }
    public static int demonstration(int kind, int screens) { return pack(kind + 1, screens); }

    public static Component reading(int count) {
        if (count < 0) return Component.translatable("status.veilmatics.timber_mill.error." + -count);
        if (count == 0) return Component.translatable("status.veilmatics.timber_mill.dry", PLANKS);
        return Component.translatable("status.veilmatics.timber_mill.wet", count, PLANKS, sheets(count), water(count));
    }

    @Override void delivered(ServerLevel level, int program) {}

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        if (ProcessBuffer.bucket(stack))
            return ProcessBuffer.interact(stack, state, level, pos, player, hand, hit.getDirection());
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer actor) MachinePortsMenu.open(actor, pos);
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return reading(screens(level, pos));
    }
}
