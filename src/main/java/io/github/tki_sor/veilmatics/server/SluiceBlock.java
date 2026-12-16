package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.WashSchedule;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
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
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/// 侧接流动水。沉积和解团每秒一步，碎石筛洗每三秒一步。
public final class SluiceBlock extends Block implements PowerProbeItem.LocalReadout {
    private static final int STEPS = WashSchedule.STEPS;
    public static final int ORE_PER_BLOCK = 9;
    public static final int STONE_PER_SIFT = 64;
    public static final IntegerProperty SECONDS = IntegerProperty.create("seconds", 0, STEPS);
    public static final IntegerProperty CYCLE = IntegerProperty.create("cycle", 0, WashSchedule.LOTS - 1);
    public static final BooleanProperty UNPACK = BooleanProperty.create("unpack");
    private static final EnumProperty<Sift> SIFT = EnumProperty.create("sift", Sift.class);
    private static final String STATUS = "status.veilmatics.sluice.";

    private enum Sift implements StringRepresentable {
        NONE, IRON, COPPER;

        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }

        Item ore() {
            return switch (this) {
                case IRON -> Items.RAW_IRON;
                case COPPER -> Items.RAW_COPPER;
                case NONE -> Items.AIR;
            };
        }
    }

    public SluiceBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(SECONDS, 0).setValue(CYCLE, 0)
                .setValue(UNPACK, false).setValue(SIFT, Sift.NONE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SECONDS, CYCLE, UNPACK, SIFT);
    }

    public static boolean usesTopInput(BlockState state) {
        return state.is(ContentRegistry.SLUICE.get())
                && (state.getValue(UNPACK) || state.getValue(SIFT) != Sift.NONE);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && old.getBlock() != this) {
            server.scheduleTick(pos, this, WashSchedule.period(state.getValue(SIFT) != Sift.NONE));
        }
    }

    @Override
    protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                  @Nullable Direction direction) {
        return direction != null;
    }

    private static @Nullable String pauseReason(ServerLevel level, BlockPos pos) {
        if (!PowerCableBlock.activePosition(level, pos) || !level.isInWorldBounds(pos.below())
                || !level.isAreaLoaded(pos, 2)) return "unavailable";
        if (level.hasNeighborSignal(pos)) return "paused";
        boolean unknown = false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos neighbor = pos.relative(side);
            if (!PowerCableBlock.activePosition(level, neighbor)) {
                unknown = true;
                continue;
            }
            var fluid = level.getFluidState(neighbor);
            if (fluid.getType() == Fluids.WATER && !fluid.isSource()) return null;
        }
        return unknown ? "unavailable" : "water";
    }

    private static Item product(BlockState state) {
        return WashSchedule.copper(state.getValue(CYCLE)) ? Items.COPPER_NUGGET : Items.IRON_NUGGET;
    }

    /// 大箱远半的比较器可能超出盘身已加载的两格范围。
    private static boolean waitingForChest(ServerLevel level, BlockPos outlet, BlockState state, SlotChange output) {
        return output.box() instanceof CompoundContainer && state.getValue(SECONDS) == STEPS - 1
                && !output.canSetItem(level, outlet);
    }

    private static BlockState advance(BlockState state) {
        return state.setValue(SECONDS, (state.getValue(SECONDS) + 1) % STEPS);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var sift = state.getValue(SIFT);
        level.scheduleTick(pos, this, WashSchedule.period(sift != Sift.NONE));
        /// 切入筛洗前已有的预约只负责唤醒，不抵扣第一步所需的三秒。
        if (state.getValue(SECONDS) == STEPS) {
            if (PowerCableBlock.activePosition(level, pos))
                level.setBlock(pos, state.setValue(SECONDS, 0), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
            return;
        }
        if (pauseReason(level, pos) != null) return;
        if (sift != Sift.NONE) {
            sift(level, pos, state, sift.ore());
            return;
        }
        if (state.getValue(UNPACK)) {
            unpack(level, pos, state);
            return;
        }
        var outlet = pos.below();
        var output = MechanicalPressBlock.findOutput(level, outlet, product(state).getDefaultInstance());
        if (output == null || waitingForChest(level, outlet, state, output)) return;
        BlockState next = advance(state);
        boolean ready = next.getValue(SECONDS) == 0;
        if (ready) next = next.cycle(CYCLE);
        if (level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE) && ready) {
            output.apply();
        }
    }

    private static boolean nativeBarrel(ServerLevel level, BlockPos pos, @Nullable Container box) {
        return box instanceof BarrelBlockEntity barrel && barrel.getClass() == BarrelBlockEntity.class
                && barrel.getLevel() == level && barrel.getBlockPos().equals(pos);
    }

    /// 大箱每次查询都会重新包装。按原版顺序记住两半，实际只从选中的半箱取一块。
    private record Feed(Container first, @Nullable Container second) {
        static @Nullable Feed at(ServerLevel level, BlockPos pos) {
            var top = MechanicalPressBlock.inventory(level, pos);
            if (nativeBarrel(level, pos, top)) return new Feed(top, null);
            var pair = PairedChest.at(level, pos, top);
            return pair == null ? null : new Feed(pair.first(), pair.second());
        }

        boolean reserve(Batch batch, Item block) {
            return batch.reserve(first, block, -1) || second != null && batch.reserve(second, block, -1);
        }
    }

    /// 第一槽只取一个矿块，后续槽位共同接收九份粗矿。
    private record Parcel(String phase, @Nullable Item ore, @Nullable Batch batch, @Nullable Feed feed) {
        Parcel(String phase) { this(phase, null, null, null); }

        static Parcel ready(ServerLevel level, Item ore, Batch batch, Feed feed) {
            if (batch.changes().getFirst().box() instanceof ChestBlockEntity chest
                    && !ComparatorOutput.canNotify(level, chest.getBlockPos())) return new Parcel("unavailable");
            return new Parcel("unpack_running", ore, batch, feed);
        }

        Component description() {
            return ore == null ? Component.translatable(STATUS + phase)
                    : Component.translatable(STATUS + phase, ore.getDefaultInstance().getHoverName());
        }

        void deliverIfUnchanged(Parcel planned) {
            if (batch == null || planned.batch == null || ore != planned.ore || feed == null
                    || planned.feed == null || feed.first != planned.feed.first || feed.second != planned.feed.second) return;
            var before = planned.batch.changes();
            var slots = batch.changes();
            var take = slots.getFirst();
            if (take.box() != before.getFirst().box() || take.slot() != before.getFirst().slot()
                    || slots.getLast().box() != before.getLast().box()) return;
            /// 最多新增一个堆，排在最后。先合并已有的堆，再通知出入库。
            for (int i = 1; i < slots.size() - 1; i++) {
                var change = slots.get(i);
                change.box().getItem(change.slot()).setCount(change.replacement().getCount());
            }
            take.exchangeOne(slots.getLast());
        }
    }

    private static Parcel plan(ServerLevel level, BlockPos pos) {
        var top = Feed.at(level, pos.above());
        if (top == null) return new Parcel("unpack_top");
        var batch = new Batch(level);
        Item ore = Items.RAW_IRON;
        if (!top.reserve(batch, Items.RAW_IRON_BLOCK)) {
            if (!top.reserve(batch, Items.RAW_COPPER_BLOCK)) return new Parcel("unpack_input");
            ore = Items.RAW_COPPER;
        }
        var outlet = pos.below();
        var bottom = MechanicalPressBlock.inventory(level, outlet);
        if (!nativeBarrel(level, outlet, bottom) || bottom == top.first) return new Parcel("unpack_bottom");
        if (batch.reserve(bottom, ore, ORE_PER_BLOCK)) return Parcel.ready(level, ore, batch, top);
        if (ore == Items.RAW_IRON) {
            /// 铁批可能已选中部分空余槽。铜批从同一对出入库重新选槽。
            var copper = new Batch(level);
            if (top.reserve(copper, Items.RAW_COPPER_BLOCK) && copper.reserve(bottom, Items.RAW_COPPER, ORE_PER_BLOCK))
                return Parcel.ready(level, Items.RAW_COPPER, copper, top);
        }
        return new Parcel("unpack_full", ore, null, null);
    }

    private static void unpack(ServerLevel level, BlockPos pos, BlockState state) {
        var planned = plan(level, pos);
        if (planned.batch == null) return;
        BlockState next = advance(state);
        if (!level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE) || next.getValue(SECONDS) != 0) return;
        if (PowerCableBlock.loaded(level, pos) != next || pauseReason(level, pos) != null) return;
        plan(level, pos).deliverIfUnchanged(planned);
    }

    private record Screening(String phase, @Nullable Batch batch) {
        Screening(String phase) { this(phase, null); }

        void deliverIfUnchanged(Screening planned) {
            if (batch == null || planned.batch == null) return;
            var slots = batch.changes();
            var before = planned.batch.changes();
            if (slots.size() != before.size() || !(slots.getFirst().box() instanceof BarrelBlockEntity input)
                    || !(slots.getLast().box() instanceof BarrelBlockEntity output)) return;
            for (int i = 0; i < slots.size(); i++) {
                var actual = slots.get(i);
                var expected = before.get(i);
                if (actual.box() != expected.box() || actual.slot() != expected.slot()
                        || !ItemStack.matches(actual.replacement(), expected.replacement())) return;
            }
            /// 先静默落入底桶，再扣圆石与木炭。比较器只看最终状态。
            var deposit = slots.getLast();
            var original = output.getItem(deposit.slot());
            output.setItem(deposit.slot(), deposit.replacement(), true);
            if (!ItemStack.matches(output.getItem(deposit.slot()), before.getLast().replacement())) {
                output.setItem(deposit.slot(), original, true);
                return;
            }
            FurnaceBlockEntity source = null;
            for (int i = 0; i < slots.size() - 1; i++) {
                var debit = slots.get(i);
                if (debit.box() instanceof FurnaceBlockEntity furnace) {
                    source = furnace;
                    furnace.setItem(debit.slot(), debit.replacement(), true);
                } else input.setItem(debit.slot(), debit.replacement(), true);
            }
            if (source != null) returnFuelBucket(batch.level(), source, input, slots.getFirst().slot());
            input.setChanged();
            output.setChanged();
            if (source != null) source.setChanged();
        }
    }

    /// 筛洗已扣完一组圆石。只有装了空桶回路，才把顶炉退桶放到刚腾出的石料槽。
    private static void returnFuelBucket(ServerLevel level, FurnaceBlockEntity furnace, BarrelBlockEntity stones,
                                         int freedSlot) {
        int fuel = AbstractFurnaceMenu.FUEL_SLOT;
        var bucket = furnace.getItem(fuel);
        if (bucket.getCount() != 1 || !ItemStack.isSameItemSameComponents(bucket, Items.BUCKET.getDefaultInstance())
                || !FurnaceFuelPort.canTakeBelow(furnace, fuel, bucket)) return;
        var logs = furnace.getItem(AbstractFurnaceMenu.INGREDIENT_SLOT);
        if (!logs.isEmpty() && (!logs.is(ItemTags.LOGS_THAT_BURN) || !logs.getComponentsPatch().isEmpty())) return;
        if (!stones.getItem(freedSlot).isEmpty() || !stones.canPlaceItem(freedSlot, bucket)) return;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos port = stones.getBlockPos().relative(side);
            if (!TransportBlockEntity.available(level, port)
                    || !MeteredFeederBlock.drawsEmptyBuckets(level.getBlockState(port), side)) continue;
            stones.setItem(freedSlot, furnace.removeItemNoUpdate(fuel), true);
            return;
        }
    }

    private static Screening screen(ServerLevel level, BlockPos pos, Item ore) {
        var inlet = pos.above();
        var top = MechanicalPressBlock.inventory(level, inlet);
        if (!nativeBarrel(level, inlet, top)) return new Screening("sift_top");
        var batch = new Batch(level);
        /// 同一遍选料。即使先遇到木炭，扣料序列仍从圆石开始，便于退桶复用首槽。
        var stone = Items.COBBLESTONE.getDefaultInstance();
        var fuelSample = Items.CHARCOAL.getDefaultInstance();
        int needed = STONE_PER_SIFT;
        SlotChange charcoal = null;
        for (int slot = 0; slot < top.getContainerSize(); slot++) {
            var stack = top.getItem(slot);
            if (stack.isEmpty()) continue;
            if (needed > 0 && ItemStack.isSameItemSameComponents(stack, stone)) {
                int take = Math.min(needed, stack.getCount());
                batch.changes().add(new SlotChange(top, slot, stack.copyWithCount(stack.getCount() - take)));
                needed -= take;
            } else if (charcoal == null && ItemStack.isSameItemSameComponents(stack, fuelSample)) {
                charcoal = new SlotChange(top, slot, stack.copyWithCount(stack.getCount() - 1));
            }
            if (needed == 0 && charcoal != null) break;
        }
        if (needed > 0) return new Screening("sift_stone");
        if (charcoal != null) batch.changes().add(charcoal);
        else if (level.getBlockState(inlet).getValue(BarrelBlock.FACING) != Direction.UP)
            return new Screening("sift_charcoal");
        var outlet = pos.below();
        var bottom = MechanicalPressBlock.inventory(level, outlet);
        if (!nativeBarrel(level, outlet, bottom) || top == bottom) return new Screening("unpack_bottom");
        if (!batch.reserve(bottom, ore, 1)) return new Screening("sift_full");
        if (charcoal != null) return new Screening("sift_running", batch);

        /// 桶口朝上时，贴在桶口的熔炉可直供成品木炭，圆石堆满也不用先腾槽。
        var fuel = FurnaceFuelPort.reserve(FurnaceFuelPort.above(level, inlet));
        if (fuel == null || !fuel.box().getItem(fuel.slot()).is(Items.CHARCOAL)) return new Screening("sift_charcoal");
        if (!ComparatorOutput.canNotify(level, inlet.above())) return new Screening("unavailable");
        var slots = batch.changes();
        slots.add(slots.size() - 1, fuel);
        return new Screening("sift_furnace", batch);
    }

    private static void sift(ServerLevel level, BlockPos pos, BlockState state, Item ore) {
        var planned = screen(level, pos, ore);
        if (planned.batch == null) return;
        var next = advance(state);
        if (!level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE) || next.getValue(SECONDS) != 0) return;
        if (PowerCableBlock.loaded(level, pos) != next || pauseReason(level, pos) != null) return;
        screen(level, pos, ore).deliverIfUnchanged(planned);
    }

    private static @Nullable Sift control(ItemStack stack) {
        if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty()) return null;
        if (stack.is(Items.IRON_NUGGET)) return Sift.IRON;
        if (stack.is(Items.COPPER_NUGGET)) return Sift.COPPER;
        return stack.is(ContentRegistry.ARCANE_CHIP.get()) ? Sift.NONE : null;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.getItem() instanceof BlockItem) return InteractionResult.PASS;
        var sample = control(stack);
        if (hand != InteractionHand.MAIN_HAND || player.isSecondaryUseActive() || sample == null)
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (!player.mayBuild() || player.isSpectator() || !player.isWithinBlockInteractionRange(pos, 0.0)
                || !level.mayInteract(player, pos)) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (player.level() != server || !PowerCableBlock.activePosition(server, pos)
                    || player.isSecondaryUseActive() || control(player.getMainHandItem()) != sample)
                return InteractionResult.FAIL;
            BlockState current = PowerCableBlock.loaded(server, pos);
            if (current == null || !current.is(this)) return InteractionResult.FAIL;
            var mode = current.getValue(SIFT) == sample ? Sift.NONE : sample;
            boolean unpack = sample == Sift.NONE && !current.getValue(UNPACK);
            var next = current.setValue(SIFT, mode).setValue(UNPACK, unpack)
                    .setValue(SECONDS, mode == Sift.NONE ? 0 : STEPS);
            if (!server.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return InteractionResult.FAIL;
            if (sample == Sift.NONE)
                player.sendOverlayMessage(Component.translatable(STATUS + (unpack ? "unpack_on" : "unpack_off")));
            else if (mode == Sift.NONE) player.sendOverlayMessage(Component.translatable(STATUS + "sift_off"));
            else player.sendOverlayMessage(Component.translatable(STATUS + "sift_on",
                    mode.ore().getDefaultInstance().getHoverName()));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server) player.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        String phase = pauseReason(level, pos);
        var sift = state.getValue(SIFT);
        if (sift != Sift.NONE) {
            if (phase == null) phase = screen(level, pos, sift.ore()).phase;
            int elapsed = state.getValue(SECONDS) % STEPS * WashSchedule.SIFT_SECONDS;
            var line = Component.translatable(STATUS + "sift_status", sift.ore().getDefaultInstance().getHoverName(),
                    elapsed, Component.translatable(STATUS + phase));
            if ("paused".equals(phase)) StockSensorBlock.appendDirectSignal(level, pos, Direction.DOWN, line);
            return line;
        }
        if (state.getValue(UNPACK)) {
            Component reason = phase == null ? plan(level, pos).description() : Component.translatable(STATUS + phase);
            var line = Component.translatable(STATUS + "unpack_status", state.getValue(SECONDS), reason);
            if ("paused".equals(phase)) StockSensorBlock.appendDirectSignal(level, pos, Direction.DOWN, line);
            return line;
        }
        var nugget = product(state).getDefaultInstance();
        if (phase == null) {
            var outlet = pos.below();
            var box = MechanicalPressBlock.inventory(level, outlet);
            if (box == null) {
                var target = level.getBlockState(outlet);
                phase = target.is(Blocks.CHEST) || WorksCrateBlock.accepts(target) ? "unavailable" : "output";
            } else {
                var output = MechanicalPressBlock.findOutput(box, nugget);
                if (output == null) phase = "full";
                else phase = waitingForChest(level, outlet, state, output) ? "unavailable" : "running";
            }
        }
        var line = Component.translatable(STATUS + "status", nugget.getHoverName(), state.getValue(SECONDS),
                Component.translatable(STATUS + phase));
        if (phase.equals("paused")) StockSensorBlock.appendDirectSignal(level, pos, Direction.DOWN, line);
        return line;
    }
}
