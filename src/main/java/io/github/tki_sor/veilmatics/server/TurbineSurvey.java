package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.inventory.SimpleContainerData;
import org.jspecify.annotations.Nullable;

/// Live head meters exist only while someone has the exhaust hub open.
/// Rebuilding a bank changes the relative positions, not the menu's size.
public final class TurbineSurvey extends SimpleContainerData {
    private static final int MARKER = 0x54;
    private static final int WORDS = 3;
    private final BlockPos origin;

    TurbineSurvey(BlockPos origin) {
        super(WORDS * ExhaustBank.PART_LIMIT);
        this.origin = origin.immutable();
    }

    void write(FriendlyByteBuf out) {
        out.writeByte(MARKER);
        out.writeBlockPos(origin);
    }

    static @Nullable TurbineSurvey read(@Nullable FriendlyByteBuf in) {
        if (in == null || in.readableBytes() != Long.BYTES + 1 || in.readUnsignedByte() != MARKER) return null;
        return new TurbineSurvey(in.readBlockPos());
    }

    /// A bank spans at most 16 heads and 16 castings. Each signed
    /// displacement fits in a byte; a change of load sends only the last word.
    void sample(ServerLevel level, int index, BlockPos pos) {
        var state = level.getBlockState(pos);
        var inlet = ImpulseTurbineBlock.Phase.DETACHED;
        if(ExhaustBank.trainPort(state)){
            var train=SteamTrainLayout.read(VoxelPlant.read(level,pos));
            if(train!=null)inlet=SteamMain.select(level,train.inlet().pos(),train.inlet().outside()).phase();
        } else if(state.getBlock() instanceof ImpulseTurbineBlock)inlet=ImpulseTurbineBlock.inspect(level,pos,state);
        int i = index * WORDS;
        set(i, (pos.getX() - origin.getX() & 255) | (pos.getZ() - origin.getZ() & 255) << 8);
        set(i + 1, (pos.getY() - origin.getY() & 255) | inlet.ordinal() << 8);
        set(i + 2, PowerCircuit.actualW(level, pos));
    }

    public BlockPos position(int index) {
        int i = index * WORDS;
        return origin.offset((byte) get(i), (byte) get(i + 1), (byte) (get(i) >>> 8));
    }

    public ImpulseTurbineBlock.Phase inlet(int index) {
        return ImpulseTurbineBlock.Phase.read(get(index * WORDS + 1) >>> 8);
    }

    public int watts(int index) { return get(index * WORDS + 2); }
}
