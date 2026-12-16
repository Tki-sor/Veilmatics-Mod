package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.ticks.TickPriority;
import org.jspecify.annotations.Nullable;

/// 夹口只对准一个自然生长位。倒挂时从下方收片，采收后保留原位水源。
public final class AmethystCollectorBlock extends Block implements PowerProbeItem.LocalReadout, EnergyBuffer.Host {
    public static final EnumProperty<Direction> INTAKE = EnumProperty.create("intake", Direction.class);
    private static final int INTERVAL = 100;
    private static final int SHARDS = 2;
    private static final String STATUS = "status.veilmatics.amethyst_collector.";

    public AmethystCollectorBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(INTAKE, Direction.DOWN));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(INTAKE);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(INTAKE, rotation.rotate(state.getValue(INTAKE)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(INTAKE, mirror.mirror(state.getValue(INTAKE)));
    }

    private static @Nullable BlockState resident(Level level, BlockPos pos) {
        if (level instanceof ServerLevel server) {
            if (!PowerCableBlock.activePosition(server, pos)) return null;
        } else if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)) return null;
        return PowerCableBlock.loaded(level, pos);
    }

    /// 横向晶芽长成前即可定位夹口；倒挂仍须瞄准成熟簇。
    public static @Nullable Direction mountFace(BlockState crystal) {
        if (crystal.is(Blocks.AMETHYST_CLUSTER)) return crystal.getValue(BlockStateProperties.FACING);
        if (!crystal.is(Blocks.SMALL_AMETHYST_BUD) && !crystal.is(Blocks.MEDIUM_AMETHYST_BUD)
                && !crystal.is(Blocks.LARGE_AMETHYST_BUD)) return null;
        Direction facing = crystal.getValue(BlockStateProperties.FACING);
        return facing.getAxis().isHorizontal() ? facing : null;
    }

    private static boolean clearMount(Level level, BlockPos tip, Direction outward) {
        var bed = resident(level, tip.relative(outward.getOpposite()));
        if (bed == null || !bed.is(Blocks.BUDDING_AMETHYST)) return false;
        var site = resident(level, tip.relative(outward));
        return site != null && site.isAir();
    }

    /// 俯视规划看不见簇的下端，倒挂只能由玩家仰视安装。
    public static boolean mounted(Level level, BlockPos tip, Direction outward) {
        if (outward == Direction.DOWN) return false;
        var crystal = resident(level, tip);
        return crystal != null && !crystal.canBeReplaced() && mountFace(crystal) == outward
                && clearMount(level, tip, outward);
    }

    private static boolean hitsFace(BlockHitResult ray, BlockPos tip, Direction face) {
        return ray.getType() == HitResult.Type.BLOCK && !ray.isInside()
                && ray.getBlockPos().equals(tip) && ray.getDirection() == face;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        var held = context.getItemInHand();
        if (held.has(DataComponents.BLOCK_STATE)) return null;
        Direction face = context.getClickedFace();
        if (face == Direction.UP || context.replacingClickedOnBlock()) return defaultBlockState();
        Level level = context.getLevel();
        BlockPos site = context.getClickedPos();
        BlockPos tip = site.relative(face.getOpposite());
        var crystal = resident(level, tip);
        if (crystal == null) return null;
        var outward = mountFace(crystal);
        if (outward == null) return defaultBlockState();
        if (outward != face || crystal.canBeReplaced()) return null;
        var player = context.getPlayer();
        if (player == null || player.level() != level || !player.isAlive() || player.isSpectator() || !player.mayBuild()
                || context.getHand() != InteractionHand.MAIN_HAND || context.isInside()
                || !held.is(ContentRegistry.AMETHYST_COLLECTOR_ITEM.get())
                || !ItemStack.isSameItemSameComponents(held, player.getMainHandItem())
                || !clearMount(level, tip, face) || !level.mayInteract(player, tip) || !level.mayInteract(player, site)
                || !player.isWithinBlockInteractionRange(site, 0.0) || !player.mayUseItemAt(site, face, held)) return null;

        var eye = player.getEyePosition();
        var hit = context.getClickLocation();
        var start = BlockPos.containing(eye);
        if (eye.distanceTo(hit) > player.blockInteractionRange()
                || !level.hasChunksAt(BlockPos.min(start, tip), BlockPos.max(start, tip))) return null;
        var end = hit.add(hit.subtract(eye).scale(0.001));
        var ray = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (!hitsFace(ray, tip, face) || ray.getLocation().distanceTo(hit) > 0.001) return null;
        if (face == Direction.DOWN) {
            var look = player.getLookAngle();
            if (look.y <= 0) return null;
            double distance = (hit.y - eye.y) / look.y;
            if (distance <= 0 || distance > player.blockInteractionRange()) return null;
            var aim = eye.add(look.scale(distance + 0.001));
            if (!BlockPos.containing(aim).equals(tip)) return null;
            var sight = level.clip(new ClipContext(eye, aim, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
            if (!hitsFace(sight, tip, face)) return null;
        }
        return defaultBlockState().setValue(INTAKE, face.getOpposite());
    }

    @Override
    public Jaw newBlockEntity(BlockPos pos, BlockState state) {
        return new Jaw(pos, state);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) server.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        Phase phase = cycle(level, pos, state, Intent.HARVEST, null);
        if (TransportBlockEntity.present(level, pos) instanceof Jaw head && head.getBlockState() == state)
            head.readStroke(level, phase);
        int delay = switch (phase) {
            case PLANNED, READY, POWER -> PowerWindow.TICKS;
            default -> INTERVAL;
        };
        level.scheduleTick(pos, this, delay,
                phase == Phase.READY ? TickPriority.LOW : TickPriority.NORMAL);
    }

    private enum Intent { LOCAL, PREVIEW, HARVEST }

    /// A steady draw advances by exactly one window, so the start stays
    /// constant. Only a changed stroke or a real delivery travels to clients.
    public static final class Jaw extends EnergyBuffer {
        public enum Stroke { PARK, DARK, BLOCKED, REACH, LIFT }
        private static final Stroke[] STROKES = Stroke.values();
        private Stroke stroke = Stroke.PARK;
        private long start;

        private Jaw(BlockPos pos, BlockState state) { super(pos, state); }

        private void readStroke(ServerLevel level, Phase phase) {
            Stroke next = switch (phase) {
                case READY -> Stroke.LIFT;
                case PLANNED -> Stroke.REACH;
                case POWER, PAUSED, UNLOADED -> Stroke.DARK;
                case OUTLET, FULL -> Stroke.BLOCKED;
                default -> Stroke.PARK;
            };
            long now = level.getGameTime();
            long anchor = switch (next) {
                case REACH -> now - (long) joules() * INTERVAL / Electrical.STORAGE_STEP_J;
                case LIFT -> now;
                default -> 0;
            };
            if (next == stroke && anchor == start) return;
            boolean settled = next == Stroke.PARK && stroke(now) == Stroke.PARK;
            stroke = next;
            start = anchor;
            if (!settled) {
                var state = getBlockState();
                level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
            }
        }

        public Stroke stroke(long now) {
            if (stroke == Stroke.LIFT && now - start >= PowerWindow.TICKS
                    || stroke == Stroke.REACH && now - start > INTERVAL) return Stroke.PARK;
            return stroke;
        }

        public float phase(long now, float partial) {
            if (stroke == Stroke.DARK || stroke == Stroke.BLOCKED)
                return Math.min(1, joules() / (float) Electrical.STORAGE_STEP_J);
            int ticks = stroke == Stroke.LIFT ? PowerWindow.TICKS : INTERVAL;
            return Math.clamp((now - start + partial) / ticks, 0f, 1f);
        }

        @Override protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            int index = input.getByteOr("jaw", (byte) 0);
            stroke = index > 0 && index < STROKES.length ? STROKES[index] : Stroke.PARK;
            start = input.getLongOr("jaw_start", 0);
        }

        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this);
        }

        @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
            var tag = new CompoundTag();
            tag.putByte("jaw", (byte) stroke.ordinal());
            if (stroke == Stroke.REACH || stroke == Stroke.LIFT) tag.putLong("jaw_start", start);
            else if (joules() > 0) tag.putInt("joules", joules());
            return tag;
        }
    }

    private enum Phase {
        UNLOADED, PAUSED, BASE, GROWING, SMALL, MEDIUM, LARGE, BLOCKED, OUTLET, OUTLET_UNKNOWN, SHARED_UNKNOWN,
        FULL, POWER, READY, PLANNED;

        Component message() {
            return Component.translatable(STATUS + name().toLowerCase(Locale.ROOT));
        }
    }

    static BlockPos outlet(BlockPos pos, Direction intake) {
        return intake == Direction.UP ? pos.below() : pos.above();
    }

    private static @Nullable Batch reserveShards(ServerLevel level, Container box) {
        var batch = new Batch(level);
        return batch.reserve(box, Items.AMETHYST_SHARD, SHARDS) ? batch : null;
    }

    /// 同一只大箱可跨两台采收器。按原版槽序固定实际两半，而非临时组合容器。
    private record SharedChest(PairedChest chest) {
        private static final int QUIET = UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE;

        static @Nullable SharedChest at(ServerLevel level, BlockPos port, @Nullable Container box) {
            var pair = PairedChest.at(level, port, box);
            return pair == null ? null : new SharedChest(pair);
        }

        boolean visible(ServerLevel level, @Nullable Player player) {
            return player != null && player.level() == level && player.isAlive() && !player.isSpectator()
                    && chest.canOpenBoth(level, player);
        }

        /// 两片要么同槽，要么各一片。取电后仍须是原槽、原数、原物。
        boolean ready(ServerLevel level, Batch batch) {
            int added = batch.changes().size() == 1 ? SHARDS : 1;
            for (var change : batch.changes()) {
                var box = chest.target(change.slot());
                int slot = chest.localSlot(change.slot());
                var before = box.getItem(slot);
                var after = change.replacement();
                if (before.getCount() + added != after.getCount()
                        || !before.isEmpty() && !ItemStack.isSameItemSameComponents(before, after)
                        || !box.canPlaceItem(slot, after) || after.getCount() > box.getMaxStackSize(after)
                        || !ComparatorOutput.canNotify(level, box.getBlockPos())) return false;
            }
            return true;
        }

        private void deliver(Batch batch) {
            var slots = batch.changes();
            for (var change : slots)
                chest.target(change.slot()).setItem(chest.localSlot(change.slot()), change.replacement(), true);
            var start = chest.target(slots.getFirst().slot());
            var end = chest.target(slots.getLast().slot());
            start.setChanged();
            if (start != end) end.setChanged();
        }

        private static boolean canRelease(ServerLevel level, BlockPos tip) {
            if (level.captureBlockSnapshots || !PowerCableBlock.activePosition(level, tip)) return false;
            for (Direction side : Direction.Plane.HORIZONTAL)
                if (!PowerCableBlock.activePosition(level, tip.relative(side))) return false;
            return true;
        }

        private boolean intact(Batch batch, BlockPos pos, BlockState state, BlockPos tip, BlockState bed) {
            var level = batch.level();
            var intake = state.getValue(INTAKE);
            var port = outlet(pos, intake);
            return canRelease(level, tip) && PowerCableBlock.activePosition(level, pos)
                    && PowerCableBlock.loaded(level, pos) == state && level.isAreaLoaded(pos, 2)
                    && !level.hasNeighborSignal(pos) && PowerCableBlock.loaded(level, tip.relative(intake)) == bed
                    && equals(at(level, port, MechanicalPressBlock.inventory(level, port))) && ready(level, batch);
        }

        /// 先按原生移除规则还原水或空气。两片都入箱后才让邻块响应采收。
        boolean harvest(Batch batch, BlockPos pos, BlockState state, BlockPos tip, BlockState cluster, BlockState bed) {
            var level = batch.level();
            if (!intact(batch, pos, state, tip, bed) || PowerCableBlock.loaded(level, tip) != cluster) return false;
            var replacement = level.getFluidState(tip).createLegacyBlock();
            if (!level.setBlock(tip, replacement, QUIET)) return false;
            if (!intact(batch, pos, state, tip, bed)) {
                if (PowerCableBlock.loaded(level, tip) == replacement) level.setBlock(tip, cluster, QUIET);
                return false;
            }
            if (PowerCableBlock.loaded(level, tip) != replacement) return false;
            deliver(batch);
            if (canRelease(level, tip) && PowerCableBlock.loaded(level, tip) == replacement) {
                level.updateNeighborsAt(tip, cluster.getBlock());
                if (canRelease(level, tip) && PowerCableBlock.loaded(level, tip) == replacement) {
                    cluster.updateIndirectNeighbourShapes(level, tip, UPDATE_CLIENTS, UPDATE_LIMIT - 1);
                    replacement.updateNeighbourShapes(level, tip, UPDATE_CLIENTS, UPDATE_LIMIT - 1);
                    replacement.updateIndirectNeighbourShapes(level, tip, UPDATE_CLIENTS, UPDATE_LIMIT - 1);
                }
            }
            return true;
        }
    }

    private static Phase cycle(ServerLevel level, BlockPos pos, BlockState state, Intent intent, @Nullable Player viewer) {
        Direction intake = state.getValue(INTAKE);
        BlockPos tip = pos.relative(intake);
        BlockPos base = tip.relative(intake);
        BlockPos outlet = outlet(pos, intake);
        if (!level.isInWorldBounds(base) || !level.isInWorldBounds(outlet)
                || !PowerCableBlock.activePosition(level, pos) || !level.isAreaLoaded(pos, 2)) return Phase.UNLOADED;
        if (intake != Direction.DOWN && (!PowerCableBlock.activePosition(level, tip)
                || !PowerCableBlock.activePosition(level, base))) return Phase.UNLOADED;
        if (level.hasNeighborSignal(pos)) return Phase.PAUSED;
        BlockState bed = level.getBlockState(base);
        if (!bed.is(Blocks.BUDDING_AMETHYST)) return Phase.BASE;

        BlockState cluster = level.getBlockState(tip);
        if (cluster.isAir() || cluster.is(Blocks.WATER) && cluster.getFluidState().isSource()) return Phase.GROWING;
        if (!cluster.hasProperty(BlockStateProperties.FACING)
                || cluster.getValue(BlockStateProperties.FACING) != intake.getOpposite()) return Phase.BLOCKED;
        if (!cluster.is(Blocks.AMETHYST_CLUSTER)) {
            Phase bud;
            if (cluster.is(Blocks.SMALL_AMETHYST_BUD)) bud = Phase.SMALL;
            else if (cluster.is(Blocks.MEDIUM_AMETHYST_BUD)) bud = Phase.MEDIUM;
            else if (cluster.is(Blocks.LARGE_AMETHYST_BUD)) bud = Phase.LARGE;
            else return Phase.BLOCKED;
            return intent == Intent.HARVEST ? Phase.GROWING : bud;
        }

        var port = level.getBlockState(outlet);
        boolean shared = TransportBlockEntity.paired(port);
        if (!WorksCrateBlock.accepts(port) && !shared) return Phase.OUTLET;
        Container box;
        if (!shared && intent != Intent.HARVEST) {
            if (viewer == null || !canInspect(level, outlet, viewer)) return Phase.OUTLET_UNKNOWN;
            box = visibleBarrel(level, outlet, port, viewer);
            if (box == null) return Phase.OUTLET_UNKNOWN;
        } else box = MechanicalPressBlock.inventory(level, outlet);
        var chest = shared ? SharedChest.at(level, outlet, box) : null;
        if (shared && (chest == null || intent != Intent.HARVEST && !chest.visible(level, viewer)))
            return Phase.SHARED_UNKNOWN;
        if (box == null) return Phase.OUTLET;
        var batch = reserveShards(level, box);
        if (batch == null) return Phase.FULL;
        if (chest != null && (!SharedChest.canRelease(level, tip) || !chest.ready(level, batch))) return Phase.UNLOADED;
        if (intent == Intent.LOCAL) return Phase.PLANNED;
        if (intent == Intent.PREVIEW) return GridWork.available(level, pos, state, Electrical.STORAGE_STEP_J, INTERVAL) ? Phase.READY : Phase.POWER;
        var work = GridWork.advance(level, pos, state, Electrical.STORAGE_STEP_J, INTERVAL);
        if (work != GridWork.READY) return work == GridWork.LIMITED ? Phase.POWER : Phase.PLANNED;

        if (chest == null) {
            if (TransportBlockEntity.present(level, outlet) != box) return Phase.OUTLET;
            if (intake != Direction.DOWN && PowerCableBlock.loaded(level, base) != bed) return Phase.BASE;
            if (PowerCableBlock.loaded(level, pos) != state || PowerCableBlock.loaded(level, tip) != cluster
                    || !level.removeBlock(tip, false)) return Phase.BLOCKED;
            batch.deliverSingleOutput();
        } else if (!chest.harvest(batch, pos, state, tip, cluster, bed)) return Phase.SHARED_UNKNOWN;
        GridWork.spend(level, pos, state, Electrical.STORAGE_STEP_J);
        FrontierOrders.shardsDelivered(level);
        return Phase.READY;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server) player.sendOverlayMessage(report(server, pos, state, Intent.PREVIEW, player));
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return report(level, pos, state, Intent.LOCAL, null);
    }

    Component readStatus(ServerLevel level, BlockPos pos, BlockState state, Player viewer) {
        return report(level, pos, state, Intent.LOCAL, viewer);
    }

    private static boolean canInspect(ServerLevel level, BlockPos target, Player viewer) {
        return viewer.level() == level && viewer.isAlive() && !viewer.isSpectator()
                && PowerCableBlock.activePosition(level, target) && viewer.isWithinBlockInteractionRange(target, 0.0)
                && level.mayInteract(viewer, target);
    }

    private static @Nullable BarrelBlockEntity visibleBarrel(ServerLevel level, BlockPos target, BlockState port,
                                                             Player viewer) {
        if (!(MechanicalPressBlock.inventoryAtActivePort(level, target, port) instanceof BarrelBlockEntity barrel)
                || barrel.getClass() != BarrelBlockEntity.class || barrel.getLevel() != level
                || !barrel.getBlockPos().equals(target) || barrel.getLootTable() != null || !barrel.canOpen(viewer))
            return null;
        return barrel;
    }

    /// 只在玩家查看时预留两片的位置，生长期间的计划刻不访问收料桶。
    private static @Nullable String growthHint(ServerLevel level, BlockPos pos, Direction intake, Player viewer) {
        var target = outlet(pos, intake);
        if (!canInspect(level, target, viewer)) return "growth_unknown";
        var port = level.getBlockState(target);
        if (TransportBlockEntity.paired(port)) {
            var box = MechanicalPressBlock.inventoryAtActivePort(level, target, port);
            var chest = SharedChest.at(level, target, box);
            if (chest == null || !chest.visible(level, viewer)) return "growth_unknown";
            return reserveShards(level, box) == null ? "growth_full" : null;
        }
        if (!WorksCrateBlock.accepts(port))
            return intake == Direction.UP ? "growth_bottom" : "growth_top";
        var box = visibleBarrel(level, target, port, viewer);
        if (box == null) return "growth_unknown";
        return reserveShards(level, box) == null ? "growth_full" : null;
    }

    private static Component report(ServerLevel level, BlockPos pos, BlockState state, Intent intent,
                                    @Nullable Player viewer) {
        var phase = cycle(level, pos, state, intent, viewer);
        Direction intake = state.getValue(INTAKE);
        Component detail = phase.message();
        if (viewer != null && (phase == Phase.GROWING || phase == Phase.SMALL || phase == Phase.MEDIUM || phase == Phase.LARGE)) {
            var hint = growthHint(level, pos, intake, viewer);
            if (hint != null) detail = Component.translatable(STATUS + hint, detail);
        }
        if (intake == Direction.DOWN) return detail;
        if (intake == Direction.UP) return phase == Phase.OUTLET
                ? Component.translatable(STATUS + "ceiling_outlet")
                : Component.translatable(STATUS + "ceiling", detail);
        var direction = Component.translatable("hud.veilmatics." + intake.getSerializedName());
        return Component.translatable(STATUS + "side", detail, direction);
    }
}
