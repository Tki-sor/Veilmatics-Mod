package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.simulation.RainDeck.*;

import io.github.tki_sor.veilmatics.simulation.CanopyTrial;
import io.github.tki_sor.veilmatics.simulation.CanopyTrial.Settings;
import io.github.tki_sor.veilmatics.simulation.TowerHead;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/// A survey of the public roof features, taken once when the operator opens
/// the tower. It names neither positions nor neighbouring block types. A
/// partial read is never presented as a hole in somebody's catchment.
public final class RainSurvey {
    private static final int BYTES = 17, STORM = 8, PAUSED = 16;
    private final Settings roof;
    private final boolean signal;
    private final int connected;

    private RainSurvey(Settings roof, boolean signal) {
        this.roof = roof;
        this.signal = signal;
        this.connected = roof.connected();
    }

    public Settings plan() { return roof; }
    public boolean signal() { return signal; }
    public int connected() { return connected; }
    public int working() { return Integer.bitCount(connected & ~roof.covers()); }

    static @Nullable RainSurvey take(ServerLevel level, BlockPos foot, int courses) {
        var pos = foot.above(courses + 1);
        var hub = PowerCableBlock.loaded(level, pos);
        if (hub == null || !(hub.getBlock() instanceof RainCrownBlock)) return null;
        boolean paused = RainCrownBlock.held(level, pos);
        int low = paused || hub.getValue(RainCrownBlock.PHASE) == RainCrownBlock.Phase.SHUT ? HUB : 0;
        int high = 0, covers = 0, missing = 0;
        for (int i = 0; i < AREA; i++) {
            var tile = RainCrownBlock.tile(pos, i);
            var cell = PowerCableBlock.loaded(level, tile);
            if (cell == null) return null;
            int bit = 1 << i;
            if (!RainCrownBlock.openSky(level, tile.above())) covers |= bit;
            if (i == CENTER) continue;
            if (!(cell.getBlock() instanceof RainTroughBlock)) {
                missing |= bit;
                continue;
            }
            switch (cell.getValue(RainTroughBlock.FACING)) {
                case EAST -> low |= bit;
                case SOUTH -> high |= bit;
                case WEST -> { low |= bit; high |= bit; }
                default -> { /* North is zero. */ }
            }
        }
        return new RainSurvey(new Settings(low, high, covers, Settings.seed(courses, 0),
                level.isThundering(), missing), paused);
    }

    void write(FriendlyByteBuf out) {
        out.writeByte(roof.courses() | (roof.storm() ? STORM : 0) | (signal ? PAUSED : 0));
        out.writeInt(roof.low()).writeInt(roof.high()).writeInt(roof.covers()).writeInt(roof.gaps());
    }

    static @Nullable RainSurvey read(@Nullable FriendlyByteBuf in) {
        if (in == null || in.readableBytes() != BYTES) return null;
        int mode = in.readUnsignedByte(), count = mode & 7;
        int low = in.readInt(), high = in.readInt(), covers = in.readInt(), missing = in.readInt();
        if ((mode & ~31) != 0 || count > TowerHead.COURSES
                || ((low | high | covers | missing) & ~CanopyTrial.ALL) != 0
                || (missing & (low | high | HUB)) != 0 || (high & HUB) != 0
                || (mode & PAUSED) != 0 && (low & HUB) == 0) return null;
        return new RainSurvey(new Settings(low, high, covers, Settings.seed(count, 0),
                (mode & STORM) != 0, missing), (mode & PAUSED) != 0);
    }
}
