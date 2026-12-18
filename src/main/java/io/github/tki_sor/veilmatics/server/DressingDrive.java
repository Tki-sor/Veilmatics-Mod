package io.github.tki_sor.veilmatics.server;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// A single paid power window covers fixed bays and shared travelling blades.
/// Jobs keep their own paid stock on the table, never in a spare "trolley slot".
public final class DressingDrive extends EnergyBuffer{
    private VoxelPlant.@Nullable Snapshot cached;private List<BlockPos> fixed=List.of(),beds=List.of();
    private List<DressingBridge.Span> lines=List.of();private Set<BlockPos> covered=Set.of();
    private int offset;private long last=Long.MIN_VALUE;
    public DressingDrive(BlockPos p,BlockState s){super(ContentRegistry.DRESSING_DRIVE_ENTITY.get(),p,s);}
    boolean mobileBed(BlockPos p){return covered.contains(p);}
    DressingBridge.@Nullable Span line(BlockPos p){for(var line:lines)if(line.home().equals(p))return line;return null;}
    void rebuild(ServerLevel l,VoxelPlant.Snapshot g){
        cached=g;fixed=g.formed()?DressingMill.fixed(g):List.of();lines=g.formed()?DressingBridge.discover(g):List.of();
        var group=new HashSet<BlockPos>();for(var line:lines)group.addAll(line.bays().values());covered=Set.copyOf(group);
        group.addAll(fixed);beds=group.stream().sorted().toList();if(!beds.isEmpty())l.scheduleTick(worldPosition,getBlockState().getBlock(),1);
    }
    private record Stroke(@Nullable DressingTable table,@Nullable SawTrolley trolley,DressingBridge.@Nullable Span rail,int index,int need){
        boolean stillHere(ServerLevel l){
            return (table==null||!table.isRemoved())&&(trolley==null||(!trolley.isRemoved()&&rail!=null&&rail.pass(l,trolley.at(),index)));
        }
        void work(ServerLevel l,int slice){
            if(table==null){trolley.advance(l,index,slice);return;}
            table.work(l,slice);if(trolley!=null){trolley.cut(l);if(!table.ownsJob())trolley.done();}
        }
    }
    private void queue(ServerLevel l,List<Stroke> jobs,DressingTable b,@Nullable SawTrolley t,DressingBridge.@Nullable Span rail,int i){
        if(!b.prepare(l))return;int due=b.demand();if(due>0)jobs.add(new Stroke(b,t,rail,i,due));
        else{b.finish(l);if(t!=null&&!b.ownsJob())t.done();}
    }
    void cycle(ServerLevel l){
        var g=VoxelPlant.read(l,worldPosition);if(cached!=g)rebuild(l,g);if(beds.isEmpty())return;
        long now=l.getGameTime();if(last!=Long.MIN_VALUE&&now-last<10){l.scheduleTick(worldPosition,getBlockState().getBlock(),(int)Math.max(1,10-(now-last)));return;}
        last=now;boolean stop=SignalLanes.held(l,worldPosition);var ready=new ArrayList<Stroke>();
        for(var p:beds){if(MechanicalPressBlock.active(l,p)&&l.getBlockEntity(p) instanceof DressingTable b)b.dispatch(l);}
        if(!stop){
            for(var p:fixed)if(MechanicalPressBlock.active(l,p)&&l.getBlockEntity(p) instanceof DressingTable b)queue(l,ready,b,null,null,0);
            for(var line:lines){
                if(!MechanicalPressBlock.active(l,line.home())||!(l.getBlockEntity(line.home()) instanceof SawTrolley t))continue;
                int i=t.pick(l,line);if(!SawTrolley.valid(i))continue;
                if(i!=t.at())ready.add(new Stroke(null,t,line,i,t.travelDue()));
                else if(l.getBlockEntity(line.bays().get(i)) instanceof DressingTable b)queue(l,ready,b,t,line,i);
            }
        }
        int want=ready.stream().mapToInt(Stroke::need).sum();
        if(!ready.isEmpty()&&!isRemoved()){
            int stock=joules();if(stock<want){int paid=PowerCableBlock.transfer(l,worldPosition,null,want-stock,want,true);if(paid>0)store(stock+paid);}
            for(int j=0;j<ready.size();j++){var stroke=ready.get((j+offset)%ready.size());
                if(isRemoved()||VoxelPlant.read(l,worldPosition)!=g)break;if(!stroke.stillHere(l))continue;
                int slice=Math.min(stroke.need,Math.ceilDiv(joules(),ready.size()-j));if(slice<=0)continue;
                store(joules()-slice);stroke.work(l,slice);
            }
            offset=(offset+1)%ready.size();
        }
        if(!isRemoved())l.scheduleTick(worldPosition,getBlockState().getBlock(),want>0?10:30);
    }
}
