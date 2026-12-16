package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.Deviation;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// Poll two bounded mechanical shafts at 2 Hz. Only the setting, trip and
/// signed needle sweep are public render data; never send counter values.
public final class DeviationRelayEntity extends BlockEntity {
    private Deviation dial = Deviation.DEFAULT;
    private int stamp, sweep, shown = -1, comparator = -1;
    private long movedAt = Long.MIN_VALUE;
    private float previous;
    private boolean primed;

    public DeviationRelayEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.DEVIATION_COIL.get(), pos, state);
    }

    public Deviation dial() { return dial; }
    int strength() { return Math.max(0, comparator); }

    public float needle(long now, float partial) {
        if (movedAt == Long.MIN_VALUE || now - movedAt >= 5 || now < movedAt) return sweep;
        float time = Math.min(1, (now - movedAt + partial) / 5F);
        return previous + (sweep - previous) * time * (2 - time);
    }

    private record Pair(FlapBoardEntity.Reading left, FlapBoardEntity.Reading right) {
        Deviation.Result resolve(Deviation dial, int stamp) {
            return dial.compare(left.series(), left.value(), right.series(), right.value(), stamp);
        }
    }

    private Pair sample(ServerLevel server) {
        var right = getBlockState().getValue(DeviationRelayBlock.FACING).getClockWise();
        return new Pair(FlapBoardEntity.tap(server, worldPosition.relative(right.getOpposite()), dial.page()),
                FlapBoardEntity.tap(server, worldPosition.relative(right), dial.page()));
    }

    Component diagnosis(ServerLevel server) {
        var pair = sample(server);
        var measure = pair.resolve(dial, stamp);
        return DeviationRelayBlock.text("read", pair.left().message(), pair.right().message(),
                DeviationRelayBlock.condition(measure), DeviationRelayBlock.text("flag." + measure.signal()));
    }

    void replace(ServerLevel server, Deviation next) {
        if (!next.equals(dial)) {
            dial = next;
            stamp = 0;
            server.blockEntityChanged(worldPosition);
            refresh(server);
        }
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    void tick(ServerLevel server) {
        refresh(server);
        // Spread long banks of instruments over ten distinct phases.
        int wait = 10 - Math.floorMod(server.getGameTime() - worldPosition.hashCode(), 10);
        server.scheduleTick(worldPosition, getBlockState().getBlock(), wait);
    }

    private void refresh(ServerLevel server) {
        var measure = sample(server).resolve(dial, stamp);
        if (stamp != measure.stamp()) {
            stamp = measure.stamp();
            server.blockEntityChanged(worldPosition);
        }
        sweep = measure.steps();
        var state = getBlockState();
        var relay = (DeviationRelayBlock)state.getBlock();
        var next = state.setValue(DeviationRelayBlock.FLAG, measure.signal());
        int old = comparator;
        comparator = measure.comparator();
        int draw = visual();
        if (state != next) {
            server.setBlock(worldPosition, next, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            relay.notifyPins(server, worldPosition, state, next);
        } else if (draw != shown) {
            server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
        shown = draw;
        if (old != comparator) ComparatorOutput.updateTransport(server, worldPosition, relay);
    }

    private int visual() { return dial.packed() | (sweep + Deviation.STEPS) << 9; }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("dial", dial.packed());
        if (stamp != 0) out.putInt("hold", stamp);
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        int draw = in.getIntOr("face", -1);
        dial = Deviation.read(draw >= 0 ? draw & 511 : in.getIntOr("dial", 0));
        stamp = in.getIntOr("hold", 0);
        if (draw >= 0) {
            long now = level == null ? 0 : level.getGameTime();
            int target = Math.clamp((draw >>> 9) - Deviation.STEPS, -Deviation.STEPS, Deviation.STEPS);
            if (!primed || sweep != target) {
                previous = primed ? needle(now, 0) : target;
                sweep = target;
                movedAt = now;
                primed = true;
            }
        }
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("face", visual());
        return tag;
    }
}
