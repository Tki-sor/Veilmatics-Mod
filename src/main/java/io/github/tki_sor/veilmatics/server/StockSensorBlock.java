package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.util.TriState;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.ExperimentalRedstoneUtils;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jspecify.annotations.Nullable;

/// 正面读货，装芯片后也可以读整座仓库、露天堆场。背面输出上一次采样的开关。
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class StockSensorBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    public static final BooleanProperty SMART = BooleanProperty.create("smart");
    private static final EnumProperty<Material> MATERIAL = EnumProperty.create("material", Material.class);
    private static final EnumProperty<Threshold> THRESHOLD = EnumProperty.create("threshold", Threshold.class);
    private static final int INTERVAL = 20;
    private static final int NO_BARREL = -1;
    private static final int UNLOADED = -2;
    private static final int UNREADABLE_BARREL = -3;
    private static final String STATUS = "status.veilmatics.stock_sensor.";

    private enum Material implements StringRepresentable {
        RAW_IRON, RAW_COPPER, ETCHED_CRYSTAL, IRON_INGOT, COPPER_INGOT, IRON_NUGGET, COPPER_NUGGET,
        CHARCOAL, AMETHYST_SHARD, IRON_PLATE, BUCKET, WATER_BUCKET, MOON_CELL, CHARGED_MOON_CELL,
        STEEL_PLATE, MOON_STEEL, POWER_CABLE, SHAFT, MOON_DRIVE, RAW_IRON_BLOCK, RAW_COPPER_BLOCK, BELT, COAL,
        RESONANT_FLUX, COBBLESTONE, ARCANE_CHIP, LAVA_BUCKET, FLUID_PIPE, STEAM_DUCT, SIGNAL_WIRE,
        GRAVEL, SAND, DIRT, CRUSHED_IRON, CRUSHED_COPPER, CALCITE;

        Item item() {
            return switch (this) {
                case RAW_IRON -> Items.RAW_IRON;
                case RAW_COPPER -> Items.RAW_COPPER;
                case ETCHED_CRYSTAL -> ContentRegistry.ETCHED_CRYSTAL.get();
                case IRON_INGOT -> Items.IRON_INGOT;
                case COPPER_INGOT -> Items.COPPER_INGOT;
                case IRON_NUGGET -> Items.IRON_NUGGET;
                case COPPER_NUGGET -> Items.COPPER_NUGGET;
                case CHARCOAL -> Items.CHARCOAL;
                case AMETHYST_SHARD -> Items.AMETHYST_SHARD;
                case IRON_PLATE -> ContentRegistry.IRON_PLATE.get();
                case BUCKET -> Items.BUCKET;
                case WATER_BUCKET -> Items.WATER_BUCKET;
                case MOON_CELL -> ContentRegistry.MOON_CELL.get();
                case CHARGED_MOON_CELL -> ContentRegistry.CHARGED_MOON_CELL.get();
                case STEEL_PLATE -> ContentRegistry.STEEL_PLATE.get();
                case MOON_STEEL -> ContentRegistry.MOON_STEEL.get();
                case POWER_CABLE -> ContentRegistry.POWER_CABLE_ITEM.get();
                case SHAFT -> ContentRegistry.SHAFT_ITEM.get();
                case MOON_DRIVE -> ContentRegistry.MOON_DRIVE.get();
                case RAW_IRON_BLOCK -> Blocks.RAW_IRON_BLOCK.asItem();
                case RAW_COPPER_BLOCK -> Blocks.RAW_COPPER_BLOCK.asItem();
                case BELT -> ContentRegistry.BELT_ITEM.get();
                case COAL -> Items.COAL;
                case RESONANT_FLUX -> ContentRegistry.RESONANT_FLUX.get();
                case COBBLESTONE -> Blocks.COBBLESTONE.asItem();
                case ARCANE_CHIP -> ContentRegistry.ARCANE_CHIP.get();
                case LAVA_BUCKET -> Items.LAVA_BUCKET;
                case FLUID_PIPE -> ContentRegistry.FLUID_PIPE_ITEM.get();
                case STEAM_DUCT -> ContentRegistry.STEAM_DUCT_ITEM.get();
                case SIGNAL_WIRE -> ContentRegistry.SIGNAL_WIRE.get();
                case GRAVEL -> Items.GRAVEL;
                case SAND -> Items.SAND;
                case DIRT -> Items.DIRT;
                case CRUSHED_IRON -> ContentRegistry.CRUSHED_IRON.get();
                case CRUSHED_COPPER -> ContentRegistry.CRUSHED_COPPER.get();
                case CALCITE -> Items.CALCITE;
            };
        }

        /// 主手仍可放方块、安装芯片或倒熔岩，这些样品只从副手选。
        static @Nullable Material fromSample(ItemStack stack) {
            if (stack.isEmpty() || stack.getItem() instanceof BlockItem || !stack.getComponentsPatch().isEmpty()
                    || stack.is(ARCANE_CHIP.item()) || stack.is(Items.LAVA_BUCKET))
                return null;
            for (Material material : values()) {
                if (stack.is(material.item())) return material;
            }
            return null;
        }

        static @Nullable Material selected(BlockState state, ItemStack main, Player player) {
            if (player.isSecondaryUseActive()) return fromSample(main);
            if (!main.isEmpty() || !state.getValue(SMART)) return null;
            ItemStack sample = player.getOffhandItem();
            if (sample.isEmpty() || !sample.getComponentsPatch().isEmpty()) return null;
            // A block sample belongs in the off hand so configuring the sensor
            // never places a piece of the blueprint over its stockroom.
            for (Material material : values()) {
                Item item = material.item();
                if ((item instanceof BlockItem || material == ARCANE_CHIP || material == LAVA_BUCKET)
                        && sample.is(item)) return material;
            }
            return null;
        }

        boolean basic() { return this == RAW_IRON || this == RAW_COPPER || this == ETCHED_CRYSTAL; }
        boolean filledBucket() { return this == WATER_BUCKET || this == LAVA_BUCKET; }

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    private enum Threshold implements StringRepresentable {
        SIXTEEN(16), THIRTY_TWO(32), SIXTY_FOUR(64), BUFFER(64), ONE(1);

        final int count;

        Threshold(int count) { this.count = count; }

        boolean basic() { return this != BUFFER && this != ONE; }

        @Override
        public String getSerializedName() { return this == BUFFER ? "buffer" : Integer.toString(count); }
    }

    public StockSensorBlock(BlockBehaviour.Properties properties) {
        super(properties.isRedstoneConductor((state, level, pos) -> false));
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(POWERED, false).setValue(SMART, false)
                .setValue(MATERIAL, Material.RAW_IRON).setValue(THRESHOLD, Threshold.SIXTEEN));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, POWERED, SMART, MATERIAL, THRESHOLD);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        Direction front = face.getAxis().isHorizontal() && !context.replacingClickedOnBlock()
                ? face.getOpposite() : context.getHorizontalDirection();
        return defaultBlockState().setValue(FACING, front);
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
        sample(level, pos, state, state, null);
        level.scheduleTick(pos, this, INTERVAL);
    }

    private record Reading(int amount, boolean paired) {
        static final Reading MISSING = new Reading(NO_BARREL, false);
        static final Reading WAITING = new Reading(UNLOADED, false);
        static final Reading UNREADABLE = new Reading(UNREADABLE_BARREL, false);
    }

    private static Reading count(ServerLevel level, BlockPos input, Direction face, boolean smart, ItemStack sample, int enough) {
        if (!TransportBlockEntity.available(level, input)) return Reading.WAITING;
        var state = level.getBlockState(input);
        if(smart && state.getBlock() instanceof WarehouseBlock){
            var stock=WarehouseDispatch.measure(level,input,face,sample.getItem());
            if(!stock.available())return Reading.WAITING;
            // An attached warehouse is a group, including for the 32-bucket setting.
            return stock.formed()?new Reading(stock.amount(),true):Reading.MISSING;
        }
        if (smart && BulkStockReadings.pickup(state)) {
            var stock = BulkStockReadings.measure(level, input, face, sample.getItem(), enough != Integer.MAX_VALUE);
            if (!stock.available()) return Reading.WAITING;
            return stock.formed() ? new Reading(stock.amount(), false) : Reading.MISSING;
        }
        boolean paired = smart && TransportBlockEntity.paired(state);
        if (!paired && !WorksCrateBlock.dock(state)) return Reading.MISSING;
        Container box = MechanicalPressBlock.inventoryAtActivePort(level, input, state);
        if (paired && !(box instanceof CompoundContainer)) return Reading.WAITING;
        /// 眼前的木桶可能刚换过，不能沿用旧桶的通电信号。
        if (box == null) return Reading.UNREADABLE;
        int count = 0;
        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            ItemStack stack = box.getItem(slot);
            if (!ItemStack.isSameItemSameComponents(stack, sample)) continue;
            count += stack.getCount();
            if (count >= enough) break;
        }
        return new Reading(count, paired);
    }

    private void sample(ServerLevel level, BlockPos pos, BlockState old, BlockState config, @Nullable Player player) {
        if (!config.getValue(SMART)) {
            if (!config.getValue(MATERIAL).basic()) config = config.setValue(MATERIAL, Material.RAW_IRON);
            if (!config.getValue(THRESHOLD).basic()) config = config.setValue(THRESHOLD, Threshold.SIXTEEN);
        } else if (config.getValue(MATERIAL).filledBucket()
                && config.getValue(THRESHOLD).count > Threshold.THIRTY_TWO.count) {
            config = config.setValue(THRESHOLD, Threshold.ONE);
        }
        Direction front = config.getValue(FACING);
        ItemStack sample = config.getValue(MATERIAL).item().getDefaultInstance();
        Threshold threshold = config.getValue(THRESHOLD);
        /// 库存未就绪不等于空仓。换了读数配置，旧信号就不再代表这次采样。
        boolean wasPowered = config == old && old.getValue(POWERED);
        int trigger = wasPowered && threshold == Threshold.BUFFER ? Threshold.SIXTEEN.count : threshold.count;
        var reading = count(level, pos.relative(front), front.getOpposite(), config.getValue(SMART), sample,
                player == null ? trigger : Integer.MAX_VALUE);
        int amount = reading.amount;
        if (config.getValue(MATERIAL).filledBucket()) {
            /// 不用尚未加载的半箱决定是否切换 32 桶档。
            if (amount == UNLOADED && old.getValue(MATERIAL) == config.getValue(MATERIAL)
                    && (threshold == Threshold.THIRTY_TWO || old.getValue(THRESHOLD) == Threshold.THIRTY_TWO)) {
                if (player != null) player.sendOverlayMessage(reportAt(level, pos.relative(front), old, sample, amount));
                return;
            }
            if (threshold == Threshold.THIRTY_TWO && !reading.paired && (amount >= 0 || config != old)) {
                config = config.setValue(THRESHOLD, Threshold.ONE);
                trigger = Threshold.ONE.count;
            }
        }
        boolean powered = amount == UNLOADED ? wasPowered : amount >= trigger;
        BlockState next = config.setValue(POWERED, powered);
        if (next != old) {
            if (!level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return;
            if (powered != old.getValue(POWERED)) notifyOutput(level, pos, front);
        }
        if (player != null) player.sendOverlayMessage(reportAt(level, pos.relative(front), next, sample, amount));
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        ItemStack sample = state.getValue(MATERIAL).item().getDefaultInstance();
        var front=state.getValue(FACING);
        var at=pos.relative(front);
        var reading = count(level, at, front.getOpposite(), state.getValue(SMART), sample, Integer.MAX_VALUE);
        return reportAt(level, at, state, sample, reading.amount);
    }

    /// 仅在查看暂停的工位时标出一个直连信号。读取探头的设定，不查后面的库存。
    static void appendDirectSignal(ServerLevel level, BlockPos machine, Direction front, MutableComponent line) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos pos = machine.relative(side);
            if (!PowerCableBlock.activePosition(level, pos)) continue;
            var state = PowerCableBlock.loaded(level, pos);
            if (state == null || !(state.getBlock() instanceof StockSensorBlock sensor)
                    || sensor.getSignal(state, level, pos, side) == 0) continue;
            String port = front.getAxis() == Direction.Axis.Y ? side.getSerializedName()
                    : side == front ? "front" : side == front.getOpposite() ? "back"
                    : side == front.getClockWise() ? "right" : "left";
            var item = state.getValue(MATERIAL).item().getDefaultInstance().getHoverName();
            Threshold threshold = state.getValue(THRESHOLD);
            Object limit = threshold == Threshold.BUFFER ? Component.translatable(STATUS + "buffer") : threshold.count;
            line.append(" · ").append(Component.translatable(STATUS + "direct",
                    Component.translatable(STATUS + "side." + port), item, limit));
            return;
        }
    }

    private static Component reportAt(ServerLevel level, BlockPos input, BlockState state, ItemStack sample, int amount) {
        var result = report(state, sample, amount);
        if (!state.getValue(SMART)) return result;
        var pickup = PowerCableBlock.loaded(level, input);
        if (BulkStockReadings.pickup(pickup)) {
            if (amount == UNLOADED) return Component.translatable(STATUS + "bulk_waiting");
            if (amount == NO_BARREL) return Component.translatable(STATUS + "bulk_open");
            return Component.translatable(STATUS + "bulk_yard", result);
        }
        return amount >= 0 && pickup != null && pickup.getBlock() instanceof WarehouseBlock
                ? Component.translatable(STATUS + "warehouse", result) : result;
    }

    private static Component report(BlockState state, ItemStack sample, int amount) {
        Threshold threshold = state.getValue(THRESHOLD);
        Component name = sample.getHoverName();
        Object limit = threshold.count;
        if (threshold == Threshold.BUFFER) limit = Component.translatable(STATUS + "buffer");
        if (state.getValue(MATERIAL).filledBucket())
            limit = Component.translatable(STATUS + "water_limit", threshold.count);
        Component report = switch (amount) {
            case UNLOADED, UNREADABLE_BARREL -> Component.translatable(STATUS + "unloaded", name, limit);
            case NO_BARREL -> Component.translatable(STATUS + "outlet", name, limit);
            default -> Component.translatable(STATUS + "reading", name, amount, limit,
                    Component.translatable(STATUS + (state.getValue(POWERED) ? "on" : "off")));
        };
        return state.getValue(SMART) ? Component.translatable(STATUS + "smart", report) : report;
    }

    private static boolean removeGesture(Player player) {
        var tool = player.getOffhandItem();
        return player.isSecondaryUseActive() && player.getMainHandItem().isEmpty()
                && tool.is(Items.SHEARS) && tool.getComponentsPatch().isEmpty();
    }

    /// 潜行持物会跳过方块交互。这里只放行取样和卸件手势，实际操作由探头完成。
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void allowSample(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (event.getHand() != InteractionHand.MAIN_HAND || !player.isSecondaryUseActive()
                || !event.getUseBlock().isDefault() || event.getUseItem().isFalse()
                || !player.mayBuild() || player.isSpectator()
                || !player.isWithinBlockInteractionRange(event.getPos(), 0.0)) return;
        boolean empty = event.getItemStack().isEmpty();
        if (empty && !removeGesture(player)) return;
        BlockState target = PowerCableBlock.loaded(event.getLevel(), event.getPos());
        if (target != null && target.getBlock() instanceof StockSensorBlock
                && (empty ? target.getValue(SMART) : Material.fromSample(event.getItemStack()) != null))
            event.setUseBlock(TriState.TRUE);
    }

    private static boolean detached(ServerLevel level, BlockPos input) {
        return TransportBlockEntity.available(level, input) && level.getBlockState(input).isAir();
    }

    private static boolean mayConfigure(Level level, BlockPos pos, Player player) {
        return player.mayBuild() && !player.isSpectator() && player.isWithinBlockInteractionRange(pos, 0.0)
                && level.mayInteract(player, pos);
    }

    private InteractionResult removeChip(ServerLevel level, BlockPos pos, BlockState state, Player player) {
        if (!player.isAlive() || !removeGesture(player)) return InteractionResult.FAIL;
        var input = pos.relative(state.getValue(FACING));
        if (state.getValue(POWERED) || !detached(level, input)) {
            player.sendOverlayMessage(Component.translatable(STATUS + "remove_busy"));
            return InteractionResult.SUCCESS;
        }
        int slot = player.getInventory().getSelectedSlot();
        var tool = player.getOffhandItem();
        boolean creative = player.hasInfiniteMaterials();
        var normal = defaultBlockState().setValue(FACING, state.getValue(FACING));
        int flags = UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE;
        if (!level.setBlock(pos, normal, flags)) return InteractionResult.FAIL;
        boolean ready = player.level() == level && player.isAlive() && mayConfigure(level, pos, player)
                && PowerCableBlock.activePosition(level, pos)
                && player.getInventory().getSelectedSlot() == slot && player.getOffhandItem() == tool
                && removeGesture(player) && creative == player.hasInfiniteMaterials() && detached(level, input);
        if (PowerCableBlock.loaded(level, pos) != normal) return InteractionResult.FAIL;
        if (!ready) {
            level.setBlock(pos, state, flags);
            return InteractionResult.FAIL;
        }
        if (!creative) player.setItemInHand(InteractionHand.MAIN_HAND, ContentRegistry.ARCANE_CHIP.get().getDefaultInstance());
        player.sendOverlayMessage(Component.translatable(STATUS + (creative ? "removed_creative" : "removed")));
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        boolean removing = stack.isEmpty() && removeGesture(player);
        if (removing && !state.getValue(SMART)) return InteractionResult.PASS;
        boolean chip = stack.is(ContentRegistry.ARCANE_CHIP.get()) && stack.getComponentsPatch().isEmpty();
        Material selected = Material.selected(state, stack, player);
        if (!chip && selected == null && !stack.isEmpty()) return InteractionResult.PASS;
        if (!mayConfigure(level, pos, player)) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (player.level() != server || !PowerCableBlock.activePosition(server, pos)) return InteractionResult.FAIL;
            BlockState current = PowerCableBlock.loaded(server, pos);
            if (current == null || !current.is(this)) return InteractionResult.FAIL;
            if (removing) return current == state ? removeChip(server, pos, current, player) : InteractionResult.FAIL;
            ItemStack held = player.getMainHandItem();
            if (chip) {
                if (!held.is(ContentRegistry.ARCANE_CHIP.get()) || !held.getComponentsPatch().isEmpty())
                    return InteractionResult.FAIL;
                if (current.getValue(SMART)) {
                    player.sendOverlayMessage(Component.translatable(STATUS + "already"));
                    return InteractionResult.SUCCESS;
                }
                if (!server.setBlock(pos, current.setValue(SMART, true), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) {
                    return InteractionResult.FAIL;
                }
                held.consume(1, player);
                FrontierOrders.sensorUpgraded(server, player);
                player.sendOverlayMessage(Component.translatable(STATUS + "installed"));
                return InteractionResult.SUCCESS;
            }
            if (selected == null && !held.isEmpty()) return InteractionResult.FAIL;
            if (Material.selected(current, held, player) != selected) return InteractionResult.FAIL;
            if (selected == Material.LAVA_BUCKET && (!hit.getBlockPos().equals(pos)
                    || current.getValue(FACING) != state.getValue(FACING))) return InteractionResult.FAIL;
            if (selected != null && !selected.basic() && !current.getValue(SMART)) {
                player.sendOverlayMessage(Component.translatable(STATUS + "needs_chip"));
                return InteractionResult.SUCCESS;
            }
            BlockState config = selected != null ? current.setValue(MATERIAL, selected)
                    : player.isSecondaryUseActive() ? current.cycle(THRESHOLD) : current.cycle(MATERIAL);
            if (selected == null && !player.isSecondaryUseActive() && config.getValue(MATERIAL) == Material.LAVA_BUCKET)
                config = config.cycle(MATERIAL);
            sample(server, pos, current, config, player);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected boolean isSignalSource(BlockState state) { return true; }

    @Override
    protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                  @Nullable Direction direction) {
        return direction == state.getValue(FACING);
    }

    @Override
    protected int ownSignal(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(POWERED) ? 15 : 0;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return direction == state.getValue(FACING) ? ownSignal(state, level, pos) : 0;
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return getSignal(state, level, pos, direction);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (state.getValue(POWERED)) notifyOutput(level, pos, state.getValue(FACING));
    }

    private void notifyOutput(ServerLevel level, BlockPos pos, Direction front) {
        Direction back = front.getOpposite();
        BlockPos output = pos.relative(back);
        if (!level.isLoaded(output)) return;
        var orientation = ExperimentalRedstoneUtils.initialOrientation(level, back, null);
        level.neighborChanged(output, this, orientation);
        if (level.isAreaLoaded(output, 1)) level.updateNeighborsAtExceptFromFacing(output, this, front, orientation);
        var loom = Conduits.get(level, output);
        if (loom != null && loom.hasSignal()) SignalLanes.settle(level);
    }

    static BlockState blueprint(BlockState live) {
        return ModuleRule.keep(live, FACING, SMART, MATERIAL, THRESHOLD);
    }
}
