package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** 单件缓冲。只有上游能推入，下游不会从相邻输送块抽取。 */
public final class TransportBlockEntity extends BlockEntity {
    private ItemStack cargo = ItemStack.EMPTY;
    private long readyAt;
    private int nextPort;
    private Direction entrySide = Direction.UP;

    public Direction entrySide() {
        return entrySide;
    }

    public long receivedAt() {
        return readyAt - TransportBlock.INTERVAL;
    }

    public TransportBlockEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.TRANSPORT.get(), pos, state);
    }

    public ItemStack cargo() {
        return cargo.copy();
    }

    private TransportBlock.Slope slope() {
        return getBlockState().getOptionalValue(TransportBlock.SLOPE).orElse(TransportBlock.Slope.FLAT);
    }

    private boolean clear(ServerLevel server) {
        return slope() == TransportBlock.Slope.FLAT || server.isEmptyBlock(worldPosition.above());
    }

    void advance(ServerLevel server, Direction output) {
        if (isRemoved() || !clear(server)) {
            return;
        }
        if (cargo.isEmpty()) {
            BlockPos source = worldPosition.relative(output.getOpposite());
            pull(server, slope() == TransportBlock.Slope.DOWN ? source.above() : source, output.getOpposite());
            return;
        }
        if (server.getGameTime() < readyAt) {
            return;
        }
        if (getBlockState().getBlock() instanceof TransportBlock.Splitter) {
            for (int i = 0; i < 3; i++) {
                int port = (nextPort + i) % 3;
                Direction side = switch (port) {
                    case 1 -> output.getCounterClockWise();
                    case 2 -> output.getClockWise();
                    default -> output;
                };
                if (push(server, side)) {
                    nextPort = (port + 1) % 3;
                    publish(server);
                    return;
                }
            }
        } else if (push(server, output)) {
            publish(server);
        }
    }

    private void pull(ServerLevel server, BlockPos pos, Direction entry) {
        Container source = MechanicalPressBlock.inventory(server, pos);
        if (source == null) {
            return;
        }
        for (int i = 0; i < source.getContainerSize(); i++) {
            ItemStack stack = source.getItem(i);
            if (!stack.isEmpty()) {
                cargo = stack.copyWithCount(1);
                entrySide = entry;
                source.setItem(i, stack.copyWithCount(stack.getCount() - 1));
                publish(server);
                return;
            }
        }
    }

    private boolean accepts(ServerLevel server, Direction output, boolean descending) {
        if (isRemoved() || !cargo.isEmpty() || !clear(server)
                || descending != (slope() == TransportBlock.Slope.DOWN)) {
            return false;
        }
        Direction exit = getBlockState().getOptionalValue(TransportBlock.FACING).orElse(Direction.DOWN);
        if (slope() != TransportBlock.Slope.FLAT || getBlockState().getBlock() instanceof TransportBlock.Splitter) {
            return exit == output;
        }
        return exit != output.getOpposite();
    }

    private boolean push(ServerLevel server, Direction output) {
        BlockPos target = worldPosition.relative(output);
        if (slope() == TransportBlock.Slope.UP) {
            target = target.above();
        }
        if (!MechanicalPressBlock.active(server, target)) {
            return false;
        }
        // 低一格只找同向下坡，不能隔空向箱子、滑道或平带投料。
        boolean descending = output != Direction.DOWN && server.isEmptyBlock(target);
        if (descending) {
            target = target.below();
        }
        if (server.getBlockEntity(target) instanceof TransportBlockEntity next) {
            if (!next.accepts(server, output, descending)) {
                return false;
            }
            next.cargo = cargo;
            next.entrySide = output.getOpposite();
            cargo = ItemStack.EMPTY;
            next.publish(server);
            return true;
        }
        Container destination = descending ? null : MechanicalPressBlock.inventory(server, target);
        if (destination == null) {
            return false;
        }
        int slot = findSlot(destination);
        if (slot < 0) {
            return false;
        }
        ItemStack replacement = cargo.copyWithCount(destination.getItem(slot).getCount() + 1);
        cargo = ItemStack.EMPTY;
        destination.setItem(slot, replacement);
        return true;
    }

    private int findSlot(Container box) {
        int empty = -1;
        for (int i = 0; i < box.getContainerSize(); i++) {
            ItemStack stack = box.getItem(i);
            if (stack.isEmpty()) {
                if (empty == -1) {
                    empty = i;
                }
            } else if (ItemStack.isSameItemSameComponents(stack, cargo)
                    && stack.getCount() < box.getMaxStackSize(stack)) {
                return i;
            }
        }
        return empty;
    }

    private void publish(ServerLevel server) {
        if (!isRemoved()) {
            readyAt = server.getGameTime() + TransportBlock.INTERVAL;
            setChanged();
            server.setBlock(worldPosition, getBlockState().setValue(TransportBlock.OCCUPIED, !cargo.isEmpty()),
                    Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server && !cargo.isEmpty()) {
            ItemStack drop = cargo;
            cargo = ItemStack.EMPTY;
            Block.popResource(server, pos, drop);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        cargo = input.read("cargo", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        nextPort = Math.floorMod(input.getIntOr("next_port", 0), 3);
        readyAt = input.getLongOr("ready_at", 0);
        entrySide = input.read("entry", Direction.CODEC).orElse(Direction.UP);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("cargo", ItemStack.OPTIONAL_CODEC, cargo);
        output.putInt("next_port", nextPort);
        output.putLong("ready_at", readyAt);
        output.store("entry", Direction.CODEC, entrySide);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        return saveCustomOnly(registries);
    }
}
