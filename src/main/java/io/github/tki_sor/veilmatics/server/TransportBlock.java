package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.Drive;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import java.util.Map;
import net.minecraft.util.TriState;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jspecify.annotations.Nullable;

/// 传送带沿箭头输出，滑道向下，机械提升机向上。
public class TransportBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final BooleanProperty OCCUPIED = BooleanProperty.create("occupied");
    public static final BooleanProperty UNDER = BooleanProperty.create("underdeck");
    public static final BooleanProperty UPGRADED = BooleanProperty.create("upgraded");
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape PIPE = Block.box(2, 0, 2, 14, 16, 14);
    private static final VoxelShape TRACK = Block.box(0, 0, 0, 16, 8, 16);
    public enum Slope implements StringRepresentable {
        FLAT, UP, DOWN;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final EnumProperty<Slope> SLOPE = EnumProperty.create("slope", Slope.class);
    private static final Map<Direction, VoxelShape> RAMPS = ramps();

    private static Map<Direction, VoxelShape> ramps() {
        VoxelShape north = Shapes.empty();
        for (int z = 0; z < 16; z += 2) {
            north = Shapes.or(north, Block.box(0, 14 - z, z, 16, 24 - z, z + 2));
        }
        return Shapes.rotateHorizontal(north);
    }

    // 将支撑面展开到 X/Z 平面，主轴选方向，顺时针一侧上坡，逆时针一侧下坡。
    public static Vec3 placementOffset(Direction clickedFace, Direction facing, Slope slope) {
        double side = switch (slope) {
            case FLAT -> 0;
            case UP -> 0.1875;
            case DOWN -> -0.1875;
        };
        double x = facing.getStepX() * 0.375 - facing.getStepZ() * side;
        double z = facing.getStepZ() * 0.375 + facing.getStepX() * side;
        return switch (clickedFace.getAxis()) {
            case X -> new Vec3(0, x / 2, z);
            case Y -> new Vec3(x, 0, z);
            case Z -> new Vec3(x, z / 2, 0);
        };
    }

    public static final int INTERVAL = BeltTransfer.STANDARD_TICKS;

    static int interval(BlockState state) {
        if (state.getBlock() instanceof Lift) return Lift.TRAVEL_TICKS;
        return BeltTransfer.stepTicks(state.getValueOrElse(UPGRADED, false));
    }

    public static Direction output(BlockState state) {
        return state.getBlock() instanceof Lift ? Direction.UP : state.getValueOrElse(FACING, Direction.DOWN);
    }

    public TransportBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(OCCUPIED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(OCCUPIED);
    }

    @Override
    protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                  @Nullable Direction direction) {
        if (this instanceof Splitter || this instanceof PairingDrumBlock || state.is(ContentRegistry.CHUTE.get()))
            return direction != null;
        return super.shouldRedstoneWireConnectTo(state, level, pos, direction);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return state.getValue(OCCUPIED) ? 15 : 0;
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (state.getValue(OCCUPIED)) ComparatorOutput.updateTransport(level, pos, this);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Slope slope = state.getOptionalValue(SLOPE).orElse(Slope.FLAT);
        if (slope != Slope.FLAT) {
            Direction facing = state.getValue(FACING);
            return RAMPS.get(slope == Slope.UP ? facing : facing.getOpposite());
        }
        if (state.getValueOrElse(UNDER, false))
            return level.getBlockEntity(pos) instanceof TransportBlockEntity belt
                    ? belt.underDeckShape() : BeltLoom.BRIDGE;
        if(state.hasProperty(FACING)){
            var h=level.getBlockState(pos.above());
            if(h.getBlock() instanceof RollStandBlock && h.getValue(RollStandBlock.FITTED)){
                var f=h.getValue(RollStandBlock.FACING);
                return Shapes.or(MillToolingShapes.PASS_DECK.get(f),RollCastingShapes.get(12,f,h.getValue(RollStandBlock.LIFTED),h.getValue(RollStandBlock.DRIVE_LEFT),h.getValue(RollStandBlock.FINISH)));
            }
        }
        return state.hasProperty(FACING) ? TRACK : PIPE;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        if (level.getBlockState(pos.below()).getValueOrElse(SLOPE, Slope.FLAT) != Slope.FLAT) {
            return null;
        }
        if (this instanceof Lift && level.getBlockState(pos.above()).getValueOrElse(UNDER, false)) return null;
        BlockState state = previewPlacement(context);
        if (state.getValueOrElse(SLOPE, Slope.FLAT) != Slope.FLAT && !level.isEmptyBlock(pos.above())) {
            return null;
        }
        return state;
    }

    public BlockState previewPlacement(BlockPlaceContext context) {
        return defaultBlockState();
    }

    @Override
    public TransportBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TransportBlockEntity(pos, state);
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level, pos) instanceof TransportBlockEntity node))
            return Component.translatable("status.veilmatics.power_probe.unloaded");
        if (this instanceof Splitter) return Splitter.probe(node, level);
        if (this instanceof Lift) return Lift.status(level, pos, node, null);
        return node.readOutlet(level, output(state));
    }

    private static boolean takingCargo(Player player) {
        return player.isSecondaryUseActive() && player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty();
    }

    private static boolean serviceShears(Player player) {
        var tool = player.getOffhandItem();
        return player.getMainHandItem().isEmpty() && tool.is(Items.SHEARS) && tool.getComponentsPatch().isEmpty();
    }

    static boolean canUseTransport(Level level, BlockPos pos, Player player, boolean writing) {
        if (player.level() != level || player.isSpectator() || (writing && !player.mayBuild())
                || !player.isWithinBlockInteractionRange(pos, 0.0)) return false;
        if (level instanceof ServerLevel server) {
            if (!TransportBlockEntity.available(server, pos)) return false;
        } else if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)) return false;
        return level.mayInteract(player, pos);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        if (!state.is(ContentRegistry.CHUTE.get()) || hand != InteractionHand.MAIN_HAND || !stack.isEmpty()
                || !player.isSecondaryUseActive() || !TransportBlockEntity.chuteSample(player.getOffhandItem()))
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        if (!player.getMainHandItem().isEmpty() || !canUseTransport(level, pos, player, true))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!(TransportBlockEntity.present(server, pos) instanceof TransportBlockEntity node)
                    || node.getBlockState() != state) return InteractionResult.FAIL;
            player.sendOverlayMessage(node.toggleChuteFilter(server, player.getOffhandItem()));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                Player player, BlockHitResult hit) {
        if (!takingCargo(player) || !(this instanceof Lift || this instanceof LandingHeadBlock || state.is(ContentRegistry.BELT.get())
                || state.is(ContentRegistry.CHUTE.get()))) return super.useWithoutItem(state, level, pos, player, hit);
        if (level instanceof ServerLevel server) {
            if (!canUseTransport(server, pos, player, true)) return InteractionResult.FAIL;
            if (!(TransportBlockEntity.present(server, pos) instanceof TransportBlockEntity node)
                    || !node.getBlockState().is(this)) return InteractionResult.FAIL;
            node.takeWaitingItem(server, player);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && old.getBlock() != this) {
            server.scheduleTick(pos, this, interval(state));
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
                                   @Nullable Orientation orientation, boolean movedByPiston) {
        if (state.getValueOrElse(UNDER,false)) SignalLanes.wake(level,pos);
        if (level instanceof ServerLevel server && !state.getValue(OCCUPIED)
                && TransportBlockEntity.present(server, pos) instanceof TransportBlockEntity node) node.wakeInput();
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int period = interval(state);
        if (level.getBlockEntity(pos) instanceof TransportBlockEntity node) {
            level.scheduleTick(pos, this, node.nextDelay(level.getGameTime(), period));
            node.advance(level, output(state));
        } else level.scheduleTick(pos, this, period);
    }

    /** 只允许从现有坡带的高端侧面续建上层，仍由 BlockItem 完成碰撞检查与扣料。 */
    public static final class BeltItem extends BlockItem {
        public BeltItem(Block block, Properties properties) {
            super(block, properties);
        }

        @Override
        protected boolean placeBlock(BlockPlaceContext context, BlockState state) {
            if (context.getLevel().getBlockState(context.getClickedPos()).getBlock() instanceof ConduitBlock)
                return BeltLoom.cover(context, state);
            return super.placeBlock(context, state);
        }

        @Override
        protected @Nullable BlockState getPlacementState(BlockPlaceContext context) {
            var plan = BeltOrder.consume(context);
            if (plan == null) return BeltOrder.missing(context) ? null : super.getPlacementState(context);
            var approved = BeltOrder.approved(plan, context);
            return approved != null && canPlace(context, approved) ? approved : null;
        }

        @Override
        public BlockPlaceContext updatePlacementContext(BlockPlaceContext context) {
            Direction face = context.getClickedFace();
            BlockPos lower = context.getClickedPos();
            Vec3 hit = context.getClickLocation();
            if (face.getAxis() == Direction.Axis.Y || context.replacingClickedOnBlock() || hit.y <= lower.getY() + 1) {
                return context;
            }
            Level level = context.getLevel();
            BlockPos support = lower.relative(face.getOpposite());
            BlockState state = level.getBlockState(support);
            Slope slope = state.getOptionalValue(SLOPE).orElse(Slope.FLAT);
            if (slope == Slope.FLAT) {
                return context;
            }
            Direction facing = state.getValue(FACING);
            Direction high = slope == Slope.UP ? facing : facing.getOpposite();
            Vec3 delta = hit.subtract(Vec3.atCenterOf(support));
            BlockPos target = lower.above();
            var player = context.getPlayer();
            if (high != face || Math.abs(delta.x * face.getStepX() + delta.z * face.getStepZ() - 0.5) > 0.001
                    || Math.max(Math.abs(delta.x), Math.abs(delta.z)) > 0.501 || delta.y > 1
                    || !level.isEmptyBlock(lower) || !level.isEmptyBlock(support.above()) || !level.isInWorldBounds(target)
                    || !level.getWorldBorder().isWithinBounds(target) || !level.isLoaded(target)
                    || player == null || !player.isWithinBlockInteractionRange(target, 0.0)
                    || !level.mayInteract(player, target) || !player.mayUseItemAt(target, face, context.getItemInHand())
                    || (level instanceof ServerLevel server && player instanceof net.minecraft.server.level.ServerPlayer sp
                        && server.getServer().isUnderSpawnProtection(server, target, sp))) {
                return null;
            }
            // 方块射线只遍历经过的格子，高端伸出了支撑格，额外检查实际坡面。
            Vec3 eye = player.getEyePosition();
            if (eye.distanceTo(hit) > player.blockInteractionRange()) {
                return null;
            }
            Vec3 end = hit.add(hit.subtract(eye).scale(0.001));
            var ray = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
            var edge = state.getShape(level, support, CollisionContext.of(player)).clip(eye, end, support);
            if ((ray.getType() != HitResult.Type.MISS && !ray.getBlockPos().equals(support))
                    || edge == null || edge.isInside() || edge.getDirection() != face
                    || edge.getLocation().distanceTo(hit) > 0.001) {
                return null;
            }
            BlockPlaceContext raised = new BlockPlaceContext(player, context.getHand(), context.getItemInHand(),
                    new BlockHitResult(hit, face, target, false));
            return raised.replacingClickedOnBlock() ? raised : null;
        }
    }

    public static final class Belt extends Horizontal {
        @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction pin) {
            return state.getValue(UNDER) ? SignalLanes.toRepeater(level, pos, pin) : 0;
        }

        public Belt(Properties properties) {
            super(properties.dynamicShape());
            registerDefaultState(defaultBlockState().setValue(SLOPE, Slope.FLAT)
                    .setValue(UPGRADED, false).setValue(UNDER, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(SLOPE, UPGRADED, UNDER);
        }

        @Override
        public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player,
                                            ItemStack tool, boolean harvest, net.minecraft.world.level.material.FluidState fluid) {
            if (!state.getValue(UNDER)) return super.onDestroyedByPlayer(state, level, pos, player, tool, harvest, fluid);
            if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer actor))
                return false;
            // Construction camera hits are resolved by LoomDraft; vanilla digging
            // there means the belt. The player's first-person ray is unrelated.
            int id = WorkshopReach.bearing(player) == null ? Conduits.pick(server, pos, player) : 0;
            if (id == 0) return BeltLoom.uncover(server, pos);
            if (id > 0) Conduits.mine(actor, pos, id);
            // The belt itself wasn't mined. In particular, never run its loot table.
            server.sendBlockUpdated(pos, state, server.getBlockState(pos), UPDATE_ALL_IMMEDIATE);
            return false;
        }

        @Override public ItemStack getCloneItemStack(LevelReader level, BlockPos pos,
                                                      BlockState state, boolean data, Player player) {
            if (state.getValue(UNDER) && level instanceof Level world) {
                var pipe = Conduits.find(world, pos, Conduits.pick(world, pos, player));
                if (pipe != null) return pipe.kind().item().getDefaultInstance();
            }
            return super.getCloneItemStack(level, pos, state, data, player);
        }

        private static boolean removeGesture(Player player) {
            return player.isSecondaryUseActive() && serviceShears(player);
        }

        private static boolean removable(BlockState state) {
            return state.is(ContentRegistry.BELT.get()) && state.getValue(UPGRADED) && !state.getValue(OCCUPIED);
        }

        private static @Nullable TransportBlockEntity residentBelt(ServerLevel server, BlockPos pos, BlockState state) {
            if (PowerCableBlock.loaded(server, pos) != state
                    || !(TransportBlockEntity.present(server, pos) instanceof TransportBlockEntity node)
                    || node.getBlockState() != state) return null;
            return node;
        }

        private static @Nullable TransportBlockEntity settledBelt(ServerLevel server, BlockPos pos, BlockState state) {
            var node = residentBelt(server, pos, state);
            if (node == null) return null;
            if (!state.getValue(OCCUPIED)) return node.cargo().isEmpty() ? node : null;
            return node.waitingForOutput(server.getGameTime()) && node.cargo().getCount() == 1 ? node : null;
        }

        private boolean removeDrive(ServerLevel server, BlockPos pos, BlockState state, Player player) {
            var node = settledBelt(server, pos, state);
            if (node == null || !removable(state) || !removeGesture(player)) return false;
            int slot = player.getInventory().getSelectedSlot();
            var normal = state.setValue(UPGRADED, false);
            int flags = UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE;
            if (!server.setBlock(pos, normal, flags)) return false;

            var current = PowerCableBlock.loaded(server, pos);
            if (current == null || !current.is(this) || TransportBlockEntity.present(server, pos) != node
                    || node.getBlockState() != current) return false;
            if (current != normal || !node.cargo().isEmpty() || player.level() != server
                    || slot != player.getInventory().getSelectedSlot() || !removeGesture(player)) {
                /// 同步回调改变了交割条件，只还原原带的升级位。
                if (!current.getValue(UPGRADED)) server.setBlock(pos, current.setValue(UPGRADED, true), flags);
                return false;
            }
            player.setItemInHand(InteractionHand.MAIN_HAND, ContentRegistry.MOON_DRIVE.get().getDefaultInstance());
            player.sendOverlayMessage(Component.translatable("status.veilmatics.belt.removed"));
            return true;
        }

        /// Flip only the marked span. Grade and heading are a pair: a rising
        /// ramp to the east is the same piece as a falling ramp to the west.
        public static BlockState reversed(BlockState state) {
            var grade = switch (state.getValue(SLOPE)) {
                case UP -> Slope.DOWN;
                case DOWN -> Slope.UP;
                case FLAT -> Slope.FLAT;
            };
            return state.setValue(FACING, state.getValue(FACING).getOpposite()).setValue(SLOPE, grade);
        }

        private static InteractionResult reverse(Level level, BlockPos pos, BlockState state, Player player) {
            var next = reversed(state);
            var facing = next.getValue(FACING);
            boolean pickup = state.getValue(OCCUPIED);
            if (!canUseTransport(level, pos, player, true) || (pickup && !player.getOffhandItem().isEmpty())
                    || player.isSecondaryUseActive()
                    || (!WorkshopReach.active(player) && player.getDirection() != facing)) return InteractionResult.FAIL;
            if (level instanceof ServerLevel server) {
                var node = residentBelt(server, pos, state);
                var held = player.getMainHandItem();
                if (node == null || !held.is(Items.COMPASS) || !held.getComponentsPatch().isEmpty())
                    return InteractionResult.FAIL;
                var cargo = node.cargo();
                if (pickup ? cargo.getCount() != 1 : !cargo.isEmpty()) return InteractionResult.FAIL;
                if (pickup && !node.waitingForOutput(server.getGameTime())) {
                    player.sendOverlayMessage(Component.translatable("status.veilmatics.transport.moving"));
                    return InteractionResult.FAIL;
                }
                int flags = UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE;
                if (!server.setBlock(pos, next, flags) || settledBelt(server, pos, next) != node)
                    return InteractionResult.FAIL;
                if (pickup) {
                    /// 先换向，再腾空入口，避免上游在两次操作之间把带填回去。
                    if (player.level() != server || player.getMainHandItem() != held
                            || !node.takeWaitingItem(server, player, InteractionHand.OFF_HAND)) {
                        server.setBlock(pos, state, flags);
                        return InteractionResult.FAIL;
                    }
                } else node.wakeInput();
                player.sendOverlayMessage(Component.translatable(pickup
                                ? "status.veilmatics.belt.reversed_pickup" : "status.veilmatics.belt.reversed",
                        Component.translatable("hud.veilmatics." + facing.getSerializedName())));
            }
            return InteractionResult.SUCCESS;
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                               Player player, InteractionHand hand, BlockHitResult hit) {
            if (state.getValue(UNDER) && (ProcessBuffer.bucket(stack) || stack.is(Items.LAVA_BUCKET))) {
                var tapped = ContentRegistry.CONDUIT.get().useItemOn(stack, state, level, pos, player, hand, hit);
                if (tapped != InteractionResult.PASS) return tapped;
            }
            if (hand == InteractionHand.MAIN_HAND && stack.is(Items.COMPASS)
                    && stack.getComponentsPatch().isEmpty() && !player.isSecondaryUseActive())
                return reverse(level, pos, state, player);
            if (hand == InteractionHand.MAIN_HAND && stack.isEmpty() && removable(state) && removeGesture(player)) {
                if (!canUseTransport(level, pos, player, true)) return InteractionResult.FAIL;
                if (level instanceof ServerLevel server && !removeDrive(server, pos, state, player))
                    return InteractionResult.FAIL;
                return InteractionResult.SUCCESS;
            }
            if (hand == InteractionHand.MAIN_HAND && stack.isEmpty() && player.isSecondaryUseActive()
                    && state.getValue(SLOPE) == Slope.FLAT && TransportBlockEntity.stencilSample(player.getOffhandItem())) {
                if (!player.getMainHandItem().isEmpty() || !canUseTransport(level, pos, player, true))
                    return InteractionResult.FAIL;
                if (level instanceof ServerLevel server) {
                    var node = residentBelt(server, pos, state);
                    if (node == null) return InteractionResult.FAIL;
                    player.sendOverlayMessage(node.toggleIntakeMark(server, player.getOffhandItem()));
                }
                return InteractionResult.SUCCESS;
            }
            if (stack.is(ContentRegistry.MOON_DRIVE.get()))
                return installDrive(stack, state, level, pos, player, hand);
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
    }

    public static final class Lift extends TransportBlock {
        public static final int MAX_HEIGHT = 4;
        public static final BooleanProperty GEARED = BooleanProperty.create("relay");
        public static final int TRAVEL_TICKS = 12;

        public Lift(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(LANDINGS, 0).setValue(GEARED, false));
        }

        /// Only elevator segments with a physical landing inspect neighbours. The mask
        /// is geometry, not inventory; ordinary shafts keep their original fast path.
        public static final net.minecraft.world.level.block.state.properties.IntegerProperty LANDINGS =
                net.minecraft.world.level.block.state.properties.IntegerProperty.create("landings", 0, 15);
        private static final Direction[] BAY = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

        static Direction direction(int index) { return BAY[index]; }

        static int contact(int mask, Direction side, @Nullable BlockState neighbor) {
            if (!side.getAxis().isHorizontal()) return mask;
            int bit = 1 << ((side.get2DDataValue() + 2) & 3);
            return neighbor != null && neighbor.getBlock() instanceof LandingHeadBlock
                    && neighbor.getValue(FACING) == side ? mask | bit : mask & ~bit;
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(LANDINGS, GEARED);
        }

        @Override public BlockState previewPlacement(BlockPlaceContext context) {
            int mask = 0;
            for (var side : BAY) mask = contact(mask, side, PowerCableBlock.loaded(context.getLevel(),
                    context.getClickedPos().relative(side)));
            return defaultBlockState().setValue(LANDINGS, mask);
        }

        @Override protected BlockState updateShape(BlockState state, net.minecraft.world.level.LevelReader level,
                                                    net.minecraft.world.level.ScheduledTickAccess ticks, BlockPos pos,
                                                    Direction side, BlockPos other, BlockState neighbor, RandomSource random) {
            int before = state.getValue(LANDINGS);
            int after = contact(before, side, neighbor);
            return before == after ? state : state.setValue(LANDINGS, after);
        }

        @Override protected BlockState rotate(BlockState state, Rotation rotation) {
            int mask = state.getValue(LANDINGS), next = 0;
            for (int i = 0; i < 4; i++) if ((mask & (1 << i)) != 0)
                next |= 1 << ((rotation.rotate(BAY[i]).get2DDataValue() + 2) & 3);
            return state.setValue(LANDINGS, next);
        }

        @Override protected BlockState mirror(BlockState state, Mirror mirror) {
            int mask = state.getValue(LANDINGS), next = 0;
            for (int i = 0; i < 4; i++) if ((mask & (1 << i)) != 0)
                next |= 1 << ((mirror.mirror(BAY[i]).get2DDataValue() + 2) & 3);
            return state.setValue(LANDINGS, next);
        }

        /// A splice belongs to the receiving level. An empty upper cage may claim the
        /// load only after its own shaft is coupled; its actual stroke is paid later.
        private static boolean handOver(ServerLevel level, BlockPos pos) {
            return MechanicalPressBlock.relayLift(level, pos);
        }

        private static boolean geared(ServerLevel level, BlockPos pos) {
            if (!level.isInWorldBounds(pos)) return false;
            var state = level.getBlockState(pos);
            return state.getBlock() instanceof Lift && state.getValue(GEARED);
        }

        private InteractionResult splice(Level level, BlockPos pos, BlockState state, Player player, boolean add) {
            if (!canUseTransport(level, pos, player, true)) return InteractionResult.FAIL;
            if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
            var node = Belt.residentBelt(server, pos, state);
            var gear = ContentRegistry.STEEL_GEAR.get();
            var held = player.getMainHandItem();
            if (node == null || (add ? !held.is(gear) || !held.isComponentsPatchEmpty() : !serviceShears(player)))
                return InteractionResult.FAIL;
            String prefix = "status.veilmatics.lift.";
            if (state.getValue(GEARED) == add || state.getValue(OCCUPIED) || !node.cargo().isEmpty()) {
                player.sendOverlayMessage(Component.translatable(prefix + (state.getValue(GEARED) == add
                        ? "fitted" : "busy")));
                return InteractionResult.SUCCESS;
            }
            int slot = player.getInventory().getSelectedSlot();
            var upgraded = state.setValue(GEARED, add);
            int flags = UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE;
            if (!server.setBlock(pos, upgraded, flags)) return InteractionResult.FAIL;
            var current = PowerCableBlock.loaded(server, pos);
            if (current == null || !current.is(this) || TransportBlockEntity.present(server, pos) != node)
                return InteractionResult.FAIL;
            if (current != upgraded || node.getBlockState() != current || !node.cargo().isEmpty()
                    || player.level() != server || slot != player.getInventory().getSelectedSlot()
                    || (add ? player.getMainHandItem() != held || !held.is(gear) || !held.isComponentsPatchEmpty()
                            : !serviceShears(player))) {
                if (current.getValue(GEARED) == add) server.setBlock(pos, current.setValue(GEARED, !add), flags);
                return InteractionResult.FAIL;
            }
            if (add) held.consume(1, player);
            else if (!player.hasInfiniteMaterials()) player.setItemInHand(InteractionHand.MAIN_HAND, gear.getDefaultInstance());
            node.wakeInput();
            player.sendOverlayMessage(Component.translatable(prefix + (add ? "fitted" : "joined")));
            return InteractionResult.SUCCESS;
        }

        static @Nullable BlockPos base(ServerLevel server, BlockPos pos) {
            for (int height = 1; height <= MAX_HEIGHT; height++) {
                if (geared(server, pos)) return pos;
                BlockPos below = pos.below();
                if (!server.isInWorldBounds(below) || !(server.getBlockState(below).getBlock() instanceof Lift)) return pos;
                pos = below;
            }
            return null;
        }

        static @Nullable Drive inletDrive(ServerLevel server, BlockPos pos) {
            var base = base(server, pos);
            return base == null ? null : MechanicalPressBlock.inspectLift(server, base, pos, false);
        }

        /// The outgoing section pays for the last step. The next drive never inherits its torque.
        static @Nullable Drive draw(ServerLevel server, BlockPos pos, boolean intoLift) {
            var base = base(server, pos);
            if (base == null) return null;
            if (intoLift && (geared(server, pos.above())
                    ? !handOver(server, pos.above()) : atLimit(pos, base))) return null;
            return MechanicalPressBlock.drawLift(server, base, pos);
        }

        private static boolean atLimit(BlockPos pos, BlockPos base) {
            return pos.getY() - base.getY() + 1 >= MAX_HEIGHT;
        }

        /// 空手查看只补顶口结构，不读取箱桶里的库存。
        private static boolean visibleLiftOutlet(ServerLevel server, BlockPos pos, Player viewer) {
            var top = pos.above();
            if (!canUseTransport(server, pos, viewer, false) || !canUseTransport(server, top, viewer, false))
                return false;
            var state = PowerCableBlock.loaded(server, top);
            if (state == null) return false;
            if (!state.hasBlockEntity()) return TransportBlockEntity.present(server, top) == null;
            return state.getBlock() instanceof TransportBlock
                    && TransportBlockEntity.present(server, top) instanceof TransportBlockEntity endpoint
                    && endpoint.getBlockState() == state;
        }

        private static Component status(ServerLevel server, BlockPos pos, TransportBlockEntity node,
                                        @Nullable Player viewer) {
            if (!MechanicalPressBlock.active(server, pos)) return Component.translatable("status.veilmatics.power_probe.unloaded");
            var base = base(server, pos);
            boolean tracePower = viewer != null;
            boolean arrived = tracePower && node.waitingForOutput(server.getGameTime());
            boolean inspectOutlet = viewer == null || base != null && arrived
                    && PowerCableBlock.loaded(server, pos) == node.getBlockState() && visibleLiftOutlet(server, pos, viewer);
            if (base != null && inspectOutlet) {
                boolean relay = geared(server, pos.above());
                var stop = node.liftStop(server, !relay && atLimit(pos, base));
                if (stop != null) return stop;
                if (relay && arrived && !handOver(server, pos.above()))
                    return Component.translatable("status.veilmatics.lift.hold");
            }
            String prefix = "status.veilmatics.lift.";
            String key;
            if (base == null) key = prefix + "oversize";
            else {
                var drive = MechanicalPressBlock.inspectLift(server, base, pos, tracePower);
                key = switch (drive) {
                    case RUNNING, MOTOR_READY, CRANK_READY -> prefix
                            + (tracePower && (!arrived || inspectOutlet) ? "ready" : "connected");
                    case MOTOR_STANDBY, CRANK_STANDBY -> prefix + "connected";
                    case MOTOR_AXIS, MOTOR_PAUSED -> prefix + drive.message;
                    case NO_WATER, MISALIGNED, CLUTCH, MOTOR_POWER, MOTOR_WINDING, CRANK_AXIS, CRANK_DRY, UNLOADED -> "status.veilmatics.press." + drive.message;
                    default -> prefix + "unpowered";
                };
            }
            var message = Component.translatable(key);
            return tracePower ? message : node.withCargo(message);
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                               Player player, InteractionHand hand, BlockHitResult hit) {
            if (hand == InteractionHand.MAIN_HAND) {
                if (stack.is(ContentRegistry.STEEL_GEAR.get()) && !player.isSecondaryUseActive())
                    return splice(level, pos, state, player, true);
                if (state.getValue(GEARED) && player.isSecondaryUseActive() && serviceShears(player))
                    return splice(level, pos, state, player, false);
            }
            if (!stack.isEmpty()) return super.useItemOn(stack, state, level, pos, player, hand, hit);
            if (hand == InteractionHand.MAIN_HAND && takingCargo(player)) return InteractionResult.TRY_WITH_EMPTY_HAND;
            if (level instanceof ServerLevel server && TransportBlockEntity.present(server, pos) instanceof TransportBlockEntity node) {
                player.sendOverlayMessage(status(server, pos, node, player));
            }
            return InteractionResult.SUCCESS;
        }
    }

    @EventBusSubscriber(modid = Veilmatics.MOD_ID)
    public static final class Splitter extends Horizontal {
        private static final String STATUS = "status.veilmatics.splitter.";

        public Splitter(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(UPGRADED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(UPGRADED);
        }

        /// 潜行时副手持物会跳过方块交互，只放行空主手取样和卸驱动器。
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void allowSampling(PlayerInteractEvent.RightClickBlock event) {
            if (event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().isEmpty()
                    || !event.getUseBlock().isDefault() || event.getUseItem().isFalse()) return;
            var player = event.getEntity();
            if (!player.isSecondaryUseActive() || player.getOffhandItem().isEmpty()
                    || !canUse(event.getLevel(), event.getPos(), player, true)) return;
            var target = PowerCableBlock.loaded(event.getLevel(), event.getPos());
            if (target != null && (target.getBlock() instanceof Splitter
                    || target.getBlock() instanceof LandingHeadBlock && LandingHeadBlock.sample(player.getOffhandItem())
                    || target.getBlock() instanceof BridgeCraneBlock || target.getBlock() instanceof CraneStopBlock
                    || target.getBlock() instanceof ShuttleDockBlock
                    || target.getBlock() instanceof PointStandBlock
                    || target.getBlock() instanceof Lift && target.getValue(Lift.GEARED) && serviceShears(player)
                    || Belt.removable(target) && Belt.removeGesture(player)
                    || target.getBlock() instanceof Belt && target.getValue(SLOPE) == Slope.FLAT
                        && TransportBlockEntity.stencilSample(player.getOffhandItem())
                    || target.is(ContentRegistry.CHUTE.get()) && TransportBlockEntity.chuteSample(player.getOffhandItem())))
                event.setUseBlock(TriState.TRUE);
        }

        private static boolean canUse(Level level, BlockPos pos, Player player, boolean setting) {
            return player.getMainHandItem().isEmpty() && canUseTransport(level, pos, player, setting);
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                               Player player, InteractionHand hand, BlockHitResult hit) {
            if (hand == InteractionHand.MAIN_HAND && stack.is(ContentRegistry.PRECISION_BEARING.get())
                    && !player.isSecondaryUseActive()) {
                if (!stack.getComponentsPatch().isEmpty() || !canUseTransport(level, pos, player, true))
                    return InteractionResult.FAIL;
                if (level instanceof ServerLevel server) {
                    if (player.getMainHandItem() != stack || PowerCableBlock.loaded(server, pos) != state
                            || !(TransportBlockEntity.present(server, pos) instanceof TransportBlockEntity node)
                            || node.getBlockState() != state) return InteractionResult.FAIL;
                    if (node.filterKey() != null) {
                        player.sendOverlayMessage(Component.translatable(STATUS + "clear_filter"));
                    } else {
                        if (!node.indexOutlets(server, SplitIndex.cycle(node.indexMask()))) return InteractionResult.FAIL;
                        player.sendOverlayMessage(unfiltered(node, server, false));
                    }
                }
                return InteractionResult.SUCCESS;
            }
            if (hand == InteractionHand.MAIN_HAND && stack.is(ContentRegistry.MOON_DRIVE.get())
                    && !player.isSecondaryUseActive()) return installDrive(stack, state, level, pos, player, hand);
            if (hand != InteractionHand.MAIN_HAND || !stack.isEmpty()) {
                return super.useItemOn(stack, state, level, pos, player, hand, hit);
            }
            boolean setting = player.isSecondaryUseActive();
            boolean recover = !setting && serviceShears(player);
            if (!canUse(level, pos, player, setting || recover)) return InteractionResult.FAIL;
            if (level instanceof ServerLevel server) {
                if (!(TransportBlockEntity.present(server, pos) instanceof TransportBlockEntity node)
                        || !node.getBlockState().is(this)) return InteractionResult.FAIL;
                if (recover) {
                    if (player.isSecondaryUseActive() || !serviceShears(player)
                            || node.getBlockState() != state || PowerCableBlock.loaded(server, pos) != state)
                        return InteractionResult.FAIL;
                    node.takeWaitingItem(server, player);
                    return InteractionResult.SUCCESS;
                }
                if (setting) {
                    var sample = player.getOffhandItem();
                    if (sample.is(ContentRegistry.PARCEL.get()) && !ParcelItem.authorized(sample))
                        return InteractionResult.FAIL;
                    if (node.indexMask() != 0) {
                        if (!sample.isEmpty()) {
                            player.sendOverlayMessage(Component.translatable(STATUS + "clear_index"));
                            return InteractionResult.SUCCESS;
                        }
                        if (PowerCableBlock.loaded(server, pos) != state || !node.indexOutlets(server, 0))
                            return InteractionResult.FAIL;
                    }
                    if (!node.sameSplitTag(sample)) {
                        if (node.getBlockState() != state || PowerCableBlock.loaded(server, pos) != state)
                            return InteractionResult.FAIL;
                        if (state.getValue(OCCUPIED) || !node.cargo().isEmpty()) {
                            player.sendOverlayMessage(Component.translatable(STATUS + "filter_busy"));
                            return InteractionResult.SUCCESS;
                        }
                        node.setFilter(sample);
                    }
                }
                player.sendOverlayMessage(status(node, server, setting));
            }
            return InteractionResult.SUCCESS;
        }

        private static Component unfiltered(TransportBlockEntity node, ServerLevel server, boolean compact) {
            if (node.indexMask() != 0) {
                return Component.translatable(STATUS + "indexed",
                        Component.translatable(STATUS + "plan." + node.indexMask()),
                        Component.translatable(STATUS + "exit." + node.duePort()));
            }
            String prefix = compact ? "probe." : "";
            var choice = node.splitMode(server);
            if (choice == TransportBlockEntity.SplitMode.ROUND_ROBIN
                    && server.getBlockState(node.getBlockPos().above()).is(ContentRegistry.FUEL_BALANCER.get()))
                return FuelBalancerBlock.gauge(server, node);
            String mode = switch (choice) {
                case ROUND_ROBIN -> prefix + "round_robin";
                case FRONT_FIRST -> prefix + "priority";
                case INDEXED, WAITING -> "unloaded";
            };
            return Component.translatable(STATUS + mode);
        }

        /// 货物到口后，仅查看样品规则允许的出口。
        private static Component probe(TransportBlockEntity node, ServerLevel server) {
            var cargo = node.cargo();
            if (cargo.isEmpty()) return status(node, server, false);
            var sample = node.filterItem();
            if (sample == null) {
                var plan = unfiltered(node, server, true);
                if (node.indexMask() == 0 || !node.waitingForOutput(server.getGameTime())) return node.withCargo(plan);
                Direction side = SplitIndex.side(output(node.getBlockState()), node.duePort());
                return Component.translatable(STATUS + "read_index", plan, node.readOutlet(server, side));
            }
            if (sample == Items.AIR) return node.withCargo(Component.translatable(STATUS + "invalid"));
            boolean front = node.splitMatch(cargo, sample);
            boolean ready = node.waitingForOutput(server.getGameTime());
            if (ready && !front) return node.readSideOutlets(server, output(node.getBlockState()));
            var rule = Component.translatable(STATUS + (front ? "probe.front" : "probe.sides"));
            return ready ? node.readOutlet(server, output(node.getBlockState())).copy().append(" · ").append(rule)
                    : node.withCargo(rule);
        }

        private static Component status(TransportBlockEntity node, ServerLevel server, boolean setting) {
            var sample = node.filterItem();
            if (sample == null) return unfiltered(node, server, false);
            if (sample == Items.AIR) return Component.translatable(STATUS + "invalid");
            String key = "filtered";
            if (!setting && node.waitingForOutput(server.getGameTime())) {
                key = node.splitMatch(node.cargo(), sample) ? "wait_front" : "wait_side";
            }
            return Component.translatable(STATUS + key, node.splitLabel(sample));
        }
    }

    public abstract static class Horizontal extends TransportBlock {
        protected Horizontal(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(FACING);
        }

        final InteractionResult installDrive(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                             Player player, InteractionHand hand) {
            if (!stack.getComponentsPatch().isEmpty() || !canUseTransport(level, pos, player, true))
                return InteractionResult.FAIL;
            if (level instanceof ServerLevel server) {
                boolean splitter = this instanceof Splitter;
                var drive = player.getItemInHand(hand);
                var current = PowerCableBlock.loaded(server, pos);
                if (!drive.is(ContentRegistry.MOON_DRIVE.get()) || !drive.getComponentsPatch().isEmpty()
                        || current == null || !current.is(this) || splitter && current != state
                        || !(TransportBlockEntity.present(server, pos) instanceof TransportBlockEntity node)
                        || node.getBlockState() != current) return InteractionResult.FAIL;
                String status = splitter ? Splitter.STATUS : "status.veilmatics.belt.";
                if (current.getValue(UPGRADED)) {
                    player.sendOverlayMessage(Component.translatable(status + "fast"));
                } else if (splitter && (current.getValue(OCCUPIED) || !node.cargo().isEmpty())) {
                    player.sendOverlayMessage(Component.translatable(Splitter.STATUS + "busy"));
                } else if (server.setBlock(pos, current.setValue(UPGRADED, true), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) {
                    drive.consume(1, player);
                    if (!splitter) FrontierOrders.installDrive(server);
                    player.sendOverlayMessage(Component.translatable(status + "upgraded"));
                }
            }
            return InteractionResult.SUCCESS;
        }

        @Override
        public BlockState previewPlacement(BlockPlaceContext context) {
            Direction output = context.getHorizontalDirection();
            Direction face = context.getClickedFace();
            Vec3 hit = context.getClickLocation().subtract(Vec3.atCenterOf(context.getClickedPos()));
            double x = face.getAxis() == Direction.Axis.X ? (hit.y + 0.25) * 2 : hit.x;
            double z = face.getAxis() == Direction.Axis.Z ? (hit.y + 0.25) * 2 : hit.z;
            double major = Math.max(Math.abs(x), Math.abs(z));
            double minor = Math.min(Math.abs(x), Math.abs(z));
            // 侧面普通手放沿玩家朝向，规划器可用精确偏移在任意支撑面上指定朝向。
            boolean planned = Math.abs(major - 0.375) < 0.001
                    && (minor < 0.001 || Math.abs(minor - 0.1875) < 0.001);
            Slope slope = Slope.FLAT;
            if (planned || (face == Direction.UP && major >= 0.25)) {
                output = Math.abs(x) > Math.abs(z)
                        ? (x > 0 ? Direction.EAST : Direction.WEST)
                        : (z > 0 ? Direction.SOUTH : Direction.NORTH);
                if (minor >= 0.15625 && (planned || context.isSecondaryUseActive())) {
                    slope = output.getStepX() * z - output.getStepZ() * x > 0 ? Slope.UP : Slope.DOWN;
                }
            }
            BlockState state = defaultBlockState().setValue(FACING, output);
            if (!state.hasProperty(SLOPE)) {
                return state;
            }
            return state.setValue(SLOPE, slope);
        }

        @Override
        protected BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
        }

        @Override
        protected BlockState mirror(BlockState state, Mirror mirror) {
            return rotate(state, mirror.getRotation(state.getValue(FACING)));
        }
    }
}
