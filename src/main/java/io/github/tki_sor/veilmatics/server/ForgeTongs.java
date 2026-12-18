package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/// A carriage belongs to the bath's one actual hoist. Track supplies geometry
/// rather than transport ticks: each empty and loaded traverse debits its drive.
public final class ForgeTongs {
    static final String RAIL="quench_rail",PICK="forge_pickup";
    public record Track(BlockPos home,Map<BlockPos,BlockPos> parent,Map<BlockPos,BlockPos> berths){
        static Track build(VoxelPlant.Snapshot s,QuenchFloor.Layout f) {
            var home=f.hook();var parent=new LinkedHashMap<BlockPos,BlockPos>();var todo=new ArrayDeque<BlockPos>();
            parent.put(home,home);todo.add(home);
            while(!todo.isEmpty()){
                var p=todo.removeFirst();
                for(var d:QuenchFloor.SIDES){var next=p.relative(d);if(parent.containsKey(next)||!QuenchFloor.role(s,next,RAIL))continue;
                    var a=s.parts().get(p);var b=s.parts().get(next);
                    if(a==null||!VoxelPlantBlock.structuralJoint(a.state(),d,b.state()))continue;
                    parent.put(next,p);todo.add(next);
                }
            }
            var stops=new LinkedHashMap<BlockPos,BlockPos>();
            for(var b:s.parts().values())if(b.role().equals(PICK)){
                var tip=new BlockPos(b.pos().getX(),home.getY(),b.pos().getZ());int lift=tip.getY()-b.pos().getY();
                if(lift>=1&&lift<=4&&!tip.equals(home)&&parent.containsKey(tip)&&b.exposed(b.state().getValue(QuenchParts.Face.FACING)))stops.put(b.pos(),tip);
            }
            return new Track(home,Map.copyOf(parent),Map.copyOf(stops));
        }
        @Nullable BlockPos forward(BlockPos from,BlockPos to){
            if(!parent.containsKey(from)||!parent.containsKey(to))return null;
            // Travel the cached tree: never jump to the new nearest track after rebuilding it.
            BlockPos last=to,at=to;
            while(!at.equals(from)&&!at.equals(home)){last=at;at=parent.get(at);}
            return at.equals(from)?last:parent.get(from);
        }
        boolean free(ServerLevel l,BlockPos p,BlockPos saddle){
            if(p.equals(home))return true;if(!l.isLoaded(p))return false;
            var low=p.below();if(low.equals(saddle))return true;
            var st=PowerCableBlock.loaded(l,low);return st!=null&&st.getCollisionShape(l,low).isEmpty()&&l.getFluidState(low).isEmpty();
        }
        boolean dropClear(ServerLevel l,BlockPos saddle){
            for(var p=saddle.above();p.getY()<home.getY();p=p.above())if(!l.isLoaded(p)||!l.getBlockState(p).getCollisionShape(l,p).isEmpty()||!l.getFluidState(p).isEmpty())return false;
            return true;
        }
    }

    static final class Travel {
        @Nullable BlockPos at,saddle;
        int cargo,bank;long deadline,lastAsk,spent,loadSteps,emptySteps;
        boolean moving(){return saddle!=null||cargo!=0;}
        private BlockPos where(QuenchBath b){return at==null?b.getBlockPos():at;}
        boolean ask(ServerLevel l,QuenchBath b,Track t,QuenchFloor.Layout f,BlockPos origin,int k,long warmUntil,@Nullable Runnable release){
            var end=t.berths.get(origin);if(end==null||b.activeStock()||cargo!=0||saddle!=null&&!origin.equals(saddle)||SignalLanes.held(l,b.getBlockPos()))return false;
            if(!t.dropClear(l,origin)||!t.parent.containsKey(where(b)))return false;
            if(release==null)return b.permits(l,f,k);
            saddle=origin;lastAsk=l.getGameTime();b.setChanged();
            l.scheduleTick(b.getBlockPos(),b.getBlockState().getBlock(),1);
            if(!where(b).equals(end))return false;
            cargo=k;deadline=warmUntil;release.run();b.setChanged();b.cartChanged(l);return true;
        }
        void advance(ServerLevel l,QuenchBath b,QuenchFloor.Layout f,@Nullable Track t){
            if(!moving()||t==null||SignalLanes.held(l,b.getBlockPos()))return;
            var here=where(b);boolean returning=cargo!=0||l.getGameTime()-lastAsk>40||!t.berths.containsKey(saddle);
            var goal=returning?t.home:t.berths.get(saddle);
            if(here.equals(goal)){
                if(cargo!=0){
                    if(l.getGameTime()<=deadline){
                        if(!b.permits(l,f,cargo))return;
                        int k=cargo;b.immerse(l,f,k,()->{cargo=0;saddle=null;bank=0;});
                    }else{
                        if(!b.coldReturn(l,f,QuenchBath.raw(cargo),()->{cargo=0;saddle=null;bank=0;}))return;
                    }
                    b.setChanged();b.cartChanged(l);
                }else if(returning){saddle=null;bank=0;b.setChanged();b.cartChanged(l);}
                return;
            }
            var next=t.forward(here,goal);if(next==null||next.equals(here)||!t.free(l,next,saddle))return;
            int j=cargo==2?400:200;
            int debit=b.purchase(l,f,j-bank);if(debit<=0)return;bank+=debit;spent+=debit;b.setChanged();
            // A neighbouring power source may have been altered during its real
            // transaction. Keep any paid work, but never jump a newly broken rail.
            if(b.isRemoved()||VoxelPlant.read(l,b.getBlockPos())!=b.shape||bank<j)return;
            bank-=j;at=next;if(cargo==0)emptySteps++;else loadSteps++;b.setChanged();b.cartChanged(l);
        }
        void write(ValueOutput o){if(at!=null)o.putLong("tongs_at",at.asLong());if(saddle!=null)o.putLong("tongs_saddle",saddle.asLong());o.putInt("tongs_stock",cargo);o.putLong("tongs_hot",deadline);o.putLong("tongs_asked",lastAsk);o.putLong("tongs_spent",spent);o.putLong("tongs_empty",emptySteps);o.putLong("tongs_loaded",loadSteps);o.putInt("tongs_lift",bank);}
        void read(ValueInput i){at=i.getLong("tongs_at").isPresent()?BlockPos.of(i.getLongOr("tongs_at",0)):null;saddle=i.getLong("tongs_saddle").isPresent()?BlockPos.of(i.getLongOr("tongs_saddle",0)):null;
            cargo=Math.clamp(i.getIntOr("tongs_stock",0),0,2);deadline=i.getLongOr("tongs_hot",0);lastAsk=i.getLongOr("tongs_asked",0);spent=Math.max(0L,i.getLongOr("tongs_spent",0));loadSteps=Math.max(0L,i.getLongOr("tongs_loaded",0));emptySteps=Math.max(0L,i.getLongOr("tongs_empty",0));bank=Math.clamp(i.getIntOr("tongs_lift",0),0,400);}
    }
    private ForgeTongs(){}
}
