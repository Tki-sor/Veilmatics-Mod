package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.TraceRoll;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// No inventory or tick. Only the two spindle flags and a brief cut animation
/// go to passers-by. The two original scans go only to someone editing them.
public final class TapeSplicerEntity extends BlockEntity {
    public static final int STROKE = 14;
    private TraceRoll a = TraceRoll.BLANK, b = TraceRoll.BLANK;
    private int revision;
    private long stroke = -STROKE;

    public TapeSplicerEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.SPLICE_BED.get(), pos, state);
    }

    public long stroke() { return stroke; }
    TraceRoll a() { return a; }
    TraceRoll b() { return b; }
    int revision() { return revision; }
    boolean empty() { return a.blank() && b.blank(); }

    void scan(boolean right, TraceRoll sheet) {
        if (!(level instanceof ServerLevel server) || (right ? b : a).equals(sheet)) return;
        if (right) b = sheet;
        else a = sheet;
        revision++;
        server.blockEntityChanged(worldPosition);
        var state = getBlockState();
        int flags = (a.blank() ? 0 : 1) | (b.blank() ? 0 : 2);
        if (state.getValue(TapeSplicerBlock.SPOOLS) != flags)
            server.setBlock(worldPosition, state.setValue(TapeSplicerBlock.SPOOLS, flags), Block.UPDATE_CLIENTS);
    }

    boolean busy(long now) { return now >= stroke && now - stroke < STROKE; }

    void press(ServerLevel server) {
        stroke = server.getGameTime();
        var state = getBlockState();
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        server.playSound(null, worldPosition, SoundEvents.UI_STONECUTTER_TAKE_RESULT, SoundSource.BLOCKS, .52f, 1.18f);
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (!a.blank()) output.store("a", TraceRollItem.CODEC, a);
        if (!b.blank()) output.store("b", TraceRollItem.CODEC, b);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        a = input.read("a", TraceRollItem.CODEC).orElse(TraceRoll.BLANK);
        b = input.read("b", TraceRollItem.CODEC).orElse(TraceRoll.BLANK);
        stroke = input.getLongOr("stroke", -STROKE);
        revision++;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        if (level != null && busy(level.getGameTime())) tag.putLong("stroke", stroke);
        return tag;
    }
}
