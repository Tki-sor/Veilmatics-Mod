package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.SteamReservoirBlock.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.PressureBank;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// Reserve one paid discrete admission in one physically placed vessel.
/// Isolated pods retain their own stock but can't serve either side.
/// Changes to a layout never repartition a central integer pressure tank.
public final class SteamGallery extends BlockEntity {
    private static final int MAX_INLETS_PER_CYCLE=8;
    PressureBank bank=PressureBank.EMPTY;
    private VoxelPlant.@Nullable Snapshot last;
    private List<BlockPos> pods=List.of(),inlets=List.of();
    private int supplyCursor,intakeCursor;
    private boolean moving;

    public SteamGallery(BlockPos p,BlockState s) {super(ContentRegistry.STEAM_GALLERY.get(),p,s);}
    static @Nullable SteamGallery at(ServerLevel level,BlockPos pos) {
        return TransportBlockEntity.present(level,pos) instanceof SteamGallery be && !be.isRemoved()?be:null;
    }
    static @Nullable SteamGallery core(ServerLevel level,VoxelPlant.Snapshot shape) {
        return shape.formed() && shape.core()!=null?at(level,shape.core()):null;
    }
    private void refresh(VoxelPlant.Snapshot shape) {
        if (last==shape) return;
        pods=shape.parts().values().stream().filter(p->p.role().equals(BANK)).map(VoxelPlant.Part::pos)
                .sorted(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingLong(BlockPos::asLong)).toList();
        inlets=shape.parts().values().stream().filter(p->p.role().equals(IN)).map(VoxelPlant.Part::pos)
                .sorted(Comparator.comparingLong(BlockPos::asLong)).toList();
        last=shape;
    }
    record Stock(int energy,int strokes,int capacity) {}
    Stock stats(ServerLevel level,VoxelPlant.Snapshot shape) {
        refresh(shape);
        int sum=0,n=0;
        for(var pos:pods) {
            var vessel=at(level,pos);
            if(vessel==null) continue;
            n+=vessel.bank.strokes();
            sum+=vessel.bank.energyJ();
        }
        return new Stock(sum,n,pods.size()*PressureBank.SLOTS);
    }
    private void publish(ServerLevel level,PressureBank next) {
        if(bank==next) return;
        boolean lit=next.strokes()>0;
        bank=next;
        setChanged();
        var state=PowerCableBlock.loaded(level,worldPosition);
        if(state!=null && state.getBlock() instanceof Pod && state.getValue(Pod.PRESSURIZED)!=lit)
            level.setBlock(worldPosition,state.setValue(Pod.PRESSURIZED,lit),Block.UPDATE_CLIENTS);
    }
    private static @Nullable Direction face(ServerLevel level,VoxelPlant.Snapshot shape,BlockPos pos,boolean inlet) {
        var state=PowerCableBlock.loaded(level,pos);
        if (state==null || !(state.getBlock() instanceof Port port) || port.intake!=inlet || level.hasNeighborSignal(pos))
            return null;
        var part=shape.parts().get(pos);
        var f=state.getValue(Port.FACING);
        return part!=null && part.exposed(f)?f:null;
    }
    static void charge(ServerLevel level,BlockPos pos) {
        var shape=VoxelPlant.read(level,pos);
        var body=core(level,shape);
        if(body==null || body.moving || !body.getBlockState().getValue(Core.ENABLED)) return;
        if(level.hasNeighborSignal(pos)) {Core.wake(level,pos,20);return;}
        body.refresh(shape);
        if (body.inlets.isEmpty()) return;
        body.moving=true;
        try {
            int examined=Math.min(body.inlets.size(),MAX_INLETS_PER_CYCLE);
            boolean fired=false;
            for (int i=0;i<examined;i++) {
                var candidate=body.inlets.get(body.intakeCursor++%body.inlets.size());
                if(body.intakeCursor>=body.inlets.size()) body.intakeCursor=0;
                var selected=body.room(level);
                if(selected==null) return;
                var direction=face(level,shape,candidate,true);
                if (direction==null) continue;
                // Traverse only real steam fittings. In charge mode the same
                // SteamMain excludes all old and new accumulators as sources.
                var feed=SteamMain.charge(level,candidate,direction);
                if(feed==null) continue;
                var admission=feed.stroke(level,true);
                if(admission.joules==0) continue;
                // Power neighbour updates can remove an assembly synchronously.
                // Never credit another cell or a replacement BE after that.
                if (selected.isRemoved() || core(level,VoxelPlant.read(level,pos))!=body) return;
                selected.publish(level,selected.bank.fill(admission.joules,admission==SteamMain.Admission.WET));
                fired=true;
            }
            if(body.room(level)!=null) Core.wake(level,pos,fired?PressureBank.RECOVERY_TICKS:20);
        } finally { body.moving=false; }
    }
    private @Nullable SteamGallery room(ServerLevel level) {
        for(var pos:pods) {
            var be=at(level,pos);
            if(be!=null && !be.bank.full()) return be;
        }
        return null;
    }

    static SteamMain.Admission offer(ServerLevel level,BlockPos outlet,Direction out,boolean commit) {
        var shape=VoxelPlant.read(level,outlet);
        if (!shape.formed() || face(level,shape,outlet,false)!=out) return SteamMain.Admission.NONE;
        var body=core(level,shape);
        if (body==null || body.moving || level.hasNeighborSignal(body.worldPosition)) return SteamMain.Admission.NONE;
        body.refresh(shape);
        long now=level.getGameTime();
        for (int i=0;i<body.pods.size();i++) {
            int index=(body.supplyCursor+i)%body.pods.size();
            var cell=at(level,body.pods.get(index));
            if(cell==null) continue;
            var existing=cell.bank;
            var state=SteamMain.Admission.of(existing.peek(now),existing.canCondense());
            if (state==SteamMain.Admission.NONE) continue;
            if(commit) {
                body.moving=true;
                try {
                    cell.publish(level,existing.release(now));
                    body.supplyCursor=(index+1)%body.pods.size();
                    Core.wake(level,body.worldPosition,PressureBank.RECOVERY_TICKS);
                } finally {body.moving=false;}
            }
            return state;
        }
        return SteamMain.Admission.NONE;
    }
    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        if(getBlockState().getBlock() instanceof Pod) {
            out.putInt("bank",bank.packed());
            out.putInt("wet",bank.wetMask());
            out.putLong("prior",bank.previous());
            out.putLong("last",bank.latest());
        }
    }
    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        bank=PressureBank.read(in.getIntOr("bank",0),in.getLongOr("prior",PressureBank.NONE),
                in.getLongOr("last",PressureBank.NONE),in.getIntOr("wet",0));
        last=null;
    }
}
