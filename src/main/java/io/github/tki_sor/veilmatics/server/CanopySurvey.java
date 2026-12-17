package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Coppice;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.inventory.SimpleContainerData;
import org.jspecify.annotations.Nullable;

/// Live plot of the mill's connected beds. No world position, chunk tickets,
/// or tree entities. Only an open mill menu owns these sixteen change slots.
public final class CanopySurvey extends SimpleContainerData {
    private static final int MARKER = 0x43;
    private long sampledAt = Long.MIN_VALUE;
    private int program;

    CanopySurvey() {
        super(Coppice.LIMIT);
    }

    void write(FriendlyByteBuf out) {
        out.writeByte(MARKER);
    }

    static boolean present(@Nullable FriendlyByteBuf in) {
        return in != null && in.readableBytes() == 1 && in.readUnsignedByte() == MARKER;
    }

    int read(ServerLevel level, BlockPos site) {
        long now = level.getGameTime();
        if (sampledAt == Long.MIN_VALUE || now < sampledAt || now - sampledAt >= 5) {
            clear();
            sampledAt = now;
            program = CoppiceMillBlock.exposure(level, site, this);
        }
        return program;
    }

    void clear() {
        sampledAt = Long.MIN_VALUE;
        for (int i = 0; i < Coppice.LIMIT; i++) set(i, 0);
    }
}
