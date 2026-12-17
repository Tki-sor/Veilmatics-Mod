package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.PointStandBlock.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/// Railway switch for a single vanilla T, not a rail network simulator.
/// Latch once the journal reaches the frog. Trains coming from either
/// branch always get the stem, even in manual or alternating service.
public final class PointStandEntity extends BlockEntity {
    private static final String KEY = "status.veilmatics.point_stand.";
    private static final int MATCH = 0, SHUTTLE = 1, LEVER = 2;
    private int mode = MATCH;
    private ItemStack sample = ItemStack.EMPTY;
    private boolean nextLeft = true;
    private @Nullable UUID inbound;
    private boolean crossing;

    public PointStandEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.POINT_STAND_ENTITY.get(), pos, state);
    }

    int control() { return mode; }
    @Nullable Item ticket() { return sample.isEmpty() ? null : sample.getItem(); }
    boolean stowed() { return inbound == null && !crossing; }
    boolean prime(int setting, @Nullable Item article) {
        if (!stowed() || !sample.isEmpty() || setting < MATCH || setting > LEVER) return false;
        mode = setting;
        sample = article == null ? ItemStack.EMPTY : new ItemStack(article);
        return true;
    }

    public int signal() {
        var stand = getBlockState();
        return stand.getValue(ALARM) ? 15 : crossing ? 12 : stand.getValue(LEFT) ? 8 : 4;
    }
    public Component readout() {
        var stand = getBlockState();
        var grade = switch (mode) {
            case SHUTTLE -> Component.translatable(KEY + "shuttle");
            case LEVER -> Component.translatable(KEY + "lever");
            default -> sample.isEmpty() ? Component.translatable(KEY + "laden") : sample.getHoverName();
        };
        String mark = stand.getValue(ALARM) ? "fault" : crossing ? "arrival" : "free";
        return Component.translatable(KEY + mark, grade,
                Component.translatable(KEY + (stand.getValue(LEFT) ? "left" : "right")));
    }
    Component set(ServerLevel level, boolean inspect, ItemStack held) {
        if (inspect) {
            ItemStack selected = CraneManifest.sample(held);
            if (selected == null) return Component.translatable("status.veilmatics.shuttle_dock.invalid");
            sample = selected.copyWithCount(1);
            mode = MATCH;
        } else mode = (mode + 1) % 3;
        level.blockEntityChanged(worldPosition);
        schedule(level, 1);
        return readout();
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) schedule(server, 1);
    }
    private void schedule(ServerLevel level, int delay) {
        var block = getBlockState().getBlock();
        if (!isRemoved() && !level.getBlockTicks().hasScheduledTick(worldPosition, block))
            level.scheduleTick(worldPosition, block, delay);
    }

    private static boolean track(ServerLevel level, BlockPos pos, Direction dir) {
        var neighbor = pos.relative(dir);
        if (!TransportBlockEntity.available(level, neighbor)) return false;
        var state = level.getBlockState(neighbor);
        if (!(state.getBlock() instanceof BaseRailBlock rail)) return false;
        return state.getValue(rail.getShapeProperty()) == (dir.getAxis() == Direction.Axis.X
                ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH);
    }

    private static boolean intact(ServerLevel level, BlockPos pos, Direction stem) {
        return TransportBlockEntity.available(level, pos) && level.getBlockState(pos).is(Blocks.RAIL)
                && track(level, pos, stem) && track(level, pos, stem.getClockWise())
                && track(level, pos, stem.getCounterClockWise());
    }

    private static RailShape section(Direction stem, boolean left) {
        Direction branch = arm(stem, left);
        boolean west = stem == Direction.WEST || branch == Direction.WEST;
        boolean north = stem == Direction.NORTH || branch == Direction.NORTH;
        if (north) return west ? RailShape.NORTH_WEST : RailShape.NORTH_EAST;
        return west ? RailShape.SOUTH_WEST : RailShape.SOUTH_EAST;
    }

    /// Neither request loot nor deserialize an inventory attached to an
    /// arbitrary modded vehicle. A site case can count as a full wagon but
    /// cannot satisfy a request for one of its mixed contents.
    private boolean matches(AbstractMinecart cart) {
        if (cart.getClass() != MinecartChest.class || !(cart instanceof MinecartChest chest)
                || chest.getContainerLootTable() != null || chest.isPassenger() || chest.isVehicle()) return false;
        for (int i = 0; i < chest.getContainerSize(); i++) {
            var stack = chest.getItem(i);
            if (sample.isEmpty() ? !stack.isEmpty() : CraneManifest.article(stack) == sample.getItem()) return true;
        }
        return false;
    }

    private boolean rearSignal(ServerLevel world, Direction stem) {
        var rear = stem.getOpposite();
        var tap = worldPosition.relative(rear);
        return TransportBlockEntity.available(world, tap) && world.getSignal(tap, rear) != 0;
    }

    private static @Nullable Direction entry(AbstractMinecart cart, BlockPos crossing, Direction stem) {
        var rail = cart.getCurrentBlockPosOrRailBelow();
        if (rail.getY() != crossing.getY()) return null;
        int dx = rail.getX() - crossing.getX(), dz = rail.getZ() - crossing.getZ();
        if ((dx == 0) == (dz == 0) || Math.abs(dx + dz) > 3) return null;
        var dir = dx == 0 ? dz > 0 ? Direction.SOUTH : Direction.NORTH : dx > 0 ? Direction.EAST : Direction.WEST;
        var motion = cart.getDeltaMovement();
        return dir != stem.getOpposite() && motion.x * dir.getStepX() + motion.z * dir.getStepZ() < -.001
                ? dir : null;
    }

    void advance(ServerLevel world) {
        var stand = getBlockState();
        var stem = stand.getValue(FACING);
        var tile = worldPosition.relative(stem);
        var occupied = false;
        boolean left = stand.getValue(LEFT);
        boolean live = intact(world, tile, stem);
        int delay = live ? 4 : 12;
        if (live) {
            AbstractMinecart closest = null;
            Direction approach = null;
            double distance = 4;
            var box = new AABB(tile).inflate(3, 0, 3);
            for (var car : world.getEntitiesOfClass(AbstractMinecart.class, box,
                    c -> c.isAlive() && c.isOnRails())) {
                var rail = car.getCurrentBlockPosOrRailBelow();
                if (tile.equals(rail)) {
                    occupied = true;
                    if (car.getUUID().equals(inbound) && mode == SHUTTLE) {
                        // Consume exactly one alternation upon entry, not
                        // while stopped short, when reversing, or on return.
                        nextLeft = !left;
                        world.blockEntityChanged(worldPosition);
                        inbound = null;
                    }
                    continue;
                }
                var from = entry(car, tile, stem);
                int meters = rail.distManhattan(tile);
                if (from != null && meters < distance) {
                    closest = car;
                    approach = from;
                    distance = meters;
                }
            }
            if (occupied) delay = 1;
            else if (approach != null && closest != null) {
                delay = 1;
                if (approach != stem) {
                    left = approach == arm(stem, true);
                    inbound = null;
                } else {
                    inbound = closest.getUUID();
                    left = switch (mode) {
                        case SHUTTLE -> nextLeft;
                        case LEVER -> rearSignal(world, stem);
                        default -> matches(closest);
                    };
                }
            } else {
                inbound = null;
                if (mode == LEVER) left = rearSignal(world, stem);
            }
        } else inbound = null;
        int previous = signal();
        crossing = occupied;
        boolean fault = !live;
        if (live && left != stand.getValue(LEFT)) {
            stand = stand.setValue(LEFT, left);
            world.setBlock(worldPosition, stand, Block.UPDATE_ALL);
            if (TransportBlockEntity.present(world, worldPosition) != this) return;
        }
        if (live) {
            var rail = world.getBlockState(tile);
            fault = !rail.is(Blocks.RAIL) || rail.getValue(RailBlock.SHAPE) != section(stem, left);
        }
        if (fault != stand.getValue(ALARM)) {
            world.setBlock(worldPosition, stand.setValue(ALARM, fault), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            if (TransportBlockEntity.present(world, worldPosition) != this) return;
        }
        if (previous != signal()) ComparatorOutput.updateTransport(world, worldPosition, stand.getBlock());
        schedule(world, delay);
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("dispatch", mode);
        out.store("sample", ItemStack.OPTIONAL_CODEC, sample);
        out.putBoolean("choose_left", nextLeft);
    }
    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        mode = Math.clamp(in.getIntOr("dispatch", MATCH), MATCH, LEVER);
        sample = in.read("sample", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        nextLeft = in.getBooleanOr("choose_left", true);
    }
}
