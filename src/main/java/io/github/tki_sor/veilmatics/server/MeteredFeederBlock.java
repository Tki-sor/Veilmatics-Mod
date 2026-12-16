package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.SlotChange;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.util.TriState;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlastFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jspecify.annotations.Nullable;

/// 没有样品时按后桶槽序选料。凑不齐一批就等，不让别的原料插队。
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class MeteredFeederBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<Portion> BATCH = EnumProperty.create("batch", Portion.class);
    private static final EnumProperty<Filter> FILTER = EnumProperty.create("filter", Filter.class);
    private static final BooleanProperty RESTOCK = BooleanProperty.create("restock");
    private static final BooleanProperty BLOCKED = BooleanProperty.create("blocked");
    private static final int INTERVAL = 20;
    private static final int SCREENING_STOCK = 64;
    private static final String STATUS = "status.veilmatics.metered_feeder.";

    public enum Portion implements StringRepresentable {
        ONE(1), FOUR(4), EIGHT(8), NINE(9);

        final int size;

        Portion(int size) { this.size = size; }

        @Override
        public String getSerializedName() { return Integer.toString(size); }
    }

    private enum Filter implements StringRepresentable {
        ANY, RAW_IRON, RAW_COPPER, COPPER_INGOT, IRON_NUGGET, COPPER_NUGGET,
        STEEL_PLATE, MOON_STEEL, AMETHYST_SHARD, ETCHED_CRYSTAL, CHARCOAL, IRON_PLATE, BUCKET,
        MOON_CELL, CHARGED_MOON_CELL, IRON_INGOT, COAL, MOON_DRIVE, WATER_BUCKET,
        POWER_CABLE, SHAFT, RAW_IRON_BLOCK, RAW_COPPER_BLOCK, COBBLESTONE, RESONANT_FLUX, ARCANE_CHIP,
        LAVA_BUCKET;

        @Nullable Item item() {
            return switch (this) {
                case ANY -> null;
                case RAW_IRON -> Items.RAW_IRON;
                case RAW_COPPER -> Items.RAW_COPPER;
                case COPPER_INGOT -> Items.COPPER_INGOT;
                case IRON_NUGGET -> Items.IRON_NUGGET;
                case COPPER_NUGGET -> Items.COPPER_NUGGET;
                case STEEL_PLATE -> ContentRegistry.STEEL_PLATE.get();
                case MOON_STEEL -> ContentRegistry.MOON_STEEL.get();
                case AMETHYST_SHARD -> Items.AMETHYST_SHARD;
                case ETCHED_CRYSTAL -> ContentRegistry.ETCHED_CRYSTAL.get();
                case CHARCOAL -> Items.CHARCOAL;
                case IRON_PLATE -> ContentRegistry.IRON_PLATE.get();
                case BUCKET -> Items.BUCKET;
                case WATER_BUCKET -> Items.WATER_BUCKET;
                case LAVA_BUCKET -> Items.LAVA_BUCKET;
                case MOON_CELL -> ContentRegistry.MOON_CELL.get();
                case CHARGED_MOON_CELL -> ContentRegistry.CHARGED_MOON_CELL.get();
                case IRON_INGOT -> Items.IRON_INGOT;
                case COAL -> Items.COAL;
                case MOON_DRIVE -> ContentRegistry.MOON_DRIVE.get();
                case POWER_CABLE -> ContentRegistry.POWER_CABLE_ITEM.get();
                case SHAFT -> ContentRegistry.SHAFT_ITEM.get();
                case RAW_IRON_BLOCK -> Blocks.RAW_IRON_BLOCK.asItem();
                case RAW_COPPER_BLOCK -> Blocks.RAW_COPPER_BLOCK.asItem();
                case COBBLESTONE -> Items.COBBLESTONE;
                case RESONANT_FLUX -> ContentRegistry.RESONANT_FLUX.get();
                case ARCANE_CHIP -> ContentRegistry.ARCANE_CHIP.get();
            };
        }

        /// 主手方块用于放置、芯片用于切换补足；两者都用副手取样。
        static @Nullable Filter sample(ItemStack main, Player player) {
            boolean offhand = main.isEmpty();
            if (offhand && player.isSecondaryUseActive()) return ANY;
            ItemStack stack = offhand ? player.getOffhandItem() : main;
            if (!stack.isEmpty() && stack.getComponentsPatch().isEmpty()) {
                for (Filter filter : values()) {
                    boolean secondary = filter == POWER_CABLE || filter == SHAFT || filter == ARCANE_CHIP
                            || filter == RAW_IRON_BLOCK || filter == RAW_COPPER_BLOCK || filter == COBBLESTONE;
                    if (offhand != secondary) continue;
                    Item item = filter.item();
                    if (item != null && stack.is(item)) return filter;
                }
            }
            return offhand ? ANY : null;
        }

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    public MeteredFeederBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(BATCH, Portion.ONE).setValue(FILTER, Filter.ANY)
                .setValue(RESTOCK, false).setValue(BLOCKED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, BATCH, FILTER, RESTOCK, BLOCKED);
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
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) server.scheduleTick(pos, this, INTERVAL);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        Transfer transfer = prepare(level, pos, state);
        if (transfer.batch != null) {
            var target = transfer.batch.changes().getLast();
            if (state.getValue(FILTER) == Filter.LAVA_BUCKET)
                LavaBucketPort.fill(transfer.batch, pos, state);
            else if (target.box() instanceof HopperBlockEntity hopper)
                dispatch(transfer.batch, hopper, target.replacement(), state.getValue(FACING).getOpposite());
            else if (target.box() instanceof CrafterBlockEntity table)
                loadCrafter(pos, state, transfer.batch, table);
            else deliver(transfer.batch);
        }
        /// 补足配额和等漏斗排空不是堵料。
        boolean blocked = transfer.phase.equals("full");
        if (blocked != state.getValue(BLOCKED) && PowerCableBlock.loaded(level, pos) == state) {
            level.setBlock(pos, state.setValue(BLOCKED, blocked), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
        }
        level.scheduleTick(pos, this, INTERVAL);
    }

    /// 先扣料再补货。原版炉的燃料槽不像木桶，写入后还需显式通知。
    private static void deliver(Batch batch) {
        batch.deliverSingleOutput();
        if (batch.changes().getLast().box() instanceof FurnaceBlockEntity furnace) furnace.setChanged();
        batch.changes().getFirst().box().setChanged();
    }

    /// 暂扣后桶原槽，漏斗接货时看到的是扣料后的库存。原生空漏斗只会整收或拒收。
    private static void dispatch(Batch batch, HopperBlockEntity hopper, ItemStack parcel, Direction entry) {
        var changes = batch.changes();
        Container source = changes.getFirst().box();
        int slots = changes.size() - 1;
        var stacks = new ItemStack[slots];
        int[] counts = new int[slots];
        int left = parcel.getCount();
        for (int i = 0; i < slots; i++) {
            SlotChange change = changes.get(i);
            var held = source.getItem(change.slot());
            if (!held.getComponentsPatch().isEmpty() || !ItemStack.isSameItemSameComponents(held, parcel)) return;
            int take = held.getCount() - change.replacement().getCount();
            if (take <= 0 || take > left) return;
            left -= take;
            stacks[i] = held;
            counts[i] = held.getCount();
        }
        if (left != 0) return;
        for (int i = 0; i < slots; i++) stacks[i].setCount(changes.get(i).replacement().getCount());
        if (!HopperBlockEntity.addItem(source, hopper, parcel, entry).isEmpty()) {
            for (int i = 0; i < slots; i++) stacks[i].setCount(counts[i]);
            return;
        }
        source.setChanged();
    }

    /// 只在前桶补齐样品的缺口；其他原料和带额外组件的物品不占配额。
    private static int shortfall(Container box, ItemStack plain, int goal) {
        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            ItemStack stack = box.getItem(slot);
            if (!ItemStack.isSameItemSameComponents(stack, plain)) continue;
            goal -= stack.getCount();
            if (goal <= 0) return 0;
        }
        return goal;
    }

    private record Transfer(String phase, @Nullable Item item, @Nullable Batch batch, @Nullable Container waitingOn,
                            int amount) {
        Transfer(String phase) { this(phase, null, null, null, 0); }

        Component status(boolean filtered, boolean restock) {
            if (item == null) return Component.translatable(STATUS + phase);
            ItemStack plain = item.getDefaultInstance();
            String key = STATUS + (restock ? "restock_" : filtered ? "filtered_" : "") + phase;
            if (waitingOn != null) {
                int present = amount - shortfall(waitingOn, plain, amount);
                if (restock && item == Items.COBBLESTONE)
                    return Component.translatable(STATUS + "filtered_short", present, amount);
                return filtered ? Component.translatable(key, present, amount)
                        : Component.translatable(key, plain.getHoverName(), present, amount);
            }
            if (restock) return Component.translatable(key, amount);
            return filtered ? Component.translatable(key) : Component.translatable(key, plain.getHoverName());
        }
    }

    static boolean drawsEmptyBuckets(BlockState state, Direction outward) {
        return state.is(ContentRegistry.METERED_FEEDER.get()) && state.getValue(FACING) == outward
                && state.getValue(FILTER) == Filter.BUCKET && state.getValue(BATCH) == Portion.ONE
                && !state.getValue(RESTOCK);
    }

    /// 只说明这台给料器设置了整批九粒，不推断下游工位。
    public static @Nullable Item nuggetSampleForGuide(BlockState state) {
        if (!state.is(ContentRegistry.METERED_FEEDER.get()) || state.getValue(BATCH) != Portion.NINE
                || state.getValue(RESTOCK)) return null;
        Filter sample = state.getValue(FILTER);
        return sample == Filter.IRON_NUGGET || sample == Filter.COPPER_NUGGET ? sample.item() : null;
    }

    private static boolean filledBucket(@Nullable Filter filter) {
        return filter == Filter.WATER_BUCKET || filter == Filter.LAVA_BUCKET;
    }

    /// 装液桶不堆叠，锁样后固定一件。
    private static int portion(BlockState state) {
        return filledBucket(state.getValue(FILTER)) ? 1 : state.getValue(BATCH).size;
    }

    private static Transfer prepare(ServerLevel level, BlockPos pos, BlockState state) {
        Direction front = state.getValue(FACING);
        BlockPos input = pos.relative(front.getOpposite());
        BlockPos output = pos.relative(front);
        if (!level.isAreaLoaded(pos, 2) || !MechanicalPressBlock.active(level, pos)
                || !available(level, input) || !available(level, output)) return new Transfer("unloaded");
        if (level.hasNeighborSignal(pos)) return new Transfer("paused");
        Item item = state.getValue(FILTER).item();
        boolean restock = item != null && state.getValue(RESTOCK);
        if (item == Items.LAVA_BUCKET) {
            if (restock || state.getValue(BATCH) != Portion.ONE) return new Transfer("lava_mode");
            var pot = pos.above();
            if (!available(level, pot)) return new Transfer("unloaded");
            if (!level.getBlockState(pot).is(Blocks.LAVA_CAULDRON)) return new Transfer("lava_wait");
            var fill = new Batch(level);
            String fault = LavaBucketPort.reserve(fill, pot, input, output);
            return fault == null ? new Transfer("lava_ready", null, fill, null, 1) : new Transfer(fault);
        }
        Container source = barrel(level, input);
        boolean warehouse = restock && source == null && TransportBlockEntity.paired(level.getBlockState(input));
        if (source == null && !restock && state.getValue(BATCH) == Portion.NINE
                && (item == Items.IRON_INGOT || item == Items.COPPER_INGOT) && level.getBlockState(input).isAir())
            return blastBatch(level, pos, state, item, output);
        if (source == null && !restock && state.getValue(BATCH) == Portion.NINE
                && (item == Items.IRON_NUGGET || item == Items.COPPER_NUGGET) && level.getBlockState(input).isAir())
            return nuggetBatch(level, pos, state, item, input, output);
        if (source == null && !warehouse) return new Transfer(restock ? "restock_input" : "input");
        var port = level.getBlockState(output);
        if (restock && item == Items.CHARCOAL && state.getValue(BATCH) == Portion.ONE && port.is(Blocks.FURNACE))
            return charcoalBatch(level, pos, state, input, source, output, port);
        if (port.is(Blocks.CRAFTER) && (item == ContentRegistry.RESONANT_FLUX.get()
                || !restock && state.getValue(BATCH) == Portion.NINE
                && (item == Items.IRON_NUGGET || item == Items.COPPER_NUGGET
                    || item == Items.RAW_IRON || item == Items.RAW_COPPER)))
            return crafterBatch(level, state, input, source, output, port, item);
        if (port.is(Blocks.HOPPER) && !restock && item != null && source instanceof BarrelBlockEntity barrel
                && (TransportBlockEntity.oreSample(item.getDefaultInstance())
                    || state.getValue(BATCH) == Portion.NINE && (item == Items.IRON_NUGGET || item == Items.COPPER_NUGGET)))
            return hopperBatch(level, pos, state, barrel, port, item);
        if (!WorksCrateBlock.accepts(port)) return new Transfer("output");
        boolean screening = restock && item == Items.COBBLESTONE;
        Container target = screening ? nativeBarrel(level, output) : MechanicalPressBlock.inventory(level, output);
        if (target == null || target == source) return new Transfer("output");

        int amount = portion(state);
        if (restock) {
            /// 一盘筛洗用一组圆石。档位仍限制每次移交量，末批只补缺口。
            int goal = screening ? SCREENING_STOCK : amount;
            amount = Math.min(amount, shortfall(target, item.getDefaultInstance(), goal));
            if (amount == 0) return new Transfer("stocked");
            if (warehouse) return fromWarehouse(level, input, output, target, item, amount);
        } else if (item == null) item = firstMaterial(source);
        if (item == null) return new Transfer("empty");
        var batch = new Batch(level);
        if (!batch.reserve(source, item, -amount)) return new Transfer("short", item, null, source, amount);
        if (target.getMaxStackSize(item.getDefaultInstance()) < amount || !batch.reserve(target, item, amount)) {
            return restock ? new Transfer("full", item, null, null, amount) : new Transfer("full");
        }
        return barrelDelivery(input, output, item, batch, amount);
    }

    /// 助剂用两种原料。金属粒或粗矿铺满九格，合成仍由原版控制。
    private static Transfer crafterBatch(ServerLevel level, BlockState state, BlockPos input, @Nullable Container source,
                                         BlockPos output, BlockState port, Item sample) {
        boolean flux = sample == ContentRegistry.RESONANT_FLUX.get();
        if (state.getValue(RESTOCK) || state.getValue(BATCH) != (flux ? Portion.ONE : Portion.NINE)
                || port.getValue(BlockStateProperties.ORIENTATION).front() != state.getValue(FACING))
            return new Transfer(flux ? "flux_mode" : "nugget_grid");
        if (!(source instanceof BarrelBlockEntity barrel) || barrel.getClass() != BarrelBlockEntity.class
                || barrel.getLevel() != level || !input.equals(barrel.getBlockPos()))
            return new Transfer(flux ? "flux_input" : "input");
        if (!level.isAreaLoaded(output, 2) || !ComparatorOutput.canNotify(level, input)) return new Transfer("unloaded");
        if (!idleCrafter(level, output, port)) return new Transfer("flux_idle");
        var grid = CrafterGrid.read(level, output, port, sample);
        if (grid == null) return new Transfer(flux ? "flux_grid" : "nugget_grid");
        var batch = new Batch(level);
        if (flux) {
            if (!batch.reserve(barrel, ContentRegistry.ARCANE_CHIP.get(), -1)
                    || !batch.reserve(barrel, ContentRegistry.STEEL_PLATE.get(), -1)) return new Transfer("flux_input");
        } else if (!batch.reserve(barrel, sample, -Portion.NINE.size)) {
            String shortage = input.getY() > output.getY() ? "nugget_short" : "short";
            return new Transfer(shortage, sample, null, barrel, Portion.NINE.size);
        }
        if (level.getBlockTicks().willTickThisTick(output, Blocks.CRAFTER)) return new Transfer("flux_idle");
        for (int i = 0; i < grid.slots.length; i++)
            batch.changes().add(new SlotChange(grid.table, grid.slots[i], grid.ingredient(i).getDefaultInstance()));
        return flux ? new Transfer("flux_ready", null, batch, null, 1)
                : new Transfer("ready", sample, batch, null, Portion.NINE.size);
    }

    private static boolean idleCrafter(ServerLevel level, BlockPos output, BlockState port) {
        return !port.getValue(BlockStateProperties.TRIGGERED) && !port.getValue(BlockStateProperties.CRAFTING)
                && !level.hasNeighborSignal(output) && !level.getBlockTicks().hasScheduledTick(output, Blocks.CRAFTER);
    }

    private record CrafterGrid(CrafterBlockEntity table, Item sample, int[] slots) {
        Item ingredient(int index) {
            if (sample != ContentRegistry.RESONANT_FLUX.get()) return sample;
            return index == 0 ? ContentRegistry.ARCANE_CHIP.get() : ContentRegistry.STEEL_PLATE.get();
        }

        static @Nullable CrafterGrid read(ServerLevel level, BlockPos pos, BlockState state, Item sample) {
            if (!(TransportBlockEntity.present(level, pos) instanceof CrafterBlockEntity table)
                    || table.getClass() != CrafterBlockEntity.class || table.getType() != BlockEntityTypes.CRAFTER
                    || table.getLevel() != level || !pos.equals(table.getBlockPos()) || table.getBlockState() != state
                    || table.getLootTable() != null || table.getContainerSize() != 9) return null;
            var grid = new CrafterGrid(table, sample, new int[sample == ContentRegistry.RESONANT_FLUX.get() ? 2 : 9]);
            int count = 0;
            for (int i = 0; i < table.getContainerSize(); i++) {
                if (!table.getItem(i).isEmpty()) return null;
                if (table.isSlotDisabled(i)) continue;
                if (count == grid.slots.length || !table.canPlaceItem(i, grid.ingredient(count).getDefaultInstance()))
                    return null;
                grid.slots[count++] = i;
            }
            return count == grid.slots.length ? grid : null;
        }
    }

    /// 只从预留时的同一只桶取料；上方倒桶要保持后口为空。两端写齐再通知比较器。
    private static void loadCrafter(BlockPos pos, BlockState state, Batch batch, CrafterBlockEntity table) {
        ServerLevel level = batch.level();
        Direction front = state.getValue(FACING);
        BlockPos input = pos.relative(front.getOpposite()), output = pos.relative(front);
        if (!available(level, pos) || !available(level, input) || !available(level, output)
                || PowerCableBlock.loaded(level, pos) != state || !level.isAreaLoaded(pos, 2)
                || !level.isAreaLoaded(output, 2) || level.hasNeighborSignal(pos)) return;
        var port = level.getBlockState(output);
        if (!port.is(Blocks.CRAFTER) || port.getValue(BlockStateProperties.ORIENTATION).front() != front
                || !idleCrafter(level, output, port)) return;
        Item sample = state.getValue(FILTER).item();
        if (sample == null) return;
        var grid = CrafterGrid.read(level, output, port, sample);
        if (grid == null || grid.table != table) return;
        var changes = batch.changes();
        int inputs = changes.size() - grid.slots.length;
        for (int i = 0; i < grid.slots.length; i++)
            if (grid.slots[i] != changes.get(inputs + i).slot()) return;
        if (changes.getFirst().box() instanceof BarrelBlockEntity source && source.getBlockPos().equals(pos.above())) {
            if (sample != nuggetSampleForGuide(state) || !level.getBlockState(input).isAir()) return;
            input = source.getBlockPos();
            if (!available(level, input) || !downwardBarrel(level.getBlockState(input))) return;
        }
        var barrel = nativeBarrel(level, input);
        if (barrel == null || barrel != changes.getFirst().box() || !ComparatorOutput.canNotify(level, input)) return;
        int remaining = grid.slots.length;
        for (int i = 0; i < inputs; i++) {
            var take = changes.get(i);
            var stack = barrel.getItem(take.slot());
            int amount = stack.getCount() - take.replacement().getCount();
            if (amount <= 0 || !ItemStack.isSameItemSameComponents(stack, grid.ingredient(i).getDefaultInstance())) return;
            remaining -= amount;
        }
        if (remaining != 0 || level.getBlockTicks().willTickThisTick(output, Blocks.CRAFTER)) return;
        for (int i = 0; i < inputs; i++) {
            var take = changes.get(i);
            barrel.setItem(take.slot(), take.replacement(), true);
        }
        for (int i = inputs; i < changes.size(); i++) {
            var give = changes.get(i);
            table.setItem(give.slot(), give.replacement(), true);
        }
        barrel.setChanged();
        table.setChanged();
    }

    private static Transfer barrelDelivery(BlockPos input, BlockPos output, Item item, Batch batch, int amount) {
        var changes = batch.changes();
        var last = changes.getLast();
        if (!ComparatorOutput.canMarkChanged(batch.level(), input, changes.getFirst().box())
                || !ComparatorOutput.canSetItem(batch.level(), output, last.box(), last.slot()))
            return new Transfer("unloaded");
        return new Transfer("ready", item, batch, null, amount);
    }

    private static boolean downwardBarrel(BlockState state) {
        return WorksCrateBlock.accepts(state) && state.getValue(BlockStateProperties.FACING) == Direction.DOWN;
    }

    /// 上层选矿桶口朝下、后格留空时，向前桶送同种九粒或直接装入原版合成器。
    private static Transfer nuggetBatch(ServerLevel level, BlockPos pos, BlockState state, Item item,
                                        BlockPos rear, BlockPos output) {
        BlockPos top = pos.above();
        if (!available(level, top)) return new Transfer("unloaded");
        var port = level.getBlockState(top);
        if (!downwardBarrel(port)) return new Transfer("nugget_input");
        var source = nativeBarrel(level, top);
        if (source == null) return new Transfer("unloaded");
        var target = nativeBarrel(level, output);
        if (target == null) {
            var face = level.getBlockState(output);
            if (face.is(Blocks.CRAFTER)) return crafterBatch(level, state, top, source, output, face, item);
            return new Transfer("output");
        }
        int amount = Portion.NINE.size;
        var batch = new Batch(level);
        if (!batch.reserve(source, item, -amount)) return new Transfer("nugget_short", item, null, source, amount);
        if (!batch.reserve(target, item, amount)) return new Transfer("full");
        if (!ComparatorOutput.canNotify(level, top) || !ComparatorOutput.canNotify(level, output)
                || PowerCableBlock.loaded(level, pos) != state || !level.getBlockState(rear).isAir()
                || nativeBarrel(level, top) != source || source.getBlockState() != port
                || nativeBarrel(level, output) != target || !nuggetSlots(batch, source, target, item))
            return new Transfer("unloaded");
        return new Transfer("nugget_ready", null, batch, null, amount);
    }

    private static @Nullable BarrelBlockEntity nativeBarrel(ServerLevel level, BlockPos pos) {
        return MechanicalPressBlock.inventory(level, pos) instanceof BarrelBlockEntity barrel
                && barrel.getClass() == BarrelBlockEntity.class && barrel.getLevel() == level
                && pos.equals(barrel.getBlockPos()) ? barrel : null;
    }

    /// 只重读预留槽。前桶若需新开一格，只能由最后一次 setItem 写入。
    private static boolean nuggetSlots(Batch batch, Container source, Container target, Item item) {
        ItemStack plain = item.getDefaultInstance();
        int taken = 0, placed = 0;
        for (var change : batch.changes()) {
            var live = change.box().getItem(change.slot());
            if (live.isEmpty() ? change != batch.changes().getLast() : !ItemStack.isSameItemSameComponents(live, plain))
                return false;
            int delta = change.replacement().getCount() - live.getCount();
            if (change.box() == source && delta < 0) taken -= delta;
            else if (change.box() == target && delta > 0) placed += delta;
            else return false;
        }
        return taken == Portion.NINE.size && placed == taken;
    }

    /// 制炭炉只补一份待烧燃料，其余木炭留给共用后桶的锅炉。
    private static Transfer charcoalBatch(ServerLevel level, BlockPos pos, BlockState state, BlockPos input,
                                          @Nullable Container source, BlockPos output, BlockState port) {
        var wait = new Transfer("charcoal_wait");
        if (!(source instanceof BarrelBlockEntity barrel) || barrel.getClass() != BarrelBlockEntity.class
                || barrel.getLevel() != level || !input.equals(barrel.getBlockPos()) || barrel.isLocked()) return wait;
        if (!(TransportBlockEntity.present(level, output) instanceof FurnaceBlockEntity furnace)
                || furnace.getClass() != FurnaceBlockEntity.class || !TransportBlockEntity.furnacePort(furnace)
                || furnace.getLevel() != level || !output.equals(furnace.getBlockPos()) || furnace.getBlockState() != port)
            return new Transfer("unloaded");
        if (furnace.isLocked()) return wait;
        var logs = furnace.getItem(AbstractFurnaceMenu.INGREDIENT_SLOT);
        if (!logs.is(ItemTags.LOGS_THAT_BURN) || !logs.getComponentsPatch().isEmpty()) return wait;
        Direction entry = state.getValue(FACING).getOpposite();
        for (int slot : furnace.getSlotsForFace(entry)) {
            if (slot != AbstractFurnaceMenu.FUEL_SLOT) continue;
            var held = furnace.getItem(slot);
            if (!held.isEmpty()) {
                boolean bucket = held.is(Items.BUCKET) && held.getCount() == 1 && held.getComponentsPatch().isEmpty();
                return new Transfer(bucket ? "charcoal_bucket" : "charcoal_busy");
            }
            var charcoal = Items.CHARCOAL.getDefaultInstance();
            if (!furnace.canPlaceItem(slot, charcoal) || !furnace.canPlaceItemThroughFace(slot, charcoal, entry)
                    || furnace.getMaxStackSize(charcoal) < 1) return wait;
            var take = MechanicalPressBlock.findInput(barrel, charcoal);
            if (take == null) return new Transfer("charcoal_missing");
            if (!ComparatorOutput.canNotify(level, input) || !ComparatorOutput.canNotify(level, output)
                    || PowerCableBlock.loaded(level, pos) != state || nativeBarrel(level, input) != barrel
                    || TransportBlockEntity.present(level, output) != furnace || furnace.getBlockState() != port
                    || furnace.getItem(AbstractFurnaceMenu.INGREDIENT_SLOT) != logs || !furnace.getItem(slot).isEmpty())
                return new Transfer("unloaded");
            var fuel = barrel.getItem(take.slot());
            if (!fuel.is(Items.CHARCOAL) || !fuel.getComponentsPatch().isEmpty()
                    || fuel.getCount() != take.replacement().getCount() + 1
                    || !barrel.canTakeItem(furnace, take.slot(), fuel)) return wait;
            var batch = new Batch(level);
            batch.changes().add(take);
            batch.changes().add(new SlotChange(furnace, slot, charcoal));
            return new Transfer("ready", Items.CHARCOAL, batch, null, 1);
        }
        return wait;
    }

    /// 高炉优先交九锭，等下一批时才可向下退桶。
    private static Transfer blastBatch(ServerLevel level, BlockPos pos, BlockState state, Item item, BlockPos output) {
        BlockPos top = pos.above();
        if (!available(level, top)) return new Transfer("unloaded");
        var port = level.getBlockState(top);
        if (!port.is(Blocks.BLAST_FURNACE)) return new Transfer("blast_input");
        if (!(TransportBlockEntity.present(level, top) instanceof BlastFurnaceBlockEntity furnace)
                || furnace.getClass() != BlastFurnaceBlockEntity.class || !TransportBlockEntity.furnacePort(furnace)
                || furnace.getLevel() != level || !top.equals(furnace.getBlockPos()) || furnace.getBlockState() != port)
            return new Transfer("unloaded");

        int amount = Portion.NINE.size;
        for (int slot : furnace.getSlotsForFace(Direction.DOWN)) {
            if (slot != AbstractFurnaceMenu.RESULT_SLOT) continue;
            var ingots = furnace.getItem(slot);
            int count = ingots.getCount();
            if (count < amount) return blastBucket(level, pos, state, item, output, furnace, ingots);
            if (!ingots.getComponentsPatch().isEmpty()
                    || !ItemStack.isSameItemSameComponents(ingots, item.getDefaultInstance())
                    || !furnace.canTakeItemThroughFace(slot, ingots, Direction.DOWN)) return new Transfer("blast_wait");
            if (!ComparatorOutput.canNotify(level, output) || PowerCableBlock.loaded(level, pos) != state
                    || !level.getBlockState(pos.relative(state.getValue(FACING).getOpposite())).isAir()
                    || TransportBlockEntity.present(level, top) != furnace || furnace.getItem(slot) != ingots
                    || ingots.getCount() != count) return new Transfer("unloaded");
            if (!(barrel(level, output) instanceof BarrelBlockEntity target) || target.getClass() != BarrelBlockEntity.class
                    || target.getLevel() != level || !output.equals(target.getBlockPos())) return new Transfer("output");
            var batch = new Batch(level);
            batch.changes().add(new SlotChange(furnace, slot, ingots.copyWithCount(count - amount)));
            if (!batch.reserve(target, item, amount)) return new Transfer("full");
            return new Transfer("blast_ready", null, batch, null, amount);
        }
        return new Transfer("blast_wait");
    }

    /// 压矿块每次正好出九锭。成品格清空时，只认仍在炉里的同种粗矿块。
    private static Transfer blastBucket(ServerLevel level, BlockPos pos, BlockState state, Item item, BlockPos output,
                                        BlastFurnaceBlockEntity furnace, ItemStack ingots) {
        var wait = new Transfer("blast_wait");
        int fuel = AbstractFurnaceMenu.FUEL_SLOT;
        var bucket = furnace.getItem(fuel);
        if (bucket.getCount() != 1 || !bucket.is(Items.BUCKET) || !bucket.getComponentsPatch().isEmpty()) return wait;
        var packed = item == Items.IRON_INGOT ? Blocks.RAW_IRON_BLOCK : Blocks.RAW_COPPER_BLOCK;
        int slot = ingots.isEmpty() ? AbstractFurnaceMenu.INGREDIENT_SLOT : AbstractFurnaceMenu.RESULT_SLOT;
        var material = furnace.getItem(slot);
        if (!material.is(ingots.isEmpty() ? packed.asItem() : item) || !material.getComponentsPatch().isEmpty())
            return wait;
        if (!FurnaceFuelPort.canTakeBelow(furnace, fuel, bucket)) return wait;

        var bottom = pos.below();
        if (!available(level, bottom) || !WorksCrateBlock.accepts(level.getBlockState(bottom))
                || !WorksCrateBlock.accepts(level.getBlockState(output))) return wait;
        var barrel = nativeBarrel(level, bottom);
        if (barrel == null || barrel.getBlockState().getValue(BlockStateProperties.FACING) != Direction.UP) return wait;
        var front = nativeBarrel(level, output);
        if (front == null || !new Batch(level).reserve(front, item, Portion.NINE.size)) return wait;
        var rear = pos.relative(state.getValue(FACING).getOpposite());
        if (!ComparatorOutput.canNotify(level, pos.above()) || !ComparatorOutput.canNotify(level, bottom)
                || PowerCableBlock.loaded(level, pos) != state || !level.getBlockState(rear).isAir()
                || TransportBlockEntity.present(level, pos.above()) != furnace || furnace.getItem(fuel) != bucket
                || bucket.getCount() != 1 || furnace.getItem(slot) != material
                || furnace.getItem(AbstractFurnaceMenu.RESULT_SLOT) != ingots || ingots.getCount() >= Portion.NINE.size
                || nativeBarrel(level, output) != front || nativeBarrel(level, bottom) != barrel)
            return new Transfer("unloaded");
        var returned = MechanicalPressBlock.bucketSpace(barrel);
        if (returned == null) return wait;
        var batch = new Batch(level);
        batch.changes().add(new SlotChange(furnace, fuel, ItemStack.EMPTY));
        batch.changes().add(returned);
        return new Transfer("blast_bucket", null, batch, null, 1);
    }

    /// 只装一批已锁定的矿货；漏斗下方的去向和下放节拍由原版负责。
    private static Transfer hopperBatch(ServerLevel level, BlockPos pos, BlockState state,
                                        BarrelBlockEntity barrel, BlockState port, Item item) {
        Direction front = state.getValue(FACING);
        BlockPos input = pos.relative(front.getOpposite());
        BlockPos output = pos.relative(front);
        if (port.getValue(HopperBlock.FACING) != Direction.DOWN) return new Transfer("hopper_direction");
        if (!port.getValue(HopperBlock.ENABLED)) return new Transfer("hopper_locked");
        if (!(TransportBlockEntity.present(level, output) instanceof HopperBlockEntity hopper)
                || hopper.getClass() != HopperBlockEntity.class || hopper.getType() != BlockEntityTypes.HOPPER
                || hopper.getLevel() != level || !output.equals(hopper.getBlockPos()) || hopper.getBlockState() != port
                || hopper.getLootTable() != null || hopper.getContainerSize() != HopperBlockEntity.HOPPER_CONTAINER_SIZE)
            return new Transfer("unloaded");
        if (!hopper.isEmpty()) return new Transfer("hopper_wait");
        if (barrel.getClass() != BarrelBlockEntity.class || barrel.getLevel() != level || !input.equals(barrel.getBlockPos())
                || !ComparatorOutput.canNotify(level, input) || !ComparatorOutput.canNotify(level, output)
                || PowerCableBlock.loaded(level, pos) != state || TransportBlockEntity.present(level, input) != barrel
                || TransportBlockEntity.present(level, output) != hopper || hopper.getBlockState() != port
                || barrel.getLootTable() != null || hopper.getLootTable() != null) return new Transfer("unloaded");
        int amount = portion(state);
        var parcel = item.getDefaultInstance().copyWithCount(amount);
        if (!hopper.isEmpty() || !hopper.canPlaceItem(0, parcel) || hopper.getMaxStackSize(parcel) < amount)
            return new Transfer("hopper_wait");
        var batch = new Batch(level);
        if (!batch.reserve(barrel, item, -amount)) return new Transfer("short", item, null, barrel, amount);
        batch.changes().add(new SlotChange(hopper, 0, parcel));
        return new Transfer("hopper_ready", null, batch, null, amount);
    }

    /// 前桶确有缺口且放得下时，才把后方大箱的两半合为一次取料。
    private static Transfer fromWarehouse(ServerLevel level, BlockPos input, BlockPos output,
                                          Container target, Item item, int amount) {
        var delivery = new Batch(level);
        if (target.getMaxStackSize(item.getDefaultInstance()) < amount || !delivery.reserve(target, item, amount))
            return new Transfer("full", item, null, null, amount);
        if (!(MechanicalPressBlock.inventory(level, input) instanceof CompoundContainer source))
            return new Transfer("warehouse");
        var batch = new Batch(level);
        if (!batch.reserve(source, item, -amount)) return new Transfer("short", item, null, source, amount);
        batch.changes().addAll(delivery.changes());
        return barrelDelivery(input, output, item, batch, amount);
    }

    private static boolean available(ServerLevel level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos)
                && MechanicalPressBlock.active(level, pos);
    }

    private static @Nullable Container barrel(ServerLevel level, BlockPos pos) {
        return WorksCrateBlock.accepts(level.getBlockState(pos)) ? MechanicalPressBlock.inventory(level, pos) : null;
    }

    private static @Nullable Item firstMaterial(Container source) {
        for (int slot = 0; slot < source.getContainerSize(); slot++) {
            ItemStack stack = source.getItem(slot);
            if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty()
                    || source.getMaxStackSize(stack) < Portion.EIGHT.size) continue;
            Item item = stack.getItem();
            if (ItemStack.isSameItemSameComponents(stack, item.getDefaultInstance())) return item;
        }
        return null;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        Item filter = state.getValue(FILTER).item();
        int needed = portion(state);
        boolean restock = filter != null && state.getValue(RESTOCK);
        Transfer transfer = prepare(level, pos, state);
        if (transfer.phase.startsWith("flux_") || transfer.phase.equals("lava_mode"))
            return Component.translatable(STATUS + transfer.phase);
        String key = !restock ? "summary" : filter == Items.COBBLESTONE ? "restock_stone" : "restock";
        var summary = Component.translatable(STATUS + key, needed, transfer.status(filter != null, restock));
        if (transfer.phase.equals("paused")) {
            StockSensorBlock.appendDirectSignal(level, pos, state.getValue(FACING), summary);
        }
        if (filter == null) return summary;
        return Component.translatable(STATUS + "filter", filter.getDefaultInstance().getHoverName())
                .append(" · ").append(summary);
    }

    private static boolean controlChip(ItemStack stack) {
        return stack.is(ContentRegistry.ARCANE_CHIP.get()) && stack.getComponentsPatch().isEmpty();
    }

    public static boolean nuggetPreset(Player player, ItemStack stack) {
        return player.isSecondaryUseActive() && player.getOffhandItem().isEmpty() && !stack.isEmpty()
                && (stack.is(Items.IRON_NUGGET) || stack.is(Items.COPPER_NUGGET))
                && stack.getComponentsPatch().isEmpty();
    }

    /// 只为给料器的九粒手势放行潜行交互。锁样、批量和补足模式在同一次方块更新中生效。
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void allowNuggetPreset(PlayerInteractEvent.RightClickBlock event) {
        var player = event.getEntity();
        if (event.getHand() != InteractionHand.MAIN_HAND || !event.getUseBlock().isDefault()
                || event.getUseItem().isFalse() || !nuggetPreset(player, event.getItemStack())
                || !player.isAlive() || !player.mayBuild() || player.isSpectator()) return;
        var pos = event.getPos();
        var hit = event.getHitVec();
        if (hit.getType() != HitResult.Type.BLOCK || hit.isInside() || !hit.getBlockPos().equals(pos)
                || !player.isWithinBlockInteractionRange(pos, 0.0) || !event.getLevel().mayInteract(player, pos)) return;
        var target = PowerCableBlock.loaded(event.getLevel(), pos);
        if (target != null && target.is(ContentRegistry.METERED_FEEDER.get())) event.setUseBlock(TriState.TRUE);
    }

    private static boolean hitsFeeder(ServerLevel level, Player player, BlockPos pos, BlockHitResult hit) {
        if (hit.getType() != HitResult.Type.BLOCK || hit.isInside() || !hit.getBlockPos().equals(pos)) return false;
        var eye = player.getEyePosition();
        var start = BlockPos.containing(eye);
        var point = hit.getLocation();
        if (eye.distanceTo(point) > player.blockInteractionRange()
                || !level.hasChunksAt(BlockPos.min(start, pos), BlockPos.max(start, pos))) return false;
        var end = point.add(point.subtract(eye).scale(0.001));
        if (!BlockPos.containing(end).equals(pos)) return false;
        var ray = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return ray.getType() == HitResult.Type.BLOCK && !ray.isInside() && ray.getBlockPos().equals(pos)
                && ray.getDirection() == hit.getDirection() && ray.getLocation().distanceTo(point) <= 0.001;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        boolean toggle = controlChip(stack);
        Filter sample = Filter.sample(stack, player);
        if (!toggle && sample == null) return InteractionResult.PASS;
        if (filledBucket(sample) && player.isSecondaryUseActive()) return InteractionResult.PASS;
        if (!player.mayBuild() || player.isSpectator() || !player.isWithinBlockInteractionRange(pos, 0.0)
                || !level.mayInteract(player, pos)) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (player.level() != server || !PowerCableBlock.activePosition(server, pos)) return InteractionResult.FAIL;
            BlockState current = PowerCableBlock.loaded(server, pos);
            if (current == null || !current.is(this)) return InteractionResult.FAIL;
            ItemStack held = player.getMainHandItem();
            BlockState next = current;
            if (toggle) {
                if (!controlChip(held)) return InteractionResult.FAIL;
                if (current.getValue(FILTER) == Filter.ANY) {
                    player.sendOverlayMessage(Component.translatable(STATUS + "sample_first"));
                    return InteractionResult.SUCCESS;
                }
                next = current.cycle(RESTOCK);
            } else {
                if (Filter.sample(held, player) != sample) return InteractionResult.FAIL;
                if (nuggetPreset(player, held)) {
                    if (current != state || !player.isAlive() || !hitsFeeder(server, player, pos, hit))
                        return InteractionResult.FAIL;
                    next = current.setValue(FILTER, sample).setValue(BATCH, Portion.NINE).setValue(RESTOCK, false);
                } else if (sample != Filter.ANY) next = current.setValue(FILTER, sample);
                else if (!player.isSecondaryUseActive()) next = current.cycle(BATCH);
                else if (player.getOffhandItem().isEmpty())
                    next = current.setValue(FILTER, Filter.ANY).setValue(RESTOCK, false);
            }
            if (filledBucket(next.getValue(FILTER))) next = next.setValue(BATCH, Portion.ONE);
            if (next != current) next = next.setValue(BLOCKED, false);
            if (next != current && !server.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) {
                return InteractionResult.FAIL;
            }
            boolean cleared = current.getValue(FILTER) != Filter.ANY && next.getValue(FILTER) == Filter.ANY;
            player.sendOverlayMessage(cleared ? Component.translatable(STATUS + "cleared") : readStatus(server, pos, next));
        }
        return InteractionResult.SUCCESS;
    }
}
