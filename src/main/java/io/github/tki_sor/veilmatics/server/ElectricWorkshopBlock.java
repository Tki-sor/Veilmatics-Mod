package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.SlotChange;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.TriState;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlastFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.ticks.TickPriority;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// 工位直连保留一批进出料；仓储仍可接任意工作面。整批校验完成后才取用工艺水和电力。
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public class ElectricWorkshopBlock extends Block implements PowerProbeItem.LocalReadout, ProcessBuffer.Host {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final int AUTO = 0, PRIMARY = 1, IRON = 2, COPPER = 3, SPECIAL = 4;
    private static final int CABLE = 5, SHAFT = 6, DRIVE = 7, BELT = 8;
    public static final IntegerProperty RECIPE = IntegerProperty.create("recipe", AUTO, SPECIAL);
    public static final IntegerProperty ASSEMBLY_RECIPE = IntegerProperty.create("recipe", AUTO, BELT);
    private static final String STATUS = "status.veilmatics.electric.";
    private static final int INTERVAL = Electrical.WORKSHOP_TICKS;
    private static final int NUGGETS_PER_INGOT = 9;
    private static final int FLUX_NUGGETS = 3;
    private static final int CHIPS_PER_CELL = 4;
    private final boolean assemblesCells;

    public static ElectricWorkshopBlock electrolysis(BlockBehaviour.Properties properties) {
        return new ElectricWorkshopBlock(properties, false);
    }

    public static ElectricWorkshopBlock assembly(BlockBehaviour.Properties properties) {
        return new Assembler(properties);
    }

    /// 批量装配零件须用样品锁定，不自动取走共桶备料。
    private static final class Assembler extends ElectricWorkshopBlock {
        private Assembler(BlockBehaviour.Properties properties) {
            super(properties, true);
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING, ASSEMBLY_RECIPE);
        }
    }

    private ElectricWorkshopBlock(BlockBehaviour.Properties properties, boolean assemblesCells) {
        super(properties);
        this.assemblesCells = assemblesCells;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(recipeProperty(), AUTO));
    }

    private IntegerProperty recipeProperty() {
        return assemblesCells ? ASSEMBLY_RECIPE : RECIPE;
    }

    /// 方块只同步锁定的工艺；自动模式下不猜测机器将选哪批料。
    public @Nullable Component recipeLabel(BlockState state) {
        int mode = state.getValue(recipeProperty());
        return mode == AUTO ? null : Component.translatable(STATUS + "mode." + recipe(mode).key);
    }

    int lockedProductId(BlockState state) {
        int mode = state.getValue(recipeProperty());
        return mode == AUTO ? 0 : Item.getId(recipe(mode).product());
    }

    public @Nullable Item lockedSample(BlockState state) {
        if (!state.is(this)) return null;
        int mode = state.getValue(recipeProperty());
        return mode == AUTO ? null : recipe(mode).sample();
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, RECIPE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        return assemblesCells ? AssemblyEnvelope.shape(facing) : CellEnvelope.shape(facing);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) server.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var tank = ProcessBuffer.get(level, pos, false);
        if (tank != null && tank.hatch != null) tank.hatch.flush(level);
        if (tank != null) {
            tank.checkingOutputs = true;
            tank.refused = null;
        }
        Cycle cycle;
        try {
            cycle = evaluate(level, pos, state, Intent.RUN);
        } finally {
            if (tank != null) tank.checkingOutputs = false;
        }
        Recipe active = cycle.mode == AUTO ? null : recipe(cycle.mode);
        boolean produced = active != null && cycle.phase.equals(active.key);
        if (tank != null && active != null && !cycle.phase.equals("unloaded") && !cycle.phase.equals("paused")) {
            // Only the charged-cell path sets assemblyTicks. Its one accepted
            // stroke releases four chips, not four separate electric batches.
            boolean cell = cycle.assemblyTicks > 0 || cycle.phase.startsWith("quad_");
            int delivered = !produced ? 0 : cell ? CHIPS_PER_CELL : active.outputAmount;
            WorkshopMeter.observe(tank, level.getGameTime(), active.product(), delivered, !cell);
        }
        boolean blockedResidue = switch (cycle.phase) {
            case "byproduct", "iron_byproduct", "plate_byproduct", "nugget_drop_wait", "flux_full", "quad_return" -> true;
            default -> false;
        };
        int lamp = blockedResidue ? ProcessBuffer.JAMMED : switch (cycle.phase) {
            case "paused", "unloaded" -> ProcessBuffer.PAUSED;
            case "water" -> ProcessBuffer.DRY;
            case "power" -> ProcessBuffer.UNPOWERED;
            case "staged" -> ProcessBuffer.RUNNING;
            case "full", "quad_output", "cable_front" -> ProcessBuffer.JAMMED;
            default -> produced ? ProcessBuffer.RUNNING : ProcessBuffer.NO_STOCK;
        };
        // Snapshot the faces for this hand-off. A client never checks a surrounding
        // container; a disconnected output may have no visible neighbour to infer it from.
        int outlets = produced || lamp == ProcessBuffer.JAMMED
                ? CellEnvelope.outlets(MachinePorts.resolve(level, pos, state), blockedResidue) : Port.DEFAULT;
        // Keep the fault on the physical socket that refused this batch, even
        // when two sockets share a face or the player has moved the cell inlet.
        Role fault = switch (lamp) {
            case ProcessBuffer.JAMMED -> blockedResidue ? Role.BYPRODUCT : Role.PRODUCT;
            case ProcessBuffer.NO_STOCK -> switch (cycle.phase) {
                case "quad_cell" -> Role.MEDIUM;
                case "top_count", "top_steel", "no_top_box", "amethyst", "refining_crystal",
                        "recovery_crystal", "cable_top", "cable_top_count", "quad_crystal" -> Role.REAGENT;
                case "no_input_box", "steel", "copper", "input_count", "salvage_count", "nuggets",
                        "quad_steel" -> Role.FEED;
                default -> null;
            };
            default -> null;
        };
        // A stopped four-up die keeps its previous mechanical bite, not
        // any suspended grid credit the machine used on another recipe.
        int held = tank != null && lamp == ProcessBuffer.JAMMED && cycle.phase.startsWith("quad_")
                ? tank.mechanicalTicks() : cycle.assemblyTicks;
        ProcessBuffer.signal(level, pos, lamp, cycle.mode, cycle.accelerated, outlets, held, fault);
        level.scheduleTick(pos, this, PowerWindow.TICKS, produced ? TickPriority.LOW : TickPriority.NORMAL);
    }

    private enum Recipe {
        ASSEMBLY(2, 2), ARCANE_CHIP(1), CABLE(2, 8), SHAFT(2, 8), MOON_DRIVE(2, 4), BELT(2, 8),
        ETCHING(1), REFINING_IRON(1), REFINING_COPPER(1), SALVAGE(8),
        RECOVER_IRON(NUGGETS_PER_INGOT), RECOVER_COPPER(NUGGETS_PER_INGOT);

        final String key = name().toLowerCase(Locale.ROOT);
        final int amount;
        final int outputAmount;

        Recipe(int amount) {
            this(amount, 1);
        }

        Recipe(int amount, int outputAmount) {
            this.amount = amount;
            this.outputAmount = outputAmount;
        }

        boolean recoversIngot() {
            return this == RECOVER_IRON || this == RECOVER_COPPER;
        }

        Item sample() {
            return switch (this) {
                case MOON_DRIVE, BELT -> product();
                case SALVAGE -> topIngredient();
                default -> ingredient();
            };
        }

        Item ingredient() {
            return switch (this) {
                case ASSEMBLY -> ContentRegistry.STEEL_PLATE.get();
                case ARCANE_CHIP -> ContentRegistry.MOON_STEEL.get();
                case ETCHING, CABLE, MOON_DRIVE -> Items.COPPER_INGOT;
                case SHAFT -> ContentRegistry.IRON_PLATE.get();
                case BELT -> ContentRegistry.SHAFT_ITEM.get();
                case REFINING_IRON -> Items.RAW_IRON;
                case REFINING_COPPER -> Items.RAW_COPPER;
                case SALVAGE -> ContentRegistry.POWER_CABLE_ITEM.get();
                case RECOVER_IRON -> Items.IRON_NUGGET;
                case RECOVER_COPPER -> Items.COPPER_NUGGET;
            };
        }

        Item topIngredient() {
            return switch (this) {
                case CABLE -> ContentRegistry.IRON_PLATE.get();
                case SHAFT, BELT -> Items.COPPER_INGOT;
                case MOON_DRIVE -> ContentRegistry.MOON_STEEL.get();
                case ETCHING -> Items.AMETHYST_SHARD;
                default -> ContentRegistry.ETCHED_CRYSTAL.get();
            };
        }

        @Nullable String reserveTop(Batch batch, Container top) {
            if (!batch.reserve(top, topIngredient(), -1)) return "top_count";
            if ((this == MOON_DRIVE || this == BELT) && !batch.reserve(top, ContentRegistry.STEEL_PLATE.get(), -1))
                return "top_steel";
            return null;
        }

        Item product() {
            return switch (this) {
                case ASSEMBLY -> ContentRegistry.MOON_CELL.get();
                case ARCANE_CHIP -> ContentRegistry.ARCANE_CHIP.get();
                case CABLE -> ContentRegistry.POWER_CABLE_ITEM.get();
                case SHAFT -> ContentRegistry.SHAFT_ITEM.get();
                case MOON_DRIVE -> ContentRegistry.MOON_DRIVE.get();
                case BELT -> ContentRegistry.BELT_ITEM.get();
                case ETCHING -> ContentRegistry.ETCHED_CRYSTAL.get();
                case REFINING_IRON, RECOVER_IRON -> Items.IRON_INGOT;
                case REFINING_COPPER, RECOVER_COPPER, SALVAGE -> Items.COPPER_INGOT;
            };
        }
    }

    private Recipe recipe(int mode) {
        return switch (mode) {
            case PRIMARY -> assemblesCells ? Recipe.ASSEMBLY : Recipe.ETCHING;
            case IRON -> assemblesCells ? Recipe.RECOVER_IRON : Recipe.REFINING_IRON;
            case COPPER -> assemblesCells ? Recipe.RECOVER_COPPER : Recipe.REFINING_COPPER;
            case SPECIAL -> assemblesCells ? Recipe.ARCANE_CHIP : Recipe.SALVAGE;
            case CABLE -> Recipe.CABLE;
            case SHAFT -> Recipe.SHAFT;
            case DRIVE -> Recipe.MOON_DRIVE;
            case BELT -> Recipe.BELT;
            default -> throw new IllegalArgumentException("Not a fixed recipe: " + mode);
        };
    }

    /// A single auxiliary port may service two consumables, or keep one
    /// component fitted while the other is replaced each batch. Ordinary
    /// single-material intakes retain their one-piece queue on the belt.
    boolean mixedReagent(BlockState state, Item head) {
        int mode = state.getValue(recipeProperty());
        if (mode == AUTO) return false;
        if (head == ContentRegistry.ARCANE_CHIP.get()) return true;
        return switch (recipe(mode)) {
            case ARCANE_CHIP, MOON_DRIVE, BELT, REFINING_IRON, REFINING_COPPER -> true;
            default -> false;
        };
    }

    /// 输入只收当前工艺使用的原料、模具或升级件。各端口可共用一条混料带。
    int inletLimit(BlockState state, Role role, Item item) {
        int lock = state.getValue(recipeProperty());
        if (role == Role.CELL)
            return assemblesCells && mayUseSideCells(lock) && item == ContentRegistry.CHARGED_MOON_CELL.get() ? 1 : 0;
        if (role == Role.REAGENT) {
            if (lock != AUTO && item == ContentRegistry.ARCANE_CHIP.get()) return 1;
            if (assemblesCells && mayUseSideCells(lock) && item == ContentRegistry.MOON_DRIVE.get()) return 1;
            if (!assemblesCells && (lock == IRON || lock == COPPER) && item == ContentRegistry.RESONANT_FLUX.get()) return 1;
            if ((lock == DRIVE || lock == BELT) && item == ContentRegistry.STEEL_PLATE.get()) return 1;
        }
        int first = lock == AUTO ? PRIMARY : lock;
        int last = lock == AUTO ? (assemblesCells ? SPECIAL : COPPER) : lock;
        for (int mode = first; mode <= last; ++mode) {
            Recipe selected = recipe(mode);
            boolean quad = assemblesCells && mayUseSideCells(lock);
            if (role == Role.FEED && (selected.ingredient() == item
                    || selected == Recipe.SALVAGE && item == ContentRegistry.SHAFT_ITEM.get()))
                return quad ? CHIPS_PER_CELL : selected.amount;
            if (role == Role.REAGENT && selected.topIngredient() == item) return quad ? CHIPS_PER_CELL : 1;
        }
        return 0;
    }

    /// Directions are relative to the front of the machine, not to the player or screen.
    public enum RecipePort { REAR, TOP, LEFT, FRONT, RIGHT }

    public enum RecipeVariant { STANDARD, SALVAGE, FLUX, CELL }

    /// Alternatives in one slot must supply the entire quantity of the same item.
    public record RecipeStack(RecipePort port, List<Item> alternatives, int count) {
        public RecipeStack {
            alternatives = List.copyOf(alternatives);
        }

        private RecipeStack(RecipePort port, Item item, int count) {
            this(port, List.of(item), count);
        }
    }

    /// Read-only process descriptions. No client types, block state, inventory access or recipe execution.
    public record RecipeDescription(String id, String titleKey, RecipeVariant variant, int baseInterval,
                                    boolean needsWater, @Nullable Item lockSample, boolean offhandSample,
                                    List<RecipeStack> consumed, List<RecipeStack> retained, List<RecipeStack> produced) {
        public RecipeDescription {
            consumed = List.copyOf(consumed);
            retained = List.copyOf(retained);
            produced = List.copyOf(produced);
        }
    }

    /// An active program identifies a family, not whether flux or a stored charge
    /// was used. Never infer that detail from other players' adjacent containers.
    public @Nullable String recipeFamily(int program) {
        if (program < PRIMARY || program > (assemblesCells ? BELT : SPECIAL)) return null;
        return recipe(program).key;
    }

    /// Only identify one material when the public recipe number determines it.
    /// Mixed inlets and alternate salvage batches keep their general role.
    public @Nullable Item requiredMaterial(int program, Role role) {
        if (program < PRIMARY || program > (assemblesCells ? BELT : SPECIAL)) return null;
        var selected = recipe(program);
        // A turned plate barrel allows a shaft line to make cable without
        // rewiring its feed and reagent. A programme ID cannot distinguish it.
        if (selected == Recipe.CABLE) return null;
        return switch (role) {
            case FEED -> selected == Recipe.SALVAGE ? null : selected.ingredient();
            case REAGENT -> selected == Recipe.BELT || selected == Recipe.MOON_DRIVE ? null : selected.topIngredient();
            default -> null;
        };
    }

    /// Cold-copy capacity uses the selected base recipe, never the last product seen in a hopper.
    @Nullable RecipeStack fixedOutput(int program) {
        if (recipeFamily(program) == null) return null;
        var selected = recipe(program);
        return new RecipeStack(RecipePort.FRONT, selected.product(), selected.outputAmount);
    }

    public List<RecipeDescription> recipeDescriptions() {
        var entries = new ArrayList<RecipeDescription>();
        int last = assemblesCells ? BELT : SPECIAL;
        for (int mode = PRIMARY; mode <= last; ++mode) {
            Recipe selected = recipe(mode);
            entries.add(describeRecipe(selected, selected == Recipe.SALVAGE ? RecipeVariant.SALVAGE : RecipeVariant.STANDARD));
            if (selected == Recipe.REFINING_IRON || selected == Recipe.REFINING_COPPER)
                entries.add(describeRecipe(selected, RecipeVariant.FLUX));
        }
        if (assemblesCells) entries.add(describeRecipe(Recipe.ARCANE_CHIP, RecipeVariant.CELL));
        return List.copyOf(entries);
    }

    private RecipeDescription describeRecipe(Recipe selected, RecipeVariant variant) {
        boolean cell = variant == RecipeVariant.CELL;
        boolean flux = variant == RecipeVariant.FLUX;
        boolean salvage = variant == RecipeVariant.SALVAGE;
        int copies = cell ? CHIPS_PER_CELL : 1;
        var consumed = new ArrayList<RecipeStack>();
        var retained = new ArrayList<RecipeStack>();
        var produced = new ArrayList<RecipeStack>();

        if (salvage) {
            consumed.add(new RecipeStack(RecipePort.REAR, List.of(selected.ingredient(), ContentRegistry.SHAFT_ITEM.get()),
                    selected.amount));
        } else {
            consumed.add(new RecipeStack(RecipePort.REAR, selected.ingredient(), selected.amount * copies));
        }
        if (salvage || selected.recoversIngot() || selected == Recipe.REFINING_IRON || selected == Recipe.REFINING_COPPER) {
            retained.add(new RecipeStack(RecipePort.TOP, selected.topIngredient(), 1));
        } else {
            consumed.add(new RecipeStack(RecipePort.TOP, selected.topIngredient(), copies));
        }
        if (selected == Recipe.MOON_DRIVE || selected == Recipe.BELT)
            consumed.add(new RecipeStack(RecipePort.TOP, ContentRegistry.STEEL_PLATE.get(), 1));
        if (flux) consumed.add(new RecipeStack(RecipePort.TOP, ContentRegistry.RESONANT_FLUX.get(), 1));
        if (cell) {
            consumed.add(new RecipeStack(RecipePort.LEFT, ContentRegistry.CHARGED_MOON_CELL.get(), 1));
            retained.add(new RecipeStack(RecipePort.TOP, ContentRegistry.MOON_DRIVE.get(), 1));
        }

        produced.add(new RecipeStack(RecipePort.FRONT, selected.product(), selected.outputAmount * copies));
        if (selected == Recipe.ETCHING || selected == Recipe.REFINING_COPPER)
            produced.add(new RecipeStack(RecipePort.RIGHT, Items.COPPER_NUGGET, flux ? FLUX_NUGGETS : 1));
        else if (selected == Recipe.REFINING_IRON)
            produced.add(new RecipeStack(RecipePort.RIGHT, Items.IRON_NUGGET, flux ? FLUX_NUGGETS : 1));
        else if (salvage)
            produced.add(new RecipeStack(RecipePort.RIGHT, ContentRegistry.IRON_PLATE.get(), 1));
        else if (cell)
            produced.add(new RecipeStack(RecipePort.RIGHT, ContentRegistry.MOON_CELL.get(), 1));

        boolean manual = flux || cell || salvage || selected == Recipe.CABLE || selected == Recipe.SHAFT
                || selected == Recipe.MOON_DRIVE || selected == Recipe.BELT;
        String id = selected.key + (flux ? "_flux" : cell ? "_cell" : "");
        return new RecipeDescription(id, STATUS + "mode." + selected.key, variant, INTERVAL, !assemblesCells,
                manual ? selected.sample() : null, selected == Recipe.BELT, consumed, retained, produced);
    }

    private record Selection(int mode, boolean copperAlternative, boolean singlePlate) {
        Selection(int mode) { this(mode, false, false); }

        Cycle blocked(String reason) {
            return singlePlate ? new Cycle(PRIMARY, "input_count") : new Cycle(mode, reason);
        }
    }

    /// 两张钢板优先装匣。等第二张时只穿插不耗晶片的整批回收。
    private @Nullable Selection automaticMode(ServerLevel level, Container box, BlockPos machine, BlockPos top) {
        var primary = recipe(PRIMARY).ingredient().getDefaultInstance();
        var iron = recipe(IRON).ingredient().getDefaultInstance();
        var copper = recipe(COPPER).ingredient().getDefaultInstance();
        var alloy = assemblesCells ? Recipe.ARCANE_CHIP.ingredient().getDefaultInstance() : ItemStack.EMPTY;
        int primaryCount = 0;
        boolean hasAlloy = false;
        int irons = 0, coppers = 0;
        for (int i = 0; i < box.getContainerSize(); i++) {
            ItemStack stack = box.getItem(i);
            if (stack.isEmpty()) continue;
            if (ItemStack.isSameItemSameComponents(stack, primary)) {
                primaryCount += stack.getCount();
                if (assemblesCells && primaryCount >= Recipe.ASSEMBLY.amount) return new Selection(PRIMARY);
            } else if (ItemStack.isSameItemSameComponents(stack, iron)) irons += stack.getCount();
            else if (ItemStack.isSameItemSameComponents(stack, copper)) coppers += stack.getCount();
            else if (assemblesCells && ItemStack.isSameItemSameComponents(stack, alloy)) hasAlloy = true;
        }
        if (irons + coppers == 0 && !hasAlloy) return primaryCount > 0 ? new Selection(PRIMARY) : null;
        if (!assemblesCells && primaryCount > 0) {
            Container boxAbove = WorkshopHatch.input(level, machine, Role.REAGENT, top);
            if (MechanicalPressBlock.findInput(boxAbove, Items.AMETHYST_SHARD.getDefaultInstance()) != null
                    || !hasCrystal(boxAbove)) return new Selection(PRIMARY);
        }
        boolean singlePlate = assemblesCells && primaryCount == 1;
        boolean copperBatch = coppers >= recipe(COPPER).amount;
        if (irons >= recipe(IRON).amount) return new Selection(IRON, copperBatch, singlePlate);
        if (copperBatch) return new Selection(COPPER, false, singlePlate);
        if (singlePlate) return new Selection(PRIMARY);
        return new Selection(hasAlloy ? SPECIAL : AUTO);
    }

    private static boolean hasCrystal(@Nullable Container top) {
        return MechanicalPressBlock.hasModule(top, ContentRegistry.ETCHED_CRYSTAL.get());
    }

    private enum Intent { RUN, PREVIEW, LOCAL }

    private record Cycle(int mode, String phase, boolean accelerated, int assemblyTicks) {
        Cycle(int mode, String phase, boolean accelerated) { this(mode, phase, accelerated, 0); }
        Cycle(int mode, String phase) { this(mode, phase, false); }
    }

    @Override public int tankCapacity() { return assemblesCells ? 0 : ProcessWater.CAPACITY_MB; }
    @Override public Role tankPort() { return Role.MEDIUM; }

    private static boolean waterBelow(ServerLevel level, BlockPos pos) {
        if (level.getBlockState(pos).is(ContentRegistry.ELECTROLYSIS_CELL.get()))
            return ProcessBuffer.water(level, pos) >= ProcessWater.ELECTROLYSIS_MB;
        BlockPos below = pos.relative(MachinePorts.resolved(level, pos, Role.MEDIUM, Direction.DOWN));
        return level.isInWorldBounds(below) && level.getBlockState(below).is(Blocks.WATER);
    }

    /// 满匣口默认与供电同面，可独立调整。仅锁定魔导芯片时允许装配机换匣。
    static boolean mayUseSideCells(int assemblyRecipe) {
        return assemblyRecipe == SPECIAL;
    }

    private Cycle evaluate(ServerLevel level, BlockPos pos, BlockState state, Intent intent) {
        int lock = state.getValue(recipeProperty());
        if (!PowerCableBlock.activePosition(level, pos) || !level.isAreaLoaded(pos, 2))
            return new Cycle(lock, "unloaded");
        if (SignalLanes.held(level,pos)) return new Cycle(lock, "paused");
        if (!assemblesCells && !waterBelow(level, pos)) return new Cycle(lock, "water");
        Direction front = state.getValue(FACING);
        BlockPos input = pos.relative(MachinePorts.resolved(level, pos, Role.FEED, front.getOpposite()));
        Container rear = WorkshopHatch.input(level, pos, Role.FEED, input);
        boolean chipLock = assemblesCells && mayUseSideCells(lock);
        BlockPos upper = pos.relative(MachinePorts.resolved(level, pos, Role.REAGENT, Direction.UP));
        Container top = chipLock ? WorkshopHatch.input(level, pos, Role.REAGENT, upper) : null;
        if (chipLock && top != null && MechanicalPressBlock.hasModule(top, ContentRegistry.MOON_DRIVE.get())) {
            return assembleWithCell(level, pos, state, rear, top, intent);
        }
        if (rear == null) {
            if (lock == AUTO) return new Cycle(AUTO, "no_input_box");
            return new Cycle(lock, !assemblesCells && lock == SPECIAL ? "salvage_count" : "input_count");
        }
        Selection selection = lock == AUTO ? automaticMode(level, rear, pos, pos.relative(MachinePorts.resolved(level, pos, Role.REAGENT, Direction.UP))) : new Selection(lock);
        if (selection == null) {
            if (intent != Intent.RUN && rear.isEmpty()) return new Cycle(AUTO, "empty");
            return new Cycle(AUTO, assemblesCells ? "steel" : "copper");
        }
        int mode = selection.mode;
        if (mode == AUTO) return new Cycle(AUTO, "nuggets");

        BlockPos output = pos.relative(MachinePorts.resolved(level, pos, Role.PRODUCT, front));
        BlockPos side = pos.relative(MachinePorts.resolved(level, pos, Role.BYPRODUCT, front.getClockWise()));
        Recipe recipe = recipe(mode);
        var batch = new Batch(level);
        if (!batch.reserve(rear, recipe.ingredient(), -recipe.amount)) {
            if (lock == CABLE && batch.changes.isEmpty() && rear instanceof BarrelBlockEntity plates
                    && barrelAt(level, input, plates) && plates.getBlockState().getValue(BlockStateProperties.FACING) == Direction.UP)
                return cableOnShaftLine(batch, pos, state, plates, intent);
            if (recipe != Recipe.SALVAGE) return selection.blocked("input_count");
            /// 铜缆不够一批时另选整批轴，不沿用已选的铜缆槽。
            batch = new Batch(level);
            if (!batch.reserve(rear, ContentRegistry.SHAFT_ITEM.get(), -recipe.amount)) return new Cycle(mode, "salvage_count");
        }
        if (!chipLock) top = WorkshopHatch.input(level, pos, Role.REAGENT, upper);
        if (top == null && lock == SHAFT && recipe == Recipe.SHAFT)
            return assembleShaftsFromFurnace(batch, pos, state, intent);
        if (top == null) return selection.blocked("no_top_box");
        boolean lockedOre = lock != AUTO && (recipe == Recipe.REFINING_IRON || recipe == Recipe.REFINING_COPPER);
        boolean flux = lockedOre && batch.reserve(top, ContentRegistry.RESONANT_FLUX.get(), -1);
        NuggetDrop drop = null;
        if (selection.copperAlternative) {
            if (!hasCrystal(top)) return selection.blocked(assemblesCells ? "recovery_crystal" : "refining_crystal");
            Container ingots = WorkshopHatch.output(level, pos, Role.PRODUCT, output, recipe.product());
            if (ingots == null) return selection.blocked("full");
            Container nuggets = assemblesCells ? null : WorkshopHatch.output(level, pos, Role.BYPRODUCT, side, Items.IRON_NUGGET);
            String reason = reserveMetalOutput(batch, recipe, ingots, nuggets);
            if (reason != null) {
                if (!assemblesCells && nuggets == null) return new Cycle(mode, reason);
                /// 铜批独立选槽，九粒回锭时不带走已预留的铁粒。
                var alternate = new Batch(level);
                Recipe copper = recipe(COPPER);
                ingots = WorkshopHatch.output(level, pos, Role.PRODUCT, output, copper.product());
                nuggets = assemblesCells ? null : WorkshopHatch.output(level, pos, Role.BYPRODUCT, side, Items.COPPER_NUGGET);
                if (ingots == null || !alternate.reserve(rear, copper.ingredient(), -copper.amount)
                        || reserveMetalOutput(alternate, copper, ingots, nuggets) != null) return selection.blocked(reason);
                mode = COPPER;
                recipe = copper;
                batch = alternate;
            }
        } else {
            String blocked = reserveProducts(batch, recipe, top, pos, output, side, flux);
            if (blocked != null) {
                if (!lockedOre || flux || !(blocked.equals("iron_byproduct") || blocked.equals("byproduct"))
                        || !TransportBlockEntity.available(level, side) || !level.getBlockState(side).is(Blocks.HOPPER))
                    return selection.blocked(blocked);
                drop = NuggetDrop.plan(batch, recipe, top, side);
                if (drop == null || !drop.ready(pos, state)) return new Cycle(mode, "nugget_drop_wait");
            }
        }
        if (drop == null && !canPublish(batch, pos, front, rear, top, recipe)) return new Cycle(mode, "unloaded");
        boolean accelerated = lock != AUTO && (!assemblesCells || waterBelow(level, pos))
                && MechanicalPressBlock.hasModule(top, ContentRegistry.ARCANE_CHIP.get());
        int cycleTicks = Electrical.workshopTicks(accelerated);
        int energy = assemblesCells ? Electrical.ASSEMBLY_J : Electrical.ELECTROLYSIS_J;
        if (intent == Intent.RUN) {
            boolean docked = top instanceof WorkshopHatch.Tray || top instanceof WorkshopHatch.Joined
                    || rear instanceof WorkshopHatch.Joined || batch.direct();
            List<ItemStack> before = docked ? batch.snapshot() : null;
            List<ItemStack> barrelSlots = null;
            if ((recipe == Recipe.ASSEMBLY || recipe == Recipe.ETCHING || recipe.recoversIngot())
                    && barrelAt(level, input, rear) && barrelAt(level, pos.relative(MachinePorts.resolved(level, pos, Role.REAGENT, Direction.UP)), top)
                    && barrelAt(level, output, frontBox(batch, recipe))
                    && (recipe != Recipe.ETCHING || barrelAt(level, side, batch.changes.getLast().box()))) {
                barrelSlots = batch.snapshot();
            }
            try (var debit = assemblesCells ? null : ProcessBuffer.reserveWater(level, pos, ProcessWater.ELECTROLYSIS_MB)) {
                if (!assemblesCells && debit == null) return new Cycle(mode, "water");
                var work = GridWork.advance(level, pos, state, energy, cycleTicks);
                if (work != GridWork.READY) return new Cycle(mode, work == GridWork.LIMITED ? "power" : "staged", accelerated);
                if (drop != null) {
                    if (!drop.ready(pos, state) || !drop.deliver()) return new Cycle(mode, "nugget_drop_wait");
                } else if (docked) {
                    if (!batch.matches(before) || PowerCableBlock.loaded(level, pos) != state)
                        return new Cycle(mode, "unloaded");
                    var receipt = flux ? FrontierOrders.fluxReceipt(level, batch.changes) : null;
                    batch.release();
                    if (receipt != null) receipt.confirm(level);
                    recordProduct(level, recipe);
                } else if (recipe == Recipe.CABLE || recipe == Recipe.SHAFT
                        || recipe == Recipe.MOON_DRIVE || recipe == Recipe.BELT) {
                    top = MechanicalPressBlock.inventory(level, pos.relative(MachinePorts.resolved(level, pos, Role.REAGENT, Direction.UP)));
                    if (top == null) return new Cycle(mode, "no_top_box");
                    String blocked = deliverParts(level, recipe, pos, front, top);
                    if (blocked != null) return new Cycle(mode, blocked);
                } else if (flux) {
                    /// 供电端可能共用一只箱子。按取电后的实物重选槽，不能临时退成普通选矿。
                    top = MechanicalPressBlock.inventory(level, pos.relative(MachinePorts.resolved(level, pos, Role.REAGENT, Direction.UP)));
                    if (top == null) return new Cycle(mode, "no_top_box");
                    var live = new Batch(level);
                    if (!live.reserve(input, recipe.ingredient(), -recipe.amount)) return new Cycle(mode, "input_count");
                    if (!live.reserve(top, ContentRegistry.RESONANT_FLUX.get(), -1)) return new Cycle(mode, "top_count");
                    String blocked = reserveProducts(live, recipe, top, pos, output, side, true);
                    if (blocked != null) return new Cycle(mode, blocked);
                    if (!canPublish(live, pos, front, top, recipe)) return new Cycle(mode, "unloaded");
                    var receipt = FrontierOrders.fluxReceipt(level, live.changes);
                    if (!deliverSimpleFlux(batch, live)) live.changes.forEach(SlotChange::apply);
                    if (receipt != null) receipt.confirm(level);
                } else {
                    if (barrelSlots != null) {
                        if (!deliverBarrels(batch, pos, state, top, recipe, barrelSlots)) return new Cycle(mode, "unloaded");
                    } else batch.changes.forEach(SlotChange::apply);
                    recordProduct(level, recipe);
                }
                if (debit != null) debit.commit();
                GridWork.spend(level, pos, state, energy);
            }
        } else if (intent == Intent.PREVIEW && !GridWork.available(level, pos, state, energy, cycleTicks)) {
            return new Cycle(mode, "power");
        }

        if (drop != null && intent != Intent.RUN)
            return new Cycle(mode, intent == Intent.LOCAL ? "nugget_drop_staged" : "nugget_drop", accelerated);
        if (flux && intent != Intent.RUN)
            return new Cycle(mode, intent == Intent.LOCAL ? "flux_staged" : "flux_ready", accelerated);
        return new Cycle(mode, intent == Intent.LOCAL ? "staged" : recipe.key, accelerated);
    }

    private static void recordProduct(ServerLevel level, Recipe recipe) {
        if (recipe == Recipe.ASSEMBLY) FrontierOrders.assembledCells(level);
        if (recipe == Recipe.CABLE) PlantMilestone.CABLE.earn(level);
        if (recipe == Recipe.BELT) PlantMilestone.BELTS.earn(level);
        if (recipe == Recipe.ETCHING) FrontierOrders.etchedCrystal(level);
        if (recipe == Recipe.ARCANE_CHIP) FrontierOrders.arcaneChipDelivered(level);
        if (recipe.recoversIngot()) FrontierOrders.ingotRecovered(level);
    }

    /// 制轴线的后桶朝上，专收铁板；顶桶专收铜锭。切到制缆只调换取料口，不改变配方。
    private static Cycle cableOnShaftLine(Batch batch, BlockPos pos, BlockState state,
                                         BarrelBlockEntity plates, Intent intent) {
        ServerLevel level = batch.level;
        Direction front = state.getValue(FACING);
        Recipe wire = Recipe.CABLE;
        if (!batch.reserve(plates, wire.topIngredient(), -1) || !onlyPlain(plates, wire.topIngredient()))
            return new Cycle(CABLE, "input_count");
        BlockPos inlet = pos.relative(MachinePorts.resolved(level, pos, Role.REAGENT, Direction.UP));
        if (!TransportBlockEntity.available(level, inlet)) return new Cycle(CABLE, "unloaded");
        var top = cableBarrelAtActivePort(level, inlet);
        if (top == null || !onlyPlain(top, wire.ingredient())) return new Cycle(CABLE, "cable_top");
        if (!batch.reserve(top, wire.ingredient(), -wire.amount)) return new Cycle(CABLE, "cable_top_count");
        BlockPos outlet = pos.relative(MachinePorts.resolved(level, pos, Role.PRODUCT, front));
        if (!TransportBlockEntity.available(level, outlet)) return new Cycle(CABLE, "unloaded");
        var output = cableBarrelAtActivePort(level, outlet);
        if (output == null || !batch.reserve(output, wire.product(), wire.outputAmount))
            return new Cycle(CABLE, "cable_front");
        if (PowerCableBlock.loaded(level, pos) != state || !canPublish(batch, pos, front, top, wire))
            return new Cycle(CABLE, "unloaded");
        if (intent != Intent.RUN) {
            if (intent == Intent.PREVIEW && !GridWork.available(level, pos, state, Electrical.ASSEMBLY_J, INTERVAL)) return new Cycle(CABLE, "power");
            return new Cycle(CABLE, "cable_reverse");
        }

        var before = batch.snapshot();
        var work = GridWork.advance(level, pos, state, Electrical.ASSEMBLY_J, INTERVAL);
        if (work != GridWork.READY) return new Cycle(CABLE, work == GridWork.LIMITED ? "power" : "staged");
        if (!PowerCableBlock.activePosition(level, pos) || PowerCableBlock.loaded(level, pos) != state
                || !level.isAreaLoaded(pos, 2) || SignalLanes.held(level,pos)
                || !sameBarrel(level, pos.relative(MachinePorts.resolved(level, pos, Role.FEED, front.getOpposite())), plates)
                || !sameBarrel(level, inlet, top) || !sameBarrel(level, outlet, output)
                || plates.getBlockState().getValue(BlockStateProperties.FACING) != Direction.UP
                || !onlyPlain(plates, wire.topIngredient()) || !onlyPlain(top, wire.ingredient())
                || !batch.matches(before)) return new Cycle(CABLE, "unloaded");
        deliverNativeBatch(batch);
        GridWork.spend(level, pos, state, Electrical.ASSEMBLY_J);
        return new Cycle(CABLE, wire.key);
    }

    private static @Nullable Container cableBarrelAtActivePort(ServerLevel level, BlockPos port) {
        var state = level.getBlockState(port);
        if (!WorksCrateBlock.accepts(state)) return null;
        var box = MechanicalPressBlock.inventoryAtActivePort(level, port, state);
        return barrelAt(level, port, box) ? box : null;
    }

    private static boolean onlyPlain(Container barrel, Item item) {
        for (int i = 0; i < barrel.getContainerSize(); i++) {
            var stack = barrel.getItem(i);
            if (stack.isEmpty()) continue;
            if (!stack.is(item) || !stack.getComponentsPatch().isEmpty()) return false;
        }
        return true;
    }

    /// 锁轴时，顶炉底面的一枚成品铜锭可直接配合后桶的两张铁板。
    private static Cycle assembleShaftsFromFurnace(Batch batch, BlockPos pos, BlockState state, Intent intent) {
        ServerLevel level = batch.level;
        Direction front = state.getValue(FACING);
        BlockPos top = pos.relative(MachinePorts.resolved(level, pos, Role.REAGENT, Direction.UP));
        if (!PowerCableBlock.activePosition(level, top)) return new Cycle(SHAFT, "unloaded");
        var port = PowerCableBlock.loaded(level, top);
        if (port == null) return new Cycle(SHAFT, "unloaded");
        if (!port.is(Blocks.FURNACE) && !port.is(Blocks.BLAST_FURNACE)) return new Cycle(SHAFT, "no_top_box");
        if (!(TransportBlockEntity.present(level, top) instanceof AbstractFurnaceBlockEntity furnace)
                || (furnace.getClass() != FurnaceBlockEntity.class && furnace.getClass() != BlastFurnaceBlockEntity.class)
                || furnace.getBlockState() != port || furnace.getLevel() != level || !top.equals(furnace.getBlockPos())
                || !TransportBlockEntity.furnacePort(furnace)) return new Cycle(SHAFT, "unloaded");

        var rear = batch.changes.getFirst().box();
        int result = AbstractFurnaceMenu.RESULT_SLOT;
        var copper = furnace.getItem(result);
        if (!barrelAt(level, pos.relative(MachinePorts.resolved(level, pos, Role.FEED, front.getOpposite())), rear)
                || !copper.is(Items.COPPER_INGOT) || !copper.getComponentsPatch().isEmpty()
                || !FurnaceFuelPort.canTakeBelow(furnace, result, copper)) return new Cycle(SHAFT, "shaft_furnace");
        var output = pos.relative(MachinePorts.resolved(level, pos, Role.PRODUCT, front));
        var barrel = MechanicalPressBlock.inventory(level, output);
        if (barrel == null || !barrelAt(level, output, barrel)) return new Cycle(SHAFT, "shaft_furnace");
        batch.changes.add(new SlotChange(furnace, result, copper.copyWithCount(copper.getCount() - 1)));
        if (!batch.reserve(barrel, Recipe.SHAFT.product(), Recipe.SHAFT.outputAmount)) return new Cycle(SHAFT, "full");
        if (PowerCableBlock.loaded(level, pos) != state || !canPublish(batch, pos, front, furnace, Recipe.SHAFT))
            return new Cycle(SHAFT, "unloaded");
        if (intent == Intent.LOCAL) return new Cycle(SHAFT, "staged");
        if (intent == Intent.PREVIEW) return new Cycle(SHAFT, GridWork.available(level, pos, state, Electrical.ASSEMBLY_J, INTERVAL) ? Recipe.SHAFT.key : "power");

        var before = batch.snapshot();
        var work = GridWork.advance(level, pos, state, Electrical.ASSEMBLY_J, INTERVAL);
        if (work != GridWork.READY) return new Cycle(SHAFT, work == GridWork.LIMITED ? "power" : "staged");
        if (!PowerCableBlock.activePosition(level, pos) || PowerCableBlock.loaded(level, pos) != state
                || !level.isAreaLoaded(pos, 2) || SignalLanes.held(level,pos)
                || !PowerCableBlock.activePosition(level, top) || PowerCableBlock.loaded(level, top) != port
                || TransportBlockEntity.present(level, top) != furnace || furnace.getLevel() != level
                || furnace.getBlockState() != port || !ComparatorOutput.canNotify(level, top)
                || !sameBarrel(level, pos.relative(MachinePorts.resolved(level, pos, Role.FEED, front.getOpposite())), rear) || !sameBarrel(level, output, barrel)
                || !batch.matches(before) || !FurnaceFuelPort.canTakeBelow(furnace, result, furnace.getItem(result)))
            return new Cycle(SHAFT, "unloaded");
        var returned = returnCopperBucket(level, pos, furnace);
        batch.deliverSingleOutput();
        rear.setChanged();
        furnace.setChanged();
        if (returned != null) returned.setChanged();
        GridWork.spend(level, pos, state, Electrical.ASSEMBLY_J);
        return new Cycle(SHAFT, Recipe.SHAFT.key);
    }

    /// 只有下桶接着锁空桶的滑道才顺退。回路堵塞不影响装轴。
    private static @Nullable BarrelBlockEntity returnCopperBucket(ServerLevel level, BlockPos pos,
                                                                   AbstractFurnaceBlockEntity furnace) {
        var ore = furnace.getItem(AbstractFurnaceMenu.INGREDIENT_SLOT);
        if (!ore.isEmpty()) {
            boolean copper = ore.is(Items.RAW_COPPER) || ore.is(Blocks.COPPER_ORE.asItem())
                    || ore.is(Blocks.DEEPSLATE_COPPER_ORE.asItem())
                    || furnace instanceof BlastFurnaceBlockEntity && ore.is(Blocks.RAW_COPPER_BLOCK.asItem());
            if (!copper || !ore.getComponentsPatch().isEmpty()) return null;
        }
        return FurnaceFuelPort.returnBucketSilently(level, pos, furnace);
    }

    /// 手锁单矿、无助剂时，右口的一粒可以直接交给空的下向漏斗。
    private record NuggetDrop(Batch batch, SlotChange mold, HopperBlockEntity hopper, ItemStack nugget,
                              ItemStack rawBefore, ItemStack moldBefore, ItemStack ingotsBefore) {
        static @Nullable NuggetDrop plan(Batch batch, Recipe recipe, Container top, BlockPos side) {
            if (batch.changes.size() != 2 || top.getClass() != BarrelBlockEntity.class
                    || !(TransportBlockEntity.present(batch.level, side) instanceof HopperBlockEntity hopper))
                return null;
            var raw = batch.changes.getFirst();
            var ingots = batch.changes.getLast();
            if (raw.box().getClass() != BarrelBlockEntity.class || ingots.box().getClass() != BarrelBlockEntity.class)
                return null;
            var mold = MechanicalPressBlock.findInput(top, ContentRegistry.ETCHED_CRYSTAL.get().getDefaultInstance());
            if (mold == null) return null;
            Item item = recipe == Recipe.REFINING_IRON ? Items.IRON_NUGGET : Items.COPPER_NUGGET;
            return new NuggetDrop(batch, mold, hopper, item.getDefaultInstance(), raw.box().getItem(raw.slot()).copy(),
                    top.getItem(mold.slot()).copy(), ingots.box().getItem(ingots.slot()).copy());
        }

        boolean ready(BlockPos pos, BlockState state) {
            var level = batch.level;
            if (Transaction.getLifecycle() != Transaction.Lifecycle.NONE || !PowerCableBlock.activePosition(level, pos)
                    || PowerCableBlock.loaded(level, pos) != state || !level.isAreaLoaded(pos, 2)
                    || SignalLanes.held(level,pos) || !waterBelow(level, pos)) return false;
            Direction front = state.getValue(FACING);
            var raw = batch.changes.getFirst();
            var ingots = batch.changes.getLast();
            var top = mold.box();
            var side = pos.relative(MachinePorts.resolved(level, pos, Role.BYPRODUCT, front.getClockWise()));
            if (!sameBarrel(level, pos.relative(MachinePorts.resolved(level, pos, Role.FEED, front.getOpposite())), raw.box())
                    || !sameBarrel(level, pos.relative(MachinePorts.resolved(level, pos, Role.PRODUCT, front)), ingots.box())
                    || !barrelAt(level, pos.relative(MachinePorts.resolved(level, pos, Role.REAGENT, Direction.UP)), top) || MechanicalPressBlock.inventory(level, pos.relative(MachinePorts.resolved(level, pos, Role.REAGENT, Direction.UP))) != top
                    || !ItemStack.matches(rawBefore, raw.box().getItem(raw.slot()))
                    || !ItemStack.matches(moldBefore, top.getItem(mold.slot()))
                    || !ItemStack.matches(ingotsBefore, ingots.box().getItem(ingots.slot()))
                    || MechanicalPressBlock.hasModule(top, ContentRegistry.RESONANT_FLUX.get())
                    || !raw.box().canTakeItem(ingots.box(), raw.slot(), rawBefore)
                    || !ingots.box().canPlaceItem(ingots.slot(), ingots.replacement())
                    || ingots.replacement().getCount() > ingots.box().getMaxStackSize(ingots.replacement())
                    || !TransportBlockEntity.available(level, side)) return false;
            var port = level.getBlockState(side);
            return port.is(Blocks.HOPPER) && port.getValue(HopperBlock.FACING) == Direction.DOWN
                    && port.getValue(HopperBlock.ENABLED) && TransportBlockEntity.present(level, side) == hopper
                    && hopper.getClass() == HopperBlockEntity.class && hopper.getType() == BlockEntityTypes.HOPPER
                    && hopper.getLevel() == level && hopper.getBlockPos().equals(side) && hopper.getBlockState() == port
                    && hopper.getLootTable() == null && hopper.getContainerSize() == HopperBlockEntity.HOPPER_CONTAINER_SIZE
                    && !(hopper instanceof WorldlyContainer) && hopper.isEmpty() && hopper.canPlaceItem(0, nugget)
                    && hopper.getMaxStackSize(nugget) >= 1 && ComparatorOutput.canNotify(level, side);
        }

        /// 原生事务保留漏斗的进料冷却。三槽都收到指定数量才提交并通知比较器。
        boolean deliver() {
            var raw = batch.changes.getFirst();
            var ingots = batch.changes.getLast();
            var product = ItemResource.of(ingots.replacement());
            try (var tx = Transaction.openRoot()) {
                if (VanillaContainerWrapper.of(raw.box()).extract(raw.slot(), ItemResource.of(rawBefore), 1, tx) != 1
                        || VanillaContainerWrapper.of(ingots.box()).insert(ingots.slot(), product, 1, tx) != 1
                        || VanillaContainerWrapper.of(hopper).insert(0, ItemResource.of(nugget), 1, tx) != 1)
                    return false;
                tx.commit();
                return true;
            }
        }
    }

    /// 顶桶留驱动器作四联模。缺料时等整批，不改用电网逐件冲装。
    private static Cycle assembleWithCell(ServerLevel level, BlockPos pos, BlockState state,
                                          @Nullable Container rear, Container top, Intent intent) {
        Direction front = state.getValue(FACING);
        BlockPos back = pos.relative(MachinePorts.resolved(level, pos, Role.FEED, front.getOpposite()));
        BlockPos upper = pos.relative(MachinePorts.resolved(level, pos, Role.REAGENT, Direction.UP));
        if (rear == null) return new Cycle(SPECIAL, "quad_steel");

        Recipe chip = Recipe.ARCANE_CHIP;
        var batch = new Batch(level);
        if (!batch.reserve(rear, chip.ingredient(), -CHIPS_PER_CELL)) return new Cycle(SPECIAL, "quad_steel");
        if (!batch.reserve(top, chip.topIngredient(), -CHIPS_PER_CELL)) return new Cycle(SPECIAL, "quad_crystal");

        BlockPos cellInlet = pos.relative(MachinePorts.resolved(level, pos, Role.MEDIUM, front.getCounterClockWise()));
        BlockPos right = pos.relative(MachinePorts.resolved(level, pos, Role.BYPRODUCT, front.getClockWise()));
        BlockPos out = pos.relative(MachinePorts.resolved(level, pos, Role.PRODUCT, front));
        Container charged = WorkshopHatch.input(level, pos, Role.CELL, cellInlet);
        if (charged == null || !batch.reserve(charged, ContentRegistry.CHARGED_MOON_CELL.get(), -1))
            return new Cycle(SPECIAL, "quad_cell");
        if (!batch.publish(pos, Role.PRODUCT, out, chip.product(), CHIPS_PER_CELL))
            return new Cycle(SPECIAL, "quad_output");
        if (!batch.publish(pos, Role.BYPRODUCT, right, ContentRegistry.MOON_CELL.get(), 1))
            return new Cycle(SPECIAL, "quad_return");
        if (!ComparatorOutput.canNotify(level, back) || !ComparatorOutput.canNotify(level, upper)
                || !ComparatorOutput.canNotify(level, cellInlet) || !ComparatorOutput.canNotify(level, out)
                || !ComparatorOutput.canNotify(level, right)) return new Cycle(SPECIAL, "unloaded");
        if (intent != Intent.RUN) return new Cycle(SPECIAL, "quad_ready");
        if (PowerCableBlock.loaded(level, pos) != state) return new Cycle(SPECIAL, "unloaded");

        if (!(level.getBlockEntity(pos) instanceof EnergyBuffer work)) return new Cycle(SPECIAL, "unloaded");
        if (!work.paced(PowerWindow.TICKS, INTERVAL))
            return new Cycle(SPECIAL, "staged", false, work.mechanicalTicks());
        batch.release();
        FrontierOrders.arcaneChipDelivered(level);
        return new Cycle(SPECIAL, chip.key, false, INTERVAL);
    }

    private static boolean barrelAt(ServerLevel level, BlockPos port, @Nullable Container box) {
        return box instanceof BarrelBlockEntity barrel && barrel.getClass() == BarrelBlockEntity.class
                && WorksCrateBlock.accepts(barrel.getBlockState()) && barrel.getLevel() == level && port.equals(barrel.getBlockPos());
    }

    /// 装匣最后写前桶。制片的最后两槽依次是前桶的一片晶片和右桶的一粒铜。
    private static Container frontBox(Batch batch, Recipe recipe) {
        int last = batch.changes.size() - 1;
        return batch.changes.get(recipe == Recipe.ETCHING ? last - 1 : last).box();
    }

    /// 取电后只交割原批。回锭顶桶的晶片是模具，不扣料也不通知该桶。
    private static boolean deliverBarrels(Batch batch, BlockPos pos, BlockState state, Container top, Recipe recipe,
                                          List<ItemStack> before) {
        ServerLevel level = batch.level;
        Direction front = state.getValue(FACING);
        if (!PowerCableBlock.activePosition(level, pos) || PowerCableBlock.loaded(level, pos) != state) return false;
        if (recipe == Recipe.ETCHING && (!level.isAreaLoaded(pos, 2) || SignalLanes.held(level,pos)
                || !waterBelow(level, pos)
                || !sameBarrel(level, pos.relative(MachinePorts.resolved(level, pos, Role.BYPRODUCT, front.getClockWise())), batch.changes.getLast().box()))) return false;
        if (recipe.recoversIngot()) {
            if (!level.isAreaLoaded(pos, 2) || SignalLanes.held(level,pos)
                    || !barrelAt(level, pos.relative(MachinePorts.resolved(level, pos, Role.REAGENT, Direction.UP)), top) || MechanicalPressBlock.inventory(level, pos.relative(MachinePorts.resolved(level, pos, Role.REAGENT, Direction.UP))) != top
                    || !hasCrystal(top)) return false;
        } else if (!sameBarrel(level, pos.relative(MachinePorts.resolved(level, pos, Role.REAGENT, Direction.UP)), top)) return false;
        if (!sameBarrel(level, pos.relative(MachinePorts.resolved(level, pos, Role.FEED, front.getOpposite())), batch.changes.getFirst().box())
                || !sameBarrel(level, pos.relative(MachinePorts.resolved(level, pos, Role.PRODUCT, front)), frontBox(batch, recipe))
                || !batch.matches(before)) return false;
        deliverNativeBatch(batch);
        return true;
    }

    private static boolean sameBarrel(ServerLevel level, BlockPos port, Container box) {
        return barrelAt(level, port, box) && MechanicalPressBlock.inventory(level, port) == box
                && ComparatorOutput.canNotify(level, port);
    }

    /// 四端仍是原来的单箱或木桶时，连同跨槽的金属粒一起落位后再通知比较器。
    private static boolean deliverSimpleFlux(Batch planned, Batch live) {
        if (planned.changes.size() != live.changes.size()) return false;
        for (int i = 0; i < live.changes.size(); i++) {
            var old = planned.changes.get(i);
            var slot = live.changes.get(i);
            var type = slot.box().getClass();
            if (type != BarrelBlockEntity.class && type != ChestBlockEntity.class) return false;
            if (old.box() != slot.box() || old.slot() != slot.slot()
                    || !ItemStack.matches(old.replacement(), slot.replacement())) return false;
        }
        deliverNativeBatch(live);
        return true;
    }

    /// 仅交割已确认的原版单箱或木桶，全部槽位写好后再逐箱通知。
    private static void deliverNativeBatch(Batch batch) {
        var changed = new LinkedHashSet<Container>(5);
        for (var slot : batch.changes) {
            var box = (RandomizableContainerBlockEntity) slot.box();
            box.setItem(slot.slot(), slot.replacement(), true);
            changed.add(box);
        }
        changed.forEach(Container::setChanged);
    }

    /// 选矿另出同种金属粒，回锭只用前箱。
    private static @Nullable String reserveMetalOutput(Batch batch, Recipe recipe, Container ingots,
                                                       @Nullable Container nuggets) {
        if (!batch.reserve(ingots, recipe.product(), recipe.outputAmount)) return "full";
        if (recipe == Recipe.REFINING_IRON && (nuggets == null || !batch.reserve(nuggets, Items.IRON_NUGGET, 1)))
            return "iron_byproduct";
        if (recipe == Recipe.REFINING_COPPER && (nuggets == null || !batch.reserve(nuggets, Items.COPPER_NUGGET, 1)))
            return "byproduct";
        return null;
    }

    private @Nullable String reserveProducts(Batch batch, Recipe recipe, Container top, BlockPos machine, BlockPos output, BlockPos side,
                                             boolean flux) {
        switch (recipe) {
            case ASSEMBLY, ARCANE_CHIP, CABLE, SHAFT, MOON_DRIVE, BELT -> {
                String missing = recipe.reserveTop(batch, top);
                if (missing != null) return missing;
                if (!batch.publish(machine, Role.PRODUCT, output, recipe.product(), recipe.outputAmount)) return "full";
            }
            case ETCHING -> {
                if (!batch.reserve(top, Items.AMETHYST_SHARD, -1)) return "amethyst";
                if (!batch.publish(machine, Role.PRODUCT, output, recipe.product(), 1)) return "full";
                if (!batch.publish(machine, Role.BYPRODUCT, side, Items.COPPER_NUGGET, 1)) return "byproduct";
            }
            case SALVAGE -> {
                if (!hasCrystal(top)) return "top_count";
                /// 后箱拆掉同类八件，前、右只收成品，不作为原料。
                if (!batch.publish(machine, Role.PRODUCT, output, Items.COPPER_INGOT, 1)) return "full";
                if (!batch.publish(machine, Role.BYPRODUCT, side, ContentRegistry.IRON_PLATE.get(), 1))
                    return "plate_byproduct";
            }
            case RECOVER_IRON, RECOVER_COPPER, REFINING_IRON, REFINING_COPPER -> {
                boolean iron = recipe == Recipe.RECOVER_IRON || recipe == Recipe.REFINING_IRON;
                if (!hasCrystal(top)) return assemblesCells ? "recovery_crystal" : "refining_crystal";
                if (!batch.publish(machine, Role.PRODUCT, output, recipe.product(), 1)) return "full";
                int nuggets = flux ? FLUX_NUGGETS : 1;
                if (!assemblesCells && !batch.publish(machine, Role.BYPRODUCT, side, iron ? Items.IRON_NUGGET : Items.COPPER_NUGGET, nuggets)) {
                    if (flux) return "flux_full";
                    return iron ? "iron_byproduct" : "byproduct";
                }
            }
        }
        return null;
    }

    /// 电驱批次先预留后料。顶箱只留模具时没有写槽，主产物在前，副产物在右。
    /// 双箱走逐槽写入；只有单箱和木桶才整箱通知。
    private static boolean canPublish(Batch batch, BlockPos pos, Direction front, Container top, Recipe recipe) {
        return canPublish(batch, pos, front, batch.changes.getFirst().box(), top, recipe);
    }

    private static boolean canPublish(Batch batch, BlockPos pos, Direction front, Container rear, Container top, Recipe recipe) {
        var level = batch.level;
        Container firstChecked = null, secondChecked = null;
        for (var change : batch.changes) {
            var box = change.box();
            if (box instanceof WorkshopHatch.Tray) continue;
            if (box instanceof CompoundContainer && change.slot() >= box.getContainerSize() / 2) {
                if (box == secondChecked) continue;
                secondChecked = box;
            } else {
                if (box == firstChecked) continue;
                firstChecked = box;
            }
            BlockPos port;
            if (WorkshopHatch.owns(rear, box)) port = pos.relative(MachinePorts.resolved(level, pos, Role.FEED, front.getOpposite()));
            else if (WorkshopHatch.owns(top, box)) port = pos.relative(MachinePorts.resolved(level, pos, Role.REAGENT, Direction.UP));
            else port = pos.relative(change.replacement().is(recipe.product()) ? MachinePorts.resolved(level, pos, Role.PRODUCT, front)
                    : MachinePorts.resolved(level, pos, Role.BYPRODUCT, front.getClockWise()));
            if (!change.canSetItem(batch.level, port)) return false;
        }
        return true;
    }

    /// 取电可能改变相邻库存。重新选槽后，单箱和木桶先扣料、合堆，最后写入成品再通知两路供料端。
    private static @Nullable String deliverParts(ServerLevel level, Recipe recipe, BlockPos pos, Direction front, Container upper) {
        var live = new Batch(level);
        if (!live.reserve(pos.relative(MachinePorts.resolved(level, pos, Role.FEED, front.getOpposite())), recipe.ingredient(), -recipe.amount)) return "input_count";
        Container rear = live.changes.getLast().box();
        String missing = recipe.reserveTop(live, upper);
        if (missing != null) return missing;
        if (!live.reserve(pos.relative(MachinePorts.resolved(level, pos, Role.PRODUCT, front)), recipe.product(), recipe.outputAmount)) return "full";
        if (!canPublish(live, pos, front, upper, recipe)) return "unloaded";
        SlotChange last = live.changes.getLast();
        if (!(rear instanceof RandomizableContainerBlockEntity && upper instanceof RandomizableContainerBlockEntity
                && last.box() instanceof RandomizableContainerBlockEntity)) {
            live.changes.forEach(SlotChange::apply);
            return null;
        }
        live.deliverSingleOutput();
        rear.setChanged();
        upper.setChanged();
        return null;
    }

    /// 一批料可跨槽，正数入箱，负数出箱。各端口不相邻，两个端口不会连成同一只大箱子。
    record Batch(ServerLevel level, List<SlotChange> changes) {
        Batch(ServerLevel level) { this(level, new ArrayList<>(5)); }

        List<ItemStack> snapshot() {
            var slots = new ArrayList<ItemStack>(changes.size());
            for (var slot : changes) slots.add(slot.box().getItem(slot.slot()).copy());
            return slots;
        }

        boolean matches(List<ItemStack> before) {
            for (int i = 0; i < before.size(); i++) {
                var slot = changes.get(i);
                if (!ItemStack.matches(before.get(i), slot.box().getItem(slot.slot()))) return false;
            }
            return true;
        }

        /// One gang of independent workheads may share a barrel or a double chest.
        /// Stage later debits/credits against the previous replacement instead of
        /// reading the unchanged live stack again. The underlying slot is written once.
        boolean sharedReserve(Container box,BlockPos port,Item item,int delta) {
            if (box instanceof WorkshopHatch.Joined pair) {
                if (delta>=0) return false;
                int tray=pair.tray.countItem(item);
                for (var c:changes) if (c.box()==pair.tray) {
                    var old=pair.tray.getItem(c.slot());
                    if (old.is(item)) tray-=old.getCount();
                    if (c.replacement().is(item)) tray+=c.replacement().getCount();
                }
                int n=Math.min(-delta,tray);
                return (n==0 || sharedReserve(pair.tray,port,item,-n))
                        && (delta+n==0 || sharedReserve(pair.crate,port,item,delta+n));
            }
            if (box instanceof CompoundContainer && TransportBlockEntity.present(level,port) instanceof Container half) {
                for (var c:changes) if (c.box() instanceof CompoundContainer pair && pair.contains(half)) {
                    box=pair; break;
                }
            }
            var plain=item.getDefaultInstance();
            // Stack outputs into occupied slots before claiming an empty one.
            for (int pass=0;pass<(delta>0?2:1);pass++) for (int i=0;i<box.getContainerSize();i++) {
                int idx=-1;
                for (int j=0;j<changes.size();j++) if (changes.get(j).box()==box && changes.get(j).slot()==i) { idx=j; break; }
                ItemStack prev=idx<0?box.getItem(i):changes.get(idx).replacement();
                if (prev.isEmpty() ? delta<0 || pass==0 : pass!=0 || !ItemStack.isSameItemSameComponents(prev,plain)) continue;
                int count=prev.getCount(); int next=Math.clamp((long)count+delta,0,box.getMaxStackSize(plain));
                if (next==count) continue;
                var update=new SlotChange(box,i,plain.copyWithCount(next));
                if (idx<0) changes.add(update); else changes.set(idx,update);
                delta-=next-count;
                if (delta==0) return true;
            }
            return false;
        }

        boolean publish(BlockPos machine, Role role, BlockPos port, Item item, int count) {
            var box = WorkshopHatch.output(level, machine, role, port, item, count);
            if (box == null) return false;
            // Reopening the same double chest creates a fresh wrapper. Canonicalize
            // it so that two roles on a single fitting cannot book the same slot.
            if (box instanceof CompoundContainer && TransportBlockEntity.present(level, port) instanceof Container half) {
                for (var change : changes)
                    if (change.box() instanceof CompoundContainer pair && pair.contains(half)) {
                        box = pair;
                        break;
                    }
            }
            if (reserve(box, item, count)) return true;
            if (!(box instanceof WorkshopHatch.Tray)) WorkshopHatch.full(level, machine, role, port);
            return false;
        }

        boolean direct() {
            for (var change : changes) if (change.box() instanceof WorkshopHatch.Tray) return true;
            return false;
        }

        /// Publish both trays and the other plain slots before notifying comparators.
        void release() {
            var notify = new LinkedHashSet<Container>();
            for (var change : changes) {
                if (change.box() instanceof RandomizableContainerBlockEntity box) {
                    box.setItem(change.slot(), change.replacement(), true);
                    notify.add(box);
                } else if (change.box() instanceof WorkshopHatch.Tray) change.apply();
            }
            for (var change : changes) if (!(change.box() instanceof RandomizableContainerBlockEntity)
                    && !(change.box() instanceof WorkshopHatch.Tray)) change.apply();
            notify.forEach(Container::setChanged);
        }

        boolean reserve(BlockPos pos, Item item, int delta) {
            Container box = MechanicalPressBlock.inventory(level, pos);
            return box != null && reserve(box, item, delta);
        }

        /// 复用本次预查已确认的库存。正负数量和槽位顺序与坐标入口相同。
        boolean reserve(Container box, Item item, int delta) {
            if (box instanceof WorkshopHatch.Joined pair) {
                if (delta >= 0) throw new IllegalArgumentException("Cannot dispatch to an inlet");
                int staged = Math.min(pair.tray.countItem(item), -delta);
                if (staged > 0 && !reserve(pair.tray, item, -staged)) return false;
                return delta + staged == 0 || reserve(pair.crate, item, delta + staged);
            }
            var plain = item.getDefaultInstance();
            int empty = -1;
            slots: for (int i = 0; i < box.getContainerSize(); i++) {
                for (var reserved : changes)
                    if (reserved.box() == box && reserved.slot() == i) continue slots;
                ItemStack stack = box.getItem(i);
                if (stack.isEmpty()) {
                    if (empty < 0) empty = i;
                    continue;
                }
                if (!ItemStack.isSameItemSameComponents(stack, plain)) continue;
                int count = stack.getCount();
                int next = delta < 0 ? Math.max(0, count + delta) : Math.min(box.getMaxStackSize(stack), count + delta);
                if (delta > 0 && next <= count) continue;
                changes.add(new SlotChange(box, i, stack.copyWithCount(next)));
                delta -= next - count;
                if (delta == 0) return true;
            }
            if (delta < 0 || empty < 0) return false;
            changes.add(new SlotChange(box, empty, plain.copyWithCount(delta)));
            return true;
        }

        /// 完整预留的单产物批次只有末项可能落入空槽。先扣料、合堆，通知出料箱后由调用方通知供料端。
        void deliverSingleOutput() {
            for (int i = 0; i < changes.size() - 1; i++) {
                SlotChange change = changes.get(i);
                ItemStack next = change.replacement();
                if (next.isEmpty()) change.box().removeItemNoUpdate(change.slot());
                else change.box().getItem(change.slot()).setCount(next.getCount());
            }
            changes.getLast().apply();
        }
    }

    /// 传送带是可放置方块，只在主手留空时从副手取样。
    private static boolean beltSample(Player player) {
        var sample = player.getOffhandItem();
        return player.getMainHandItem().isEmpty() && sample.is(ContentRegistry.BELT_ITEM.get())
                && sample.getComponentsPatch().isEmpty();
    }

    private int sampleMode(ItemStack stack, Player player) {
        if (stack.isEmpty()) return assemblesCells && beltSample(player) ? BELT : AUTO;
        int last = assemblesCells ? DRIVE : SPECIAL;
        for (int mode = PRIMARY; mode <= last; mode++) {
            if (ItemStack.isSameItemSameComponents(stack, recipe(mode).sample().getDefaultInstance())) return mode;
        }
        return AUTO;
    }

    /// 潜行持物原本会跳过方块交互。只为本机可用的样品放行。
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void allowRecipeSample(PlayerInteractEvent.RightClickBlock event) {
        var player = event.getEntity();
        var stack = event.getItemStack();
        if (event.getHand() != InteractionHand.MAIN_HAND || !player.isSecondaryUseActive()
                || (stack.isEmpty() && !beltSample(player)) || stack.getItem() instanceof BlockItem
                || !event.getUseBlock().isDefault() || event.getUseItem().isFalse()
                || !player.mayBuild() || player.isSpectator()) return;
        var pos = event.getPos();
        if (!player.isWithinBlockInteractionRange(pos, 0.0)) return;
        var level = event.getLevel();
        var chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ()));
        if (chunk != null && chunk.getBlockState(pos).getBlock() instanceof ElectricWorkshopBlock machine
                && machine.sampleMode(stack, player) != AUTO) event.setUseBlock(TriState.TRUE);
    }

    private InteractionResult setMode(Level level, BlockPos pos, Player player, int mode) {
        if (!player.mayBuild() || player.isSpectator() || !player.isWithinBlockInteractionRange(pos, 0.0))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (player.level() != server || !PowerCableBlock.activePosition(server, pos)
                    || !server.mayInteract(player, pos) || !player.isSecondaryUseActive()) return InteractionResult.FAIL;
            BlockState current = PowerCableBlock.loaded(server, pos);
            if (current == null || !current.is(this)) return InteractionResult.FAIL;
            ItemStack held = player.getMainHandItem();
            boolean matches = mode == AUTO ? held.isEmpty() && player.getOffhandItem().isEmpty()
                    : sampleMode(held, player) == mode;
            if (!matches) return InteractionResult.FAIL;
            if (current.getValue(recipeProperty()) != mode && !server.setBlock(pos, current.setValue(recipeProperty(), mode),
                    UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return InteractionResult.FAIL;
            if (mode == AUTO || mode != current.getValue(recipeProperty())) {
                var tank = ProcessBuffer.get(server, pos, false);
                if (tank != null && tank.hatch != null) tank.hatch.collect(player);
            }
            player.sendOverlayMessage(mode == AUTO ? Component.translatable(STATUS + "unlocked")
                    : Component.translatable(STATUS + "locked", Component.translatable(STATUS + "mode." + recipe(mode).key)));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (!assemblesCells && (ProcessBuffer.bucket(stack)))
            return ProcessBuffer.interact(stack, state, level, pos, player, hand, hit.getDirection());
        if (stack.getItem() instanceof BlockItem) return InteractionResult.PASS;
        if (hand == InteractionHand.MAIN_HAND && player.isSecondaryUseActive()) {
            int mode = sampleMode(stack, player);
            if (mode != AUTO) return setMode(level, pos, player, mode);
        }
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    /// 只在玩家查看时统计缺口，普通计划刻仍只预留本批需要的物品。
    private static int available(Container box, ItemStack plain) {
        int count = 0;
        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            ItemStack stack = box.getItem(slot);
            if (ItemStack.isSameItemSameComponents(stack, plain)) count += stack.getCount();
        }
        return count;
    }

    private static Component shortage(ServerLevel level, BlockPos machine, BlockPos port, Item item, int needed, boolean top) {
        Container box = WorkshopHatch.input(level, machine, top ? Role.REAGENT : Role.FEED, port);
        ItemStack plain = item.getDefaultInstance();
        return Component.translatable(STATUS + (top ? "top_count" : "input_count"),
                plain.getHoverName(), box == null ? 0 : available(box, plain), needed);
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return inspection(level, pos, state, Intent.LOCAL);
    }

    private Component inspection(ServerLevel level, BlockPos pos, BlockState state, Intent intent) {
        Cycle cycle = evaluate(level, pos, state, intent);
        BlockPos input = pos.relative(MachinePorts.resolved(level, pos, Role.FEED, state.getValue(FACING).getOpposite()));
        if (cycle.phase.equals("nuggets")) {
            Container box = WorkshopHatch.input(level, pos, Role.FEED, input);
            if (box == null) return Component.translatable(STATUS + "no_input_box");
            return Component.translatable(STATUS + "partial_pair", available(box, Items.IRON_NUGGET.getDefaultInstance()),
                    available(box, Items.COPPER_NUGGET.getDefaultInstance()));
        }
        if (cycle.mode == AUTO) {
            String key = cycle.phase.equals("empty") ? "status.veilmatics.transport.intake.empty" : STATUS + cycle.phase;
            return Component.translatable(STATUS + "mode.auto").append(" · ").append(Component.translatable(key));
        }
        Recipe selected = recipe(cycle.mode);
        Component detail = switch (cycle.phase) {
            case "input_count" -> shortage(level, pos, input, selected.ingredient(), selected.amount, false);
            case "cable_top_count" -> shortage(level, pos, pos.relative(MachinePorts.resolved(level, pos, Role.REAGENT, Direction.UP)), selected.ingredient(), selected.amount, true);
            case "quad_steel" -> shortage(level, pos, input, selected.ingredient(), CHIPS_PER_CELL, false);
            case "quad_crystal" -> shortage(level, pos, pos.relative(MachinePorts.resolved(level, pos, Role.REAGENT, Direction.UP)), selected.topIngredient(), CHIPS_PER_CELL, true);
            case "top_steel" -> shortage(level, pos, pos.relative(MachinePorts.resolved(level, pos, Role.REAGENT, Direction.UP)), ContentRegistry.STEEL_PLATE.get(), 1, true);
            case "salvage_count" -> {
                Container box = WorkshopHatch.input(level, pos, Role.FEED, input);
                if (box == null) yield Component.translatable(STATUS + "no_input_box");
                yield Component.translatable(STATUS + "salvage_count",
                        available(box, ContentRegistry.POWER_CABLE_ITEM.get().getDefaultInstance()),
                        available(box, ContentRegistry.SHAFT_ITEM.get().getDefaultInstance()));
            }
            case "amethyst", "top_count", "recovery_crystal", "refining_crystal" ->
                    shortage(level, pos, pos.relative(MachinePorts.resolved(level, pos, Role.REAGENT, Direction.UP)), selected.topIngredient(), 1, true);
            case "full" -> Component.translatable(STATUS + "output_item",
                    Component.literal(selected.outputAmount + " × ")
                            .append(selected.product().getDefaultInstance().getHoverName()));
            case "byproduct", "iron_byproduct", "flux_full" -> {
                Item nugget = selected == Recipe.REFINING_IRON ? Items.IRON_NUGGET : Items.COPPER_NUGGET;
                Component name = nugget.getDefaultInstance().getHoverName();
                if (cycle.phase.equals("flux_full")) name = Component.literal(FLUX_NUGGETS + " × ").append(name);
                yield Component.translatable(STATUS + "side_item", name);
            }
            case "plate_byproduct" -> Component.translatable(STATUS + "side_item",
                    ContentRegistry.IRON_PLATE.get().getDefaultInstance().getHoverName());
            default -> Component.translatable(STATUS + cycle.phase);
        };
        String label = state.getValue(recipeProperty()) == AUTO ? "auto_status" : "locked_status";
        var line = Component.translatable(STATUS + label, Component.translatable(STATUS + "mode." + selected.key), detail);
        if (cycle.accelerated) line.append(" · ").append(Component.translatable(STATUS + "accelerated"));
        return line;
    }

    /// 普通查看只提示这一批的首个实际缺口，不再数第二遍库存。
    private Component actionHint(Cycle cycle) {
        String phase = cycle.phase;
        boolean ready = switch (phase) {
            case "quad_ready", "flux_ready", "nugget_drop", "cable_reverse" -> true;
            default -> cycle.mode != AUTO && phase.equals(recipe(cycle.mode).key);
        };
        if (ready) return Component.translatable(STATUS + "action_ready");
        return switch (phase) {
            case "power" -> Component.translatable(STATUS + (assemblesCells ? "power" : "action_power_left"));
            case "empty", "nuggets", "salvage_count" -> Component.translatable(STATUS + "action_" + phase);
            case "input_count" -> {
                var selected = recipe(cycle.mode);
                yield materialHint("action_rear", selected.ingredient(), selected.amount);
            }
            case "quad_steel" -> materialHint("action_rear", recipe(cycle.mode).ingredient(), CHIPS_PER_CELL);
            case "quad_crystal" -> materialHint("action_top", recipe(cycle.mode).topIngredient(), CHIPS_PER_CELL);
            case "cable_top_count" -> {
                var wire = Recipe.CABLE;
                yield materialHint("action_top", wire.ingredient(), wire.amount);
            }
            case "top_count" -> materialHint("action_top", recipe(cycle.mode).topIngredient(), 1);
            case "top_steel" -> materialHint("action_top", ContentRegistry.STEEL_PLATE.get(), 1);
            case "iron_byproduct" -> materialHint("action_side", Items.IRON_NUGGET, 1);
            case "byproduct" -> materialHint("action_side", Items.COPPER_NUGGET, 1);
            case "flux_full" -> materialHint("action_side",
                    cycle.mode == IRON ? Items.IRON_NUGGET : Items.COPPER_NUGGET, FLUX_NUGGETS);
            case "plate_byproduct" -> materialHint("action_side", ContentRegistry.IRON_PLATE.get(), 1);
            default -> Component.translatable(STATUS + phase);
        };
    }

    private static Component materialHint(String key, Item item, int amount) {
        return Component.translatable(STATUS + key, amount, item.getDefaultInstance().getHoverName());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!player.isSecondaryUseActive() && player instanceof net.minecraft.server.level.ServerPlayer viewer
                && MachinePortsMenu.open(viewer, pos)) return InteractionResult.SUCCESS;
        if (player.isSecondaryUseActive()) return setMode(level, pos, player, AUTO);
        if (level instanceof ServerLevel server)
            player.sendOverlayMessage(actionHint(evaluate(server, pos, state, Intent.PREVIEW)));
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
    }
}
