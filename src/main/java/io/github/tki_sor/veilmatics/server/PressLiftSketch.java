package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/// Render-only projection. No inventories or power state are reconstructed
/// from these compact arrays; their values come from the actual route.
public final class PressLiftSketch {
    public static final int VEHICLE=16, HEAD=6, ROLLER=4, MAX=VoxelPlant.PART_LIMIT;
    private static final long MISSING=Long.MIN_VALUE;
    public record Head(BlockPos top,BlockPos base,Direction exposure,int left,int right,int height){}
    public record Roller(BlockPos at,Direction in,Direction out,boolean incoming){}
    public record Steel(List<Head> heads,List<Roller> rollers){
        public Steel{heads=List.copyOf(heads);rollers=List.copyOf(rollers);}
    }
    public static long[] steel(PressTowerLiftPlan plan){
        var heads=new ArrayList<Long>();var docks=new ArrayList<Long>();
        for(var f:plan.flights()){
            heads.add(f.head().asLong());heads.add(f.base().asLong());heads.add((long)f.front().get3DDataValue());
            heads.add((long)f.crossLeft());heads.add((long)f.crossRight());heads.add((long)f.rails().size());
            for(var stop:f.landings())for(int i=0;i<stop.rollers().size();i++){
                var at=stop.rollers().get(i);
                var in=stop.incoming(i);var out=stop.outgoing(i);
                docks.add(at.asLong());docks.add((long)in.get3DDataValue());docks.add((long)out.get3DDataValue());docks.add(stop.inbound()?1L:0L);
            }
        }
        var a=new long[2+heads.size()+docks.size()];a[0]=heads.size()/HEAD;a[1]=docks.size()/ROLLER;
        int i=2;for(var n:heads)a[i++]=n;for(var n:docks)a[i++]=n;
        return a;
    }
    public static Steel steel(long[] a){
        if(a.length<2||a[0]<0||a[1]<0||a[0]+a[1]>MAX||a.length!=2+HEAD*a[0]+ROLLER*a[1])return new Steel(List.of(),List.of());
        var h=new ArrayList<Head>();var r=new ArrayList<Roller>();int i=2;
        while(h.size()<a[0]){
            var x=BlockPos.of(a[i++]);var root=BlockPos.of(a[i++]);var front=direction(a[i++]);
            var left=(int)a[i++];var right=(int)a[i++];var height=(int)a[i++];
            if(front==null||left<0||left>4||right<0||right>4||height<2||height>PressTowerLiftPlan.RAIL_LIMIT)return new Steel(List.of(),List.of());
            h.add(new Head(x,root,front,left,right,height));
        }
        while(r.size()<a[1]){
            var at=BlockPos.of(a[i++]);var in=direction(a[i++]);var out=direction(a[i++]);boolean input=a[i++]!=0;
            if(in==null||out==null||in==out)return new Steel(List.of(),List.of());
            r.add(new Roller(at,in,out,input));
        }
        return new Steel(h,r);
    }
    public static long[] vehicles(List<PressLiftCarriage.Picture> cars){
        long[] a=new long[cars.size()*VEHICLE];int i=0;
        for(var p:cars){
            a[i++]=p.head().asLong();a[i++]=p.facing().get3DDataValue();a[i++]=p.west();a[i++]=p.east();
            a[i++]=p.previousY();a[i++]=p.y();a[i++]=p.woundAt();a[i++]=p.prior()==null?MISSING:p.prior().asLong();
            a[i++]=p.roller()==null?MISSING:p.roller().asLong();a[i++]=p.slide().at();a[i++]=p.item();
            a[i++]=p.slide().prevQ();a[i++]=p.slide().nowQ();a[i++]=p.slide().duration();
            a[i++]=p.phase().ordinal();a[i++]=p.power()==null?-1:p.power().get3DDataValue();
        }
        return a;
    }
    public static List<PressLiftCarriage.Picture> vehicles(long[] a){
        if(a.length%VEHICLE!=0||a.length>VEHICLE*MAX)return List.of();
        var out=new ArrayList<PressLiftCarriage.Picture>();
        for(int i=0;i<a.length;){
            var head=BlockPos.of(a[i++]);var front=direction(a[i++]);var left=(int)a[i++];var right=(int)a[i++];
            var oldY=(int)a[i++];var y=(int)a[i++];var t=a[i++];var old=block(a[i++]);var newPos=block(a[i++]);
            var at=a[i++];var item=(int)a[i++];
            var clock=new PressDockSlide.Pose(Math.clamp((int)a[i++],0,256),Math.clamp((int)a[i++],0,256),at,Math.clamp((int)a[i++],0,64));
            var phase=(int)a[i++];int socket=(int)a[i++];
            var values=PressLiftCarriage.Phase.values();
            if(front==null||left<0||left>4||right<0||right>4||phase<0||phase>=values.length||
                Math.abs((long)y-head.getY()*256L)>PressTowerLiftPlan.RAIL_LIMIT*256L||
                Math.abs((long)oldY-head.getY()*256L)>PressTowerLiftPlan.RAIL_LIMIT*256L)return List.of();
            out.add(new PressLiftCarriage.Picture(head,front,left,right,oldY,y,t,old,newPos,clock,item,values[phase],socket>=0&&socket<6?Direction.from3DDataValue(socket):null));
        }
        return List.copyOf(out);
    }
    private static @Nullable BlockPos block(long v){return v==MISSING?null:BlockPos.of(v);}
    private static @Nullable Direction direction(long d){return d>=2&&d<=5?Direction.from3DDataValue((int)d):null;}
    private PressLiftSketch(){}
}
