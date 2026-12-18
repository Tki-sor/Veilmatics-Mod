package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.*;

/// A planar load-bearing web can bend around a walkway. Its support shoes need not
/// form a plus sign or coincide with a rectangular bounding box. Assign a shared web
/// to nearby fixtures once per topology, not in a per-table per-tick radius search.
final class Faceplate {
    private static final Map<VoxelPlant.Snapshot,Map<Integer,Map<BlockPos,Plan>>> CACHE=new com.google.common.collect.MapMaker().weakKeys().makeMap();
    private static final Direction[] H={Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST};
    record Jaw(int x,int z) implements Comparable<Jaw>{
        int norm(){return x*x+z*z;}
        double length(){return Math.sqrt(norm());}
        int code(){return pack(x,z);}
        Jaw opposite(){return new Jaw(-x,-z);}
        public int compareTo(Jaw b){int xOrder=Integer.compare(x,b.x);return xOrder!=0?xOrder:Integer.compare(z,b.z);}
    }
    record Plan(int rx,int rz,List<Jaw> axes,List<Jaw> singles,int[] skew,double clearance,int inertia,Set<Jaw> engaged){
        boolean accepts(double radius){return clearance+1.0E-7>=radius;}
    }
    static Plan read(VoxelPlant.Snapshot s,BlockPos bed){
        var planes=CACHE.computeIfAbsent(s,k->new HashMap<>());
        return planes.computeIfAbsent(bed.getY(),y->section(s,y)).get(bed);
    }
    private static boolean support(VoxelPlant.Part p){return p!=null&&("frame".equals(p.role())||"rotary_fixture".equals(p.role())||TurnWork.ROLE.equals(p.role()));}
    private static Map<BlockPos,Plan> section(VoxelPlant.Snapshot shell,int y){
        var dist=new HashMap<BlockPos,Integer>();var owner=new HashMap<BlockPos,BlockPos>();var q=new ArrayDeque<BlockPos>();var order=new ArrayList<BlockPos>();
        for(var part:shell.parts().values())if(part.pos().getY()==y&&"rotary_fixture".equals(part.role())){
            var bed=part.pos();dist.put(bed,0);owner.put(bed,bed);q.add(bed);
        }
        while(!q.isEmpty()){
            var p=q.removeFirst();order.add(p);
            for(var d:H)if(PortalTraverse.joint(shell,p,d)){
                var n=p.relative(d);if(support(shell.parts().get(n))&&dist.putIfAbsent(n,dist.get(p)+1)==null)q.addLast(n);
            }
        }
        var shoes=new HashMap<BlockPos,Set<Jaw>>();var independent=new HashMap<BlockPos,Set<Jaw>>();
        for(var p:order){
            int hops=dist.get(p);if(hops==0)continue;BlockPos keeper=null;boolean tie=false;
            for(var d:H)if(PortalTraverse.joint(shell,p,d)){
                var n=p.relative(d);if(dist.getOrDefault(n,-2)!=hops-1)continue;
                var other=owner.get(n);
                if(other==null||keeper!=null&&!keeper.equals(other)){tie=true;break;}
                keeper=other;
            }
            // A shoe exactly between two connected tables cannot support both.
            if(tie||keeper==null)continue;owner.put(p,keeper);
            if(!TurnWork.ROLE.equals(shell.parts().get(p).role()))continue;
            var offset=new Jaw(p.getX()-keeper.getX(),p.getZ()-keeper.getZ());
            if(offset.norm()>0&&offset.norm()<=TurnWork.LIMIT*TurnWork.LIMIT){
                shoes.computeIfAbsent(keeper,k->new HashSet<>());
                var target=shell.parts().get(p).state().getValue(IndexBearing.SCREW)?independent:shoes;
                target.computeIfAbsent(keeper,k->new HashSet<>()).add(offset);
            }
        }
        var result=new HashMap<BlockPos,Plan>();
        for(var entry:shoes.entrySet()){var plan=balance(entry.getValue(),independent.getOrDefault(entry.getKey(),Set.of()));if(plan!=null)result.put(entry.getKey(),plan);}
        return Map.copyOf(result);
    }
    static Plan balance(Set<Jaw> shoes,Set<Jaw> independents){
        var perRay=new TreeMap<Jaw,Jaw>();var effective=new HashSet<Jaw>();
        for(var j:shoes)if((j.x>0||j.x==0&&j.z>0)&&shoes.contains(j.opposite())){
            var g=gcd(Math.abs(j.x),Math.abs(j.z));var direction=new Jaw(j.x/g,j.z/g);
            perRay.merge(direction,j,(a,b)->a.norm()>=b.norm()?a:b);effective.add(j);effective.add(j.opposite());
        }
        // Opposed arms close together. A screw jaw moves only on its own ray.
        // Select the last real contact on each ray, never invent an opposing jaw.
        var singleRays=new TreeMap<Jaw,Jaw>();
        for(var j:independents){
            int g=gcd(Math.abs(j.x),Math.abs(j.z));var d=new Jaw(j.x/g,j.z/g);
            singleRays.merge(d,j,(a,b)->a.norm()>=b.norm()?a:b);
        }
        for(var it=perRay.entrySet().iterator();it.hasNext();){
            var pair=it.next();var p=pair.getKey();var m=p.opposite();var paired=pair.getValue();
            var plus=singleRays.get(p);var minus=singleRays.get(m);
            boolean extendsPlus=plus!=null&&plus.norm()>paired.norm(),extendsMinus=minus!=null&&minus.norm()>paired.norm();
            if(!extendsPlus&&!extendsMinus){singleRays.remove(p);singleRays.remove(m);continue;}
            // Extend just the actual rail. The unextended half stays at its real
            // supported length, not a duplicate of the new longer screw jaw.
            it.remove();singleRays.put(p,extendsPlus?plus:paired);
            singleRays.put(m,extendsMinus?minus:paired.opposite());
        }
        if(perRay.isEmpty()&&singleRays.isEmpty())return null;
        int rx=0,rz=0,cost=0;var skew=new ArrayList<Integer>();var polygon=new ArrayList<Jaw>();
        for(var axis:perRay.values()){
            if(axis.z==0)rx=axis.x;else if(axis.x==0)rz=axis.z;else skew.add(axis.code());
            cost+=Math.ceil(axis.length());polygon.add(axis);polygon.add(axis.opposite());
        }
        int baseLength=0,sx=0,sz=0;
        for(var j:singleRays.values()){
            effective.add(j);polygon.add(j);skew.add(j.code()|SINGLE);baseLength+=Math.ceil(j.length());sx+=j.x;sz+=j.z;
        }
        double radius=inscribed(polygon);
        // A single screw or three screws on the same side cannot locate this
        // workpiece. There is no automatic opposite arm to hold it in place.
        if(perRay.isEmpty()&&radius<=1.0E-7)return null;
        cost+=(baseLength+1)/2+(int)Math.ceil(Math.hypot(sx,sz)/2d);
        return new Plan(rx,rz,List.copyOf(perRay.values()),List.copyOf(singleRays.values()),skew.stream().mapToInt(Integer::intValue).toArray(),radius,cost,Set.copyOf(effective));
    }
    static final int SINGLE=1<<10;
    static int pack(int x,int z){return ((x+TurnWork.LIMIT)<<5)|(z+TurnWork.LIMIT);}
    static int x(int code){return ((code&1023)>>5)-TurnWork.LIMIT;}
    static int z(int code){return (code&31)-TurnWork.LIMIT;}
    private static int gcd(int a,int b){while(b!=0){int r=a%b;a=b;b=r;}return Math.max(1,a);}
    private static int cross(Jaw a,Jaw b,Jaw c){return (b.x-a.x)*(c.z-a.z)-(b.z-a.z)*(c.x-a.x);}
    private static void append(List<Jaw> hull,Jaw p){while(hull.size()>=2&&cross(hull.get(hull.size()-2),hull.getLast(),p)<=0)hull.removeLast();hull.add(p);}
    private static double inscribed(List<Jaw> p){
        if(p.size()<3)return 0;Collections.sort(p);var top=new ArrayList<Jaw>();var bottom=new ArrayList<Jaw>();
        for(var j:p)append(top,j);for(var j:p.reversed())append(bottom,j);
        top.removeLast();bottom.removeLast();top.addAll(bottom);if(top.size()<3)return 0;
        double min=Double.POSITIVE_INFINITY;
        for(int i=0;i<top.size();i++){
            var a=top.get(i);var b=top.get((i+1)%top.size());
            double side=a.x*b.z-a.z*b.x;
            if(side<=0)return 0; // origin must lie strictly inside the counter-clockwise hull
            min=Math.min(min,side/Math.hypot(b.x-a.x,b.z-a.z));
        }
        return min;
    }
    static int[] checked(int[] raw){
        if(raw.length>196)return new int[0];var seen=new HashSet<Jaw>();
        for(int code:raw){int x=x(code),z=z(code);var value=new Jaw(x,z);
            if(code<0||code>=2048||Math.abs(x)>TurnWork.LIMIT||Math.abs(z)>TurnWork.LIMIT||value.norm()==0||value.norm()>TurnWork.LIMIT*TurnWork.LIMIT||!seen.add(value))return new int[0];
            if((code&SINGLE)==0&&(x<=0||z==0||!seen.add(value.opposite())))return new int[0];}
        return raw;
    }
    private Faceplate(){}
}
