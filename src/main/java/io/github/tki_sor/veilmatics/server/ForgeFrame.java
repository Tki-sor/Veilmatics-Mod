package io.github.tki_sor.veilmatics.server;
import io.github.tki_sor.veilmatics.simulation.CrankTravel;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/// A tup is hung from a travelling hoist rather than merely counted as structural weight.
/// Its swept volume, the actual bearing piers and the two facing tools determine what fits.
public final class ForgeFrame {
    public record Frame(BlockPos head, BlockPos die, Direction out, BlockPos hearth, Direction inlet,
                        List<BlockPos> weights, int lift, int span, boolean ring) {
        public int score(){return weights.size()*lift;}
        public int blow(){return score()*CrankTravel.TOOTH_J;}
        public boolean clear(ServerLevel l) {
            for(var at:weights)for(int d=1;d<=lift;d++){
                var p=at.below(d);if(!l.isLoaded(p)||!l.getBlockState(p).isAir())return false;
            }return true;
        }
        public int[] pose(){
            var members=new HashSet<>(weights);int[] a=new int[2+4*weights.size()];int j=0;a[j++]=lift;a[j++]=ring?1:0;
            for(var w:weights){var v=w.subtract(head);a[j++]=v.getX();a[j++]=v.getY();a[j++]=v.getZ();a[j++]=(members.contains(w.east())?1:0)|(members.contains(w.south())?2:0);}return a;
        }
    }
    private static boolean role(Map<BlockPos,VoxelPlant.Part> m,BlockPos p,String r){var e=m.get(p);return e!=null&&e.role().equals(r);}
    // Roof beams may fork or turn. The hoist must project onto the actual
    // bearing polygon; the empty bounding box supplies no imaginary corner piers.
    private record Foot(int x,int z){}
    private static long cross(Foot a,Foot b,Foot c){return (long)(b.x-a.x)*(c.z-a.z)-(long)(b.z-a.z)*(c.x-a.x);}
    private static int support(Map<BlockPos,VoxelPlant.Part> m,BlockPos core,int floor){
        var searched=new HashSet<BlockPos>();var visit=new ArrayDeque<BlockPos>();var feet=new ArrayList<Foot>();
        visit.add(core);searched.add(core);
        while(!visit.isEmpty()){var p=visit.remove();if(role(m,p,"upright")){
            boolean seated=true;for(int y=p.getY()-1;y>=floor;y--)if(!role(m,new BlockPos(p.getX(),y,p.getZ()),"upright")){seated=false;break;}
            if(seated)feet.add(new Foot(p.getX()-core.getX(),p.getZ()-core.getZ()));
        }
        for(var d:Direction.Plane.HORIZONTAL){var q=p.relative(d);if((role(m,q,"beam")||role(m,q,"upright"))&&searched.add(q))visit.add(q);}}
        if(feet.size()<2)return 0;feet.sort(Comparator.comparingInt(Foot::x).thenComparingInt(Foot::z));var hull=new ArrayList<Foot>();
        for(var x:feet){while(hull.size()>=2&&cross(hull.get(hull.size()-2),hull.getLast(),x)<=0)hull.removeLast();hull.add(x);}
        int lower=hull.size();
        for(int j=feet.size()-2;j>=0;j--){var x=feet.get(j);while(hull.size()>lower&&cross(hull.get(hull.size()-2),hull.getLast(),x)<=0)hull.removeLast();hull.add(x);}
        hull.removeLast();var zero=new Foot(0,0);int x0=0,x1=0,z0=0,z1=0;
        for(int i=0;i<hull.size();i++){var e=hull.get(i);if(cross(e,hull.get((i+1)%hull.size()),zero)<0)return 0;
            x0=Math.min(x0,e.x);x1=Math.max(x1,e.x);z0=Math.min(z0,e.z);z1=Math.max(z1,e.z);}
        if(hull.size()==2){var a=hull.getFirst();var b=hull.getLast();if((long)a.x*b.x+(long)a.z*b.z>=0)return 0;}
        return 1+Math.max(x1-x0,z1-z0);
    }
    private static boolean fuller(Map<BlockPos,VoxelPlant.Part> m,BlockPos die,Direction d){
        var a=m.get(die.relative(d));return a!=null&&a.role().equals("fuller")&&a.state().getValue(ForgeParts.Face.FACING)==d.getOpposite();
    }
    public static @Nullable Frame read(VoxelPlant.Snapshot g){
        var c=g.core();if(c==null)return null;var m=g.parts();var wp=c.below();
        if(!role(m,wp,"weight"))return null;
        var seen=new HashSet<BlockPos>();var open=new ArrayDeque<BlockPos>();seen.add(wp);open.add(wp);
        while(!open.isEmpty()){var p=open.remove();for(var d:Direction.Plane.HORIZONTAL){
            var n=p.relative(d);if(role(m,n,"weight")&&seen.add(n))open.add(n);
        }}
        var weight=seen.stream().sorted(Comparator.comparingLong(BlockPos::asLong)).toList();
        var fireplaces=m.values().stream().filter(k->k.role().equals("hearth")&&k.exposed(k.state().getValue(ForgeParts.Face.FACING))).sorted(Comparator.comparingLong(k->k.pos().asLong())).toList();
        if(fireplaces.isEmpty())return null;
        for(int y=wp.getY()-2;y>=g.bounds().min().getY();y--){var die=new BlockPos(c.getX(),y,c.getZ());var block=m.get(die);
            if(block==null)continue;if(!block.role().equals("anvil"))return null;
            var out=block.state().getValue(ForgeParts.Face.FACING);if(!block.exposed(out))return null;
            int span=support(m,c,y);
            if(span==0)return null;
            for(var w:weight)for(int h=1;h<=wp.getY()-y-1;h++)if(m.containsKey(w.below(h)))return null;
            boolean ring=false;for(var d:List.of(Direction.EAST,Direction.SOUTH))if(fuller(m,die,d)&&fuller(m,die,d.getOpposite()))ring=true;
            var hearth=fireplaces.getFirst();return new Frame(c,die,out,hearth.pos(),hearth.state().getValue(ForgeParts.Face.FACING),weight,wp.getY()-y-1,span,ring);
        }return null;
    }
    private ForgeFrame(){}
}
