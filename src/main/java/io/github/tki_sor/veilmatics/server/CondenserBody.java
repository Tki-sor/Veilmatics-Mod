package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.SteamCondenserBlock.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/// Hot condensate is never an exposed fluid capability. Every millibucket
/// began as one real wet turbine stroke, changes phase once, and is debited
/// only when a real return line, tank or bucket accepts it.
public final class CondenserBody extends BlockEntity {
    private static final FluidResource WATER = FluidResource.of(Fluids.WATER);
    private static final Direction[] FACES = Direction.values();
    private static final int MAX = 2_000 + VoxelPlant.PART_LIMIT * 500;
    private int vapor, liquid, cursor;
    private final Clean clean = new Clean();
    private VoxelPlant.@Nullable Snapshot last;
    private List<VoxelPlant.Part> drains = List.of();
    private List<VoxelPlant.Part> fins = List.of();

    public CondenserBody(BlockPos pos, BlockState state) { super(ContentRegistry.CONDENSER_BODY.get(),pos,state); }
    public int hot() { return vapor; }
    public int clean() { return liquid; }
    public int stored() { return vapor + liquid; }
    static int capacity(VoxelPlant.Snapshot shape) { return 2_000 + shape.count(FIN)*500; }

    static @Nullable CondenserBody find(ServerLevel level, VoxelPlant.Snapshot shape) {
        return shape.core() != null && TransportBlockEntity.present(level,shape.core()) instanceof CondenserBody body
                && !body.isRemoved() ? body : null;
    }

    /// A manifold may border multiple receivers. The first live planted
    /// receiver claims a part of this one admission. The returned quantity
    /// is removed from what the old reflux still is allowed to collect.
    static int collect(ServerLevel level, BlockPos turbine, int source) {
        return collect(level,turbine,source,null);
    }

    static int collect(ServerLevel level, BlockPos turbine, int source, @Nullable Direction only) {
        return collect(level,turbine,only,source,true);
    }

    /// Quote or accept at one real exhaust socket. A quote changes no vapor,
    /// no block state, and cannot accidentally wake an isolated condenser.
    static int collect(ServerLevel level, BlockPos turbine, @Nullable Direction only, int source, boolean commit) {
        if (source <= 0 || Transaction.getLifecycle()!=Transaction.Lifecycle.NONE) return 0;
        for (var neighbor : FACES) {
            if(only!=null&&neighbor!=only)continue;
            var pivot = turbine.relative(neighbor);
            var state = PowerCableBlock.loaded(level,pivot);
            if (state == null || !(state.getBlock() instanceof Receiver)
                    || state.getValue(Neck.FACING)!=neighbor.getOpposite() || level.hasNeighborSignal(pivot)) continue;
            var shape = VoxelPlant.read(level,pivot);
            var member = shape.parts().get(pivot);
            var body = shape.formed() && member!=null && member.exposed(neighbor.getOpposite()) ? find(level,shape) : null;
            if (body == null || level.hasNeighborSignal(body.worldPosition)) continue;
            int amount = Math.min(source,capacity(shape)-body.stored());
            if (amount <= 0) continue;
            if (commit) {
                body.vapor += amount;
                body.setChanged();
                Core.wake(level,body.worldPosition);
            }
            return amount;
        }
        return 0;
    }

    private void refresh(VoxelPlant.Snapshot shape) {
        if (last == shape) return;
        last = shape;
        var parts = new ArrayList<>(shape.parts().values());
        parts.sort(java.util.Comparator.comparingLong(p -> p.pos().asLong()));
        drains = parts.stream().filter(p -> p.role().equals(OUT)).toList();
        fins = parts.stream().filter(p -> p.role().equals(FIN)).toList();
    }

    static int cooling(ServerLevel level, VoxelPlant.Snapshot shape) {
        return finsRate(level,shape.bounds(),shape.parts().values(),null);
    }

    static int cooling(ServerLevel level,VoxelPlant.Snapshot shape,Iterable<VoxelPlant.Part> selected){
        return finsRate(level,shape.bounds(),selected,null);
    }

    private record AirPlate(BlockPos pos, int flow) {}

    private static int finsRate(ServerLevel level, VoxelPlant.Bounds bounds,
                                Iterable<VoxelPlant.Part> parts, @Nullable List<AirPlate> warm) {
        int rate = 0;
        for (var part : parts) {
            if (!part.role().equals(FIN)) continue;
            int clear = 0;
            for (var face : FACES) {
                if (!part.exposed(face)) continue;
                if (vents(level,bounds,part.pos(),face) && ++clear == 2) break;
            }
            if (clear > 0) {
                rate += clear*25;
                if (warm!=null) warm.add(new AirPlate(part.pos(),clear*25));
            }
        }
        return rate;
    }

    /// A grille aimed into a blind cavity won't ventilate. Require a real
    /// straight free corridor reaching outside this body; no surrounding load.
    private static boolean vents(ServerLevel level, VoxelPlant.Bounds bounds, BlockPos center, Direction face) {
        var at = center.mutable();
        var lo = bounds.min();
        var hi = bounds.max();
        for (int i=0; i<24; i++) {
            var next = PowerCableBlock.loaded(level,at.move(face));
            if (next == null || !next.isAir()) return false;
            if (at.getX()<lo.getX() || at.getX()>hi.getX() || at.getY()<lo.getY() || at.getY()>hi.getY()
                    || at.getZ()<lo.getZ() || at.getZ()>hi.getZ()) return true;
        }
        return false;
    }

    void run(ServerLevel level, VoxelPlant.Snapshot shape) {
        if (level.hasNeighborSignal(worldPosition) || Transaction.getLifecycle()!=Transaction.Lifecycle.NONE) return;
        refresh(shape);
        if (vapor > 0) {
            var warm = new ArrayList<AirPlate>();
            int chilled = Math.min(vapor,finsRate(level,shape.bounds(),fins,warm));
            if (chilled > 0) {
                vapor -= chilled;
                liquid += chilled;
                setChanged();
                int remaining = chilled;
                for (var p : warm) {
                    Radiator.warm(level,p.pos());
                    remaining -= p.flow();
                    if (remaining <= 0) break;
                }
            }
        }
        if (liquid == 0 || drains.isEmpty()) return;
        for (int index=0;index<drains.size();index++) {
            int slot=(cursor+index)%drains.size();
            var part = drains.get(slot);
            var side = part.state().getValue(Neck.FACING);
            var output = drain(level,part.pos(),side);
            if (output == null || output.owner()!=this) continue;
            var next = part.pos().relative(side);
            if (PowerCableBlock.loaded(level,next) == null) continue;
            try (var tx = Transaction.openRoot()) {
                int max = Math.min(liquid,250);
                int amount = FluidLine.fromPump(level,next,side.getOpposite()).supply(max,tx);
                if (amount == 0) {
                    var cap = level.getCapability(Capabilities.Fluid.BLOCK,next,side.getOpposite());
                    if (cap != null) for (int i=0;i<cap.size() && amount==0;i++) amount=cap.insert(i,WATER,max,tx);
                }
                if (amount<=0 || !output.same() || liquid<amount) continue;
                clean.spend(amount,tx);
                tx.commit();
                cursor=(slot+1)%drains.size();
                break;
            }
        }
    }

    static @Nullable ReturnPort drain(ServerLevel level, BlockPos pos, @Nullable Direction requested) {
        var state = PowerCableBlock.loaded(level,pos);
        if (state == null || !(state.getBlock() instanceof Drain) || level.hasNeighborSignal(pos)) return null;
        var face = state.getValue(Neck.FACING);
        if (requested != null && requested != face) return null;
        var shape = VoxelPlant.read(level,pos);
        var here = shape.parts().get(pos);
        var body = shape.formed() && here!=null && here.exposed(face) ? find(level,shape) : null;
        if (body == null || pos.getY() > body.getBlockPos().getY() || level.hasNeighborSignal(body.worldPosition)) return null;
        return new ReturnPort(level,pos.immutable(),face,body);
    }

    record ReturnPort(ServerLevel level,BlockPos pos,Direction side,CondenserBody owner) implements ResourceHandler<FluidResource> {
        boolean same() {
            var found = drain(level,pos,side);
            return found != null && found.owner==owner;
        }
        @Override public int size() { return 1; }
        @Override public FluidResource getResource(int slot) { return slot==0 && same() && owner.liquid>0 ? WATER : FluidResource.EMPTY; }
        @Override public long getAmountAsLong(int slot) { return slot==0 && same() ? owner.liquid : 0; }
        @Override public long getCapacityAsLong(int slot, FluidResource resource) {
            return isValid(slot,resource) ? Math.max(owner.stored(),capacity(VoxelPlant.read(level,pos))) : 0;
        }
        @Override public boolean isValid(int slot,FluidResource f) { return slot==0 && (f.isEmpty() || f.equals(WATER)) && same(); }
        @Override public int insert(int i,FluidResource f,int quantity,TransactionContext tx) { return 0; }
        @Override public int extract(int i,FluidResource f,int n,TransactionContext tx) {
            TransferPreconditions.checkNonEmptyNonNegative(f,n);
            if (!f.equals(WATER) || !isValid(i,f)) return 0;
            int amount = Math.min(n,owner.liquid);
            owner.clean.spend(amount,tx);
            return amount;
        }
    }

    private final class Clean extends SnapshotJournal<Integer> {
        @Override protected Integer createSnapshot() { return liquid; }
        @Override protected void revertToSnapshot(Integer ext) { liquid=ext; }
        @Override protected void onRootCommit(Integer old) { if (liquid!=old) setChanged(); }
        void spend(int amount, TransactionContext tx) {
            if (amount<=0) return;
            updateSnapshots(tx);
            liquid -= amount;
        }
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        if (vapor>0) out.putInt("warm_condensate",vapor);
        if (liquid>0) out.putInt("cooled_condensate",liquid);
        if (cursor>0) out.putInt("drain_cursor",cursor);
    }
    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        vapor=Math.clamp(in.getIntOr("warm_condensate",0),0,MAX);
        liquid=Math.clamp(in.getIntOr("cooled_condensate",0),0,MAX-vapor);
        cursor=Math.clamp(in.getIntOr("drain_cursor",0),0,VoxelPlant.PART_LIMIT);
        last=null;
    }
}
