package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/// A component-built indexing table, not a second passive crafting recipe.
/// Opposed rim supports balance a rotating arm. The shorter side determines the
/// usable radius, and an independent transverse pair carries a four-jaw frame.
final class TurnWork {
    static final String ROLE="index_bearing";
    static final int LIMIT=8,DETENTS=8,THROW_WORK=12_000,EMITTER_WORK=20_000,RIM_WORK=24_000;
    static boolean job(int j){return j==FormedBoring.CRANK||j==FormedBoring.FORGED_CRANK||j==FormedBoring.EMITTER||j==FormedBoring.WHEEL_RIM;}
    static int work(int job){return job==FormedBoring.WHEEL_RIM?RIM_WORK:job==FormedBoring.FORGED_CRANK?10_000:job==FormedBoring.CRANK?THROW_WORK:EMITTER_WORK;}
    static int faces(int job){return job==FormedBoring.WHEEL_RIM?8:job==FormedBoring.EMITTER?4:2;}
    static int tariff(int rx,int rz){return 180+60*(rx+rz);}
    static int next(int job,int work){int interval=work(job)/faces(job);return Math.min(work(job),(1+work/interval)*interval);}
    static int at(int job,int work){return work>=work(job)?0:(work/(work(job)/faces(job)))*(DETENTS/faces(job));}
    // Resolved lazily once from the active item registry, not on every motion tick.
    private static final class Parts{
        static final Item EMITTER=item("resonant_emitter"),STEPPED=item("stepped_shaft"),RING=item("forged_ring");
        static Item item(String path){return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("veilmatics",path)).orElse(Items.AIR);}
    }
    static Item forgedRing(){return Parts.RING;}
    static Item stepped(){return Parts.STEPPED;}
    static Item emitter(){
        // This optional parallel industrial route is absent until the implemented
        // resonant engraving family is installed; it never creates a placeholder item.
        return Parts.EMITTER;
    }
    record Ring(Faceplate.Plan plan,List<Set<BlockPos>> swept,List<Set<BlockPos>> parked){
        static Ring fit(VoxelPlant.Snapshot s,BlockPos bed){
            var plan=Faceplate.read(s,bed);if(plan==null)return null;
            // Precompute each physical detent's swept cells when the structure
            // changes, not for every factory or rotation tick. Ignore the center:
            // the tool retracts to its own central head before indexing.
            var swept=new ArrayList<Set<BlockPos>>(DETENTS);var parked=new ArrayList<Set<BlockPos>>(DETENTS);
            for(int k=0;k<DETENTS;k++){
                var cells=new LinkedHashSet<BlockPos>();
                for(int i=0;i<=12;i++){
                    double t=(k+i/12d)*Math.PI/4;
                    double sn=Math.sin(t),cs=Math.cos(t);
                    for(var arm:plan.axes())trace(cells,bed,arm.x()*cs-arm.z()*sn,arm.x()*sn+arm.z()*cs,true);
                    for(var jaw:plan.singles())trace(cells,bed,jaw.x()*cs-jaw.z()*sn,jaw.x()*sn+jaw.z()*cs,false);
                    if(i==0){var atRest=new HashSet<>(cells);atRest.add(bed.above());parked.add(Set.copyOf(atRest));}
                }
                cells.remove(bed.above());swept.add(Set.copyOf(cells));}
            return new Ring(plan,List.copyOf(swept),List.copyOf(parked));
        }
        int rx(){return plan.rx();}
        int rz(){return plan.rz();}
        private static void trace(Set<BlockPos> out,BlockPos bed,double xReach,double zReach,boolean opposed){
            double reach=Math.hypot(xReach,zReach),dx=xReach/reach,dz=zReach/reach;int steps=(int)Math.ceil(reach*4);
            for(int step=1;step<=steps;step++){
                double r=reach*step/steps;
                for(int sign=opposed?-1:1;sign<=1;sign+=2){
                    double x=r*sign*dx,z=r*sign*dz;
                    // Include a slim but nonzero arm thickness near a cell boundary.
                    for(double off:new double[]{-.095,.095}){
                        int u=(int)Math.floor(.5+x-off*dz),v=(int)Math.floor(.5+z+off*dx);out.add(bed.offset(u,1,v));
                    }
                }
            }
        }
        boolean fits(int job){
            if(job==FormedBoring.WHEEL_RIM)return plan.accepts(1.4)&&forgedRing()!=Items.AIR;
            if(job==FormedBoring.EMITTER)return plan.accepts(.69)&&emitter()!=Items.AIR;
            return job==FormedBoring.CRANK||job==FormedBoring.FORGED_CRANK&&stepped()!=Items.AIR;
        }
        BlockPos obstruction(ServerLevel l,int from){
            for(var p:swept.get(Math.floorMod(from,DETENTS)))
                if(!l.hasChunkAt(p)||!l.getBlockState(p).getCollisionShape(l,p).isEmpty()||!l.getFluidState(p).isEmpty())return p;
            return null;
        }
        int tariff(){return TurnWork.tariff(plan.inertia(),0);}
    }
    private TurnWork(){}
}
