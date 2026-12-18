package io.github.tki_sor.veilmatics.server;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/// Trace actual pitch circles. There is no fluid/energy path down a supporting frame.
/// Ratios use signed powers of three rather than accumulating rounding errors along a loop.
final class GearTrain {
    static final String FAMILY="gear_train", PIN="pinion", LARGE="bull", COLUMN="upright", IN="inlet", OUT="takeoff", SHIFT="dog_clutch", SHEAVE="sheave", TENSION="tension";
    static final int OK=0, NO_WHEELS=1, NO_OUTPUT=2, INTERFERENCE=3, LOCKED=4,BELT_SHORT=5;
    private static final Direction[] LATERAL={Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST};
    record Rotation(int exponent,boolean reverse) {
        Rotation mesh(int here,int there){return new Rotation(exponent+(here==3?1:0)-(there==3?1:0),!reverse);}
        // A faster arbor trades tooth force for speed. Existing shop loads take whole 200 J strokes.
        int maxTeeth(){return exponent>=2?0:exponent==1?1:exponent==0?3:5;}
    }
    record Wheel(BlockPos pos,int pitch,Rotation motion){}
    record Layout(int fault,Map<BlockPos,Rotation> driven,List<Wheel> wheels,Set<BlockPos> sweep,
                  Set<BlockPos> pinionsIntoRisers) {
        boolean runs(){return fault==OK;}
    }
    static int pitch(String role){return PIN.equals(role)?1:LARGE.equals(role)?3:0;}
    static boolean pulley(String role){return SHEAVE.equals(role)||TENSION.equals(role);}
    static boolean arbor(String role){return pulley(role)||pitch(role)!=0||IN.equals(role)||OUT.equals(role)||SHIFT.equals(role)||COLUMN.equals(role);}
    static Layout inspect(VoxelPlant.Snapshot shell){
        var seen=new HashMap<BlockPos,Rotation>();var wheels=new ArrayList<Wheel>();var sweep=new HashSet<BlockPos>();
        var rise=new HashSet<BlockPos>();
        var q=new ArrayDeque<BlockPos>();var pieces=shell.parts();var core=shell.core();
        if(core==null)return new Layout(NO_WHEELS,Map.of(),List.of(),Set.of(),Set.of());
        var sheaves=new HashMap<Integer,Map<BlockPos,Boolean>>();
        for(var p:pieces.values())if(pulley(p.role()))sheaves.computeIfAbsent(p.pos().getY(),y->new HashMap<>()).put(p.pos(),TENSION.equals(p.role()));
        var courses=new HashMap<Integer,FlatBelt.Course>();sheaves.forEach((y,shafts)->courses.put(y,FlatBelt.fit(shafts)));
        var activeBelts=new HashSet<Integer>();boolean shortBelt=false;
        q.add(core);seen.put(core,new Rotation(0,false));int problem=OK, outputs=0;
        while(!q.isEmpty()){
            var pos=q.removeFirst();var part=pieces.get(pos);var motion=seen.get(pos);
            var role=part.role();var teeth=pitch(role);if(role.equals(OUT)||role.equals(SHIFT))outputs++;
            for(var d:new Direction[]{Direction.UP,Direction.DOWN}){
                var next=pos.relative(d);var p=pieces.get(next);if(p==null||!arbor(p.role()))continue;
                if(!VoxelPlantBlock.structuralJoint(part.state(),d,p.state())||!GearShiftBlock.connected(part.state(),d)||!GearShiftBlock.connected(p.state(),d.getOpposite()))continue;
                if(!visit(q,seen,next,motion))problem=LOCKED;
                // This is the real traversed vertical axle, not merely a
                // block over the wheel. Capture the joint with the layout.
                else if(d==Direction.UP&&teeth==1&&COLUMN.equals(p.role()))rise.add(pos);
            }
            if(pulley(role)){
                var d=courses.get(pos.getY());
                if(d.tight()&&d.touch().contains(pos)&&activeBelts.add(pos.getY())){
                    for(var target:d.touch())if(!visit(q,seen,target,motion))problem=LOCKED;
                }else if(!d.tight()&&d.corners().size()>1&&d.touch().contains(pos))shortBelt=true;
            }
            if(teeth==0)continue;
            wheels.add(new Wheel(pos,teeth,motion));
            if(teeth==3){
                for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)if(dx!=0||dz!=0){
                    var p=pos.offset(dx,0,dz);sweep.add(p);
                    if(pieces.containsKey(p))problem=INTERFERENCE;
                }
            }
            for(var face:LATERAL)for(int dist=1;dist<=3;dist++){
                var dst=pos.relative(face,dist);var to=pieces.get(dst);if(to==null)continue;
                int other=pitch(to.role());if(other==0||2*dist!=teeth+other)continue;
                if(!visit(q,seen,dst,motion.mesh(teeth,other)))problem=LOCKED;
            }
        }
        // Common framing may also carry a parked spare/change wheel. Its actual mesh still
        // belongs on the machine, but there is no phantom arbor transmitting a rotation to it.
        boolean hasDriveWheels=!wheels.isEmpty()||!activeBelts.isEmpty();
        for(var y:activeBelts)for(var cell:FlatBelt.clearance(courses.get(y))){
            if(pieces.containsKey(cell)||sweep.contains(cell))problem=INTERFERENCE;
            sweep.add(cell);
        }
        for(var part:pieces.values()) {
            int size=pitch(part.role());
            if(pulley(part.role()))wheels.add(new Wheel(part.pos(),TENSION.equals(part.role())?-2:-1,seen.getOrDefault(part.pos(),new Rotation(0,false))));
            if(size>0&&!seen.containsKey(part.pos()))wheels.add(new Wheel(part.pos(),size,new Rotation(0,false)));
        }
        // Two diagonally offset large wheels may overlap without sharing either arbor cell.
        // Only a few nearby candidates are possible; no pairwise scan over the factory.
        for(var wheel:wheels)if(wheel.pitch==3){
            for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++){
                if((x==0&&z==0)||x*x+z*z>=9)continue;
                var at=pieces.get(wheel.pos.offset(x,0,z));if(at==null)continue;int d=pitch(at.role());
                if(d!=0&&4*(x*x+z*z)<(d+3)*(d+3))problem=INTERFERENCE;
            }
        }
        if(problem==OK&&shortBelt&&(!hasDriveWheels||outputs==0))problem=BELT_SHORT;
        if(problem==OK&&!hasDriveWheels)problem=NO_WHEELS;
        if(problem==OK&&outputs==0)problem=NO_OUTPUT;
        wheels.sort(java.util.Comparator.comparing(Wheel::pos));
        return new Layout(problem,Map.copyOf(seen),List.copyOf(wheels),Set.copyOf(sweep),Set.copyOf(rise));
    }
    private static boolean visit(ArrayDeque<BlockPos> queue,HashMap<BlockPos,Rotation> seen,BlockPos next,Rotation requested){
        var prev=seen.putIfAbsent(next,requested);if(prev==null){queue.add(next);return true;}return requested.equals(prev);
    }
    static int[] pose(Layout layout,BlockPos origin){
        int[] newScene=new int[layout.wheels().size()*5];int i=0;
        for(var gear:layout.wheels()){
            var d=gear.pos().subtract(origin);newScene[i++]=d.getX();newScene[i++]=d.getY();newScene[i++]=d.getZ();
            newScene[i++]=gear.pitch()==1&&layout.pinionsIntoRisers().contains(gear.pos())?GearHead.PINION_WITH_RISER:gear.pitch();
            newScene[i++]=layout.driven().containsKey(gear.pos())?(gear.motion().exponent()*2)+(gear.motion().reverse()?1:0):GearHead.STILL_WHEEL;
        }
        return newScene;
    }
    private GearTrain(){}
}
