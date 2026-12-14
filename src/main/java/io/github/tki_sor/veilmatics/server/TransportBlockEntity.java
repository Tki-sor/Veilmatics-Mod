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

    void advance(ServerLevel server, Direction output) {
        if (isRemoved()) {
            return;
        }
        if (cargo.isEmpty()) {
            Container source = MechanicalPressBlock.inventory(server, worldPosition.relative(output.getOpposite()));
            if (source != null) {
                for (int i = 0; i < source.getContainerSize(); i++) {
                    ItemStack stack = source.getItem(i);
                    if (!stack.isEmpty()) {
                        cargo = stack.copyWithCount(1);
                        entrySide = output.getOpposite();
                        source.setItem(i, stack.copyWithCount(stack.getCount() - 1));
                        publish(server);
                        break;
                    }
                }
            }
            return;
        }
        BlockPos target = worldPosition.relative(output);
        if (server.getGameTime() < readyAt || !MechanicalPressBlock.active(server, target)) {
            return;
        }
        if (server.getBlockEntity(target) instanceof TransportBlockEntity next) {
            Direction exit = next.getBlockState().getOptionalValue(TransportBlock.FACING).orElse(Direction.DOWN);
            // 只由上游主动推送，滑道可接侧向来料，但绝不从侧面抽取。
            if (next.isRemoved() || !next.cargo.isEmpty() || exit == output.getOpposite()) {
                return;
            }
            next.cargo = cargo;
            next.entrySide = output.getOpposite();
            cargo = ItemStack.EMPTY;
            next.publish(server);
            publish(server);
            return;
        }
        Container destination = MechanicalPressBlock.inventory(server, target);
        if (destination != null) {
            int slot = findSlot(destination);
            if (slot >= 0) {
                ItemStack replacement = cargo.copyWithCount(destination.getItem(slot).getCount() + 1);
                cargo = ItemStack.EMPTY;
                destination.setItem(slot, replacement);
                publish(server);
            }
        }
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
        readyAt = input.getLongOr("ready_at", 0);
        entrySide = input.read("entry", Direction.CODEC).orElse(Direction.UP);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("cargo", ItemStack.OPTIONAL_CODEC, cargo);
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
