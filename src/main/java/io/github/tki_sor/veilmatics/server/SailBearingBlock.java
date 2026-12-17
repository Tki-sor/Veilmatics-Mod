package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.SailPlan;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.WeakHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/// A player lays out ribs and panels in a plane. The retaining track remains
/// in that plane, while the driven face sweeps the air immediately in front.
public final class SailBearingBlock extends RidgeTurbineBlock {
    // A 2.5D industrial base can have thousands of unrelated block entities.
    // Sweep intersections only visit actual rotor bearings in nearby loaded chunks.
    private static final WeakHashMap<ServerLevel,Long2ObjectOpenHashMap<LongOpenHashSet>> BY_CHUNK=new WeakHashMap<>();
    static void track(ServerLevel l, BlockPos p, boolean present){
        long section=ChunkPos.containing(p).pack(),key=p.asLong();
        if(present){
            var index=BY_CHUNK.computeIfAbsent(l,unused->new Long2ObjectOpenHashMap<>());
            var entries=index.get(section);if(entries==null){entries=new LongOpenHashSet();index.put(section,entries);}
            entries.add(key);
        }else{
            var index=BY_CHUNK.get(l);if(index==null)return;
            var entries=index.get(section);if(entries!=null&&entries.remove(key)&&entries.isEmpty())index.remove(section);
            if(index.isEmpty())BY_CHUNK.remove(l);
        }
    }
    public SailBearingBlock(Properties p){super(p,false,"sail_bearing");}
    @Override protected boolean observesPlant(){return true;}
    @Override protected void plantChanged(ServerLevel l,BlockPos pos,VoxelPlant.Snapshot s){
        track(l,pos,true);
        if(l.getBlockEntity(pos) instanceof RidgeDrive bearing)bearing.profile(l,s.formed()?unpack(s,pos):SailPlan.EMPTY);
    }
    private static SailPlan unpack(VoxelPlant.Snapshot s,BlockPos pos){
        var part=s.parts().get(pos);if(part==null)return SailPlan.EMPTY;
        Direction rear=part.state().getValue(FACING),right=rear.getClockWise();
        var moves=new Direction[]{right,right.getOpposite(),Direction.UP,Direction.DOWN};
        var seen=new HashSet<BlockPos>();var todo=new ArrayDeque<BlockPos>();todo.add(pos);seen.add(pos);
        long cloth=0,metal=0,weights=0;int fault=0;
        while(!todo.isEmpty()){
            var base=todo.removeFirst();
            for(var side:moves){
                var cell=base.relative(side);if(!seen.add(cell))continue;
                var piece=s.parts().get(cell);if(piece==null)continue;var st=piece.state();
                if(st.getBlock() instanceof SailBearingBlock&&st.getValue(FACING)==rear){fault=2;continue;}
                if(!(st.getBlock() instanceof WindSailBlock sail)||st.getValue(FACING)!=rear)continue;
                int x=(cell.getX()-pos.getX())*right.getStepX()+(cell.getZ()-pos.getZ())*right.getStepZ(),y=cell.getY()-pos.getY();
                long bit=SailPlan.bit(x,y);if(bit==0){fault=Math.max(fault,1);continue;}
                if(sail.trim)weights|=bit;else if(sail.metal)metal|=bit;else cloth|=bit;
                todo.addLast(cell);
            }
        }
        return new SailPlan(cloth,metal,weights,fault);
    }
    static Phase check(ServerLevel l,BlockPos pos,BlockState state){
        if(l.dimension()!=Level.OVERWORLD)return Phase.WORLD;
        if(!highEnough(l,pos))return Phase.HEIGHT;
        if(!WindFarm.seated(l,pos))return Phase.TOWER;
        if(!(l.getBlockEntity(pos) instanceof RidgeDrive b))return Phase.UNLOADED;
        var plan=b.profile();if(plan.fault()==1)return Phase.SPAN_LIMIT;if(plan.fault()==2)return Phase.SHARED_SWEEP;
        if(plan.cells()==0)return Phase.NO_SAILS;if(!plan.balanced())return Phase.UNBALANCED;
        var rear=state.getValue(FACING);var right=rear.getClockWise();
        if(b.checked==l.getGameTime())return b.clearance;
        b.checked=l.getGameTime();var area=pos.relative(rear.getOpposite());
        Phase result=Phase.READY;
        double radius=b.radius();int r=(int)Math.ceil(radius+.5);
        if(!l.isAreaLoaded(area,r))result=Phase.UNLOADED;
        else if(!SkyExposure.above(l,area.above(r)))result=Phase.SKY;
        else if(!ridge(l,pos))result=Phase.RIDGE;
        else {
            var cursor=new BlockPos.MutableBlockPos();
            outer:for(int y=-r;y<=r;y++)for(int x=-r;x<=r;x++)if(SailPlan.swept(radius,x,y)){
                cursor.setWithOffset(area,right.getStepX()*x,y,right.getStepZ()*x);
                if(!l.isEmptyBlock(cursor)){result=Phase.BLOCKED_SWEEP;break outer;}
            }
            if(result==Phase.READY&&overlaps(l,pos,area,rear,radius))result=Phase.SHARED_SWEEP;
        }
        return b.clearance=result;
    }
    /// Check only existing bearings in already-loaded chunks. Neither the
    /// sweep check nor a detached nacelle can force a remote chunk to load.
    private static boolean overlaps(ServerLevel l,BlockPos hub,BlockPos area,Direction rear,double radius){
        var index=BY_CHUNK.get(l);if(index==null)return false;
        int limit=(int)Math.ceil(radius+6);
        for(int cx=SectionPos.blockToSectionCoord(area.getX()-limit);cx<=SectionPos.blockToSectionCoord(area.getX()+limit);cx++)
            for(int cz=SectionPos.blockToSectionCoord(area.getZ()-limit);cz<=SectionPos.blockToSectionCoord(area.getZ()+limit);cz++){
                var cells=index.get(ChunkPos.pack(cx,cz));if(cells==null||l.getChunkSource().getChunkNow(cx,cz)==null)continue;
                for(var it=cells.iterator();it.hasNext();){
                    long key=it.nextLong();if(key==hub.asLong())continue;
                    var e=l.getBlockEntity(BlockPos.of(key));
                    if(!(e instanceof RidgeDrive b)||hub.equals(b.getBlockPos())||!(b.getBlockState().getBlock() instanceof SailBearingBlock)||b.profile().cells()==0)continue;
                    var dir=b.getBlockState().getValue(FACING);var other=b.getBlockPos().relative(dir.getOpposite());
                    double dx=other.getX()-area.getX(),dz=other.getZ()-area.getZ(),dy=other.getY()-area.getY();
                    if(dir.getAxis()==rear.getAxis()){
                        double normal=dx*rear.getStepX()+dz*rear.getStepZ(),separation=radius+b.radius();
                        if(Math.abs(normal)<.1&&dx*dx+dy*dy+dz*dz<separation*separation)return true;
                    }else{
                        double a=Math.abs(dx*dir.getStepX()+dz*dir.getStepZ()),c=Math.abs(dx*rear.getStepX()+dz*rear.getStepZ());
                        if(a<radius&&c<b.radius()&&Math.abs(dy)<Math.sqrt(radius*radius-a*a)+Math.sqrt(b.radius()*b.radius()-c*c))return true;
                    }
                }
            }
        return false;
    }
}
