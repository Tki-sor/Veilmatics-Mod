package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// A passive request card. No hopper capability, held item, ticker, or second
/// inventory. The only thing persisted and sent to observers is the request.
public final class CraneStopEntity extends BlockEntity {
    private @Nullable Identifier sample;
    private int goal;

    public CraneStopEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.CRANE_STOP_ENTITY.get(), pos, state);
    }

    public @Nullable Item item() {
        return sample == null ? null : BuiltInRegistries.ITEM.getOptional(sample).orElse(Items.AIR);
    }

    public int goal() { return goal; }

    void configure(ServerLevel server, ItemStack held) {
        if (!held.getComponentsPatch().isEmpty()) return;
        sample = held.isEmpty() ? null : BuiltInRegistries.ITEM.getKey(held.getItem());
        goal = held.isEmpty() ? 0 : Math.clamp(held.getCount(), 1, 64);
        server.blockEntityChanged(worldPosition);
        var state = getBlockState();
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    /// Count the exact goods we are allowed to move, not similarly named
    /// enchanted, packaged or labelled stacks. Stop as soon as demand is met.
    int missing(Container bin, ItemStack parcel) {
        int left = goal;
        for (int i = 0; left > 0 && i < bin.getContainerSize(); i++) {
            var held = bin.getItem(i);
            if (ItemStack.isSameItemSameComponents(held, parcel)) left -= held.getCount();
        }
        return Math.max(0, left);
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (sample != null) {
            output.store("request", Identifier.CODEC, sample);
            output.putInt("goal", goal);
        }
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        sample = input.read("request", Identifier.CODEC.orElse(Identifier.withDefaultNamespace("air"))).orElse(null);
        goal = sample == null ? 0 : Math.clamp(input.getIntOr("goal", 1), 1, 64);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        return saveCustomOnly(registries);
    }
}
