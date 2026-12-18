package io.github.tki_sor.veilmatics.server;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;
import static io.github.tki_sor.veilmatics.server.PressHallPlan.*;
public final class PortalPressExpandedClaimTest {
 static void require(boolean b,String msg){if(!b) throw new AssertionError(msg);}
 static void put(Map<BlockPos,PortalPressPlan.Member> cells,BlockPos p,String role){
    cells.put(p,new PortalPressPlan.Member(role,null,0));
 }
 static int bearings=0,cellCases=0,sweeps=0,holes=0;
 static boolean intersects(VoxelShape shape,double x,double y,double z) {
    var q=new AABB(x-.008,y-.008,z-.008,x+.008,y+.008,z+.008);
    return shape.toAabbs().stream().anyMatch(a->a.intersects(q));
 }
 static void one(Direction f,int width,int... active){
    var cells=new HashMap<BlockPos,PortalPressPlan.Member>(); var die=new BlockPos(-37,47,92);
    var axis=f.getClockWise();var back=f.getOpposite();var link=die.above(3);
    Set<Integer> seats=new HashSet<>();for(int x:active)seats.add(x);
    for(int x=0;x<=width;x++){
       var pos=die.relative(axis,x);put(cells,pos.below(),BEAM);put(cells,pos.above(3),BEAM);
       var rear=pos.relative(back);put(cells,rear.above(3),BEAM);
       if(x!=1){put(cells,rear.below(),BEAM);for(int y=0;y<3;y++)put(cells,rear.above(y),COLUMN);}
       if(seats.contains(x)){put(cells,pos,BED);put(cells,pos.above(2),RAM);}
    }
    cells.put(link,new PortalPressPlan.Member(PortalPressPlan.CROWN_LINK,f,0));
    var d=axis.getOpposite(); cells.put(link.relative(d),new PortalPressPlan.Member(ECCENTRIC,d,1<<d.get3DDataValue()));
    var plan=PortalPressPlan.readMembers(cells);
    require(plan.bridges().size()==1&&plan.issues().isEmpty(),"recognition "+f+width+" "+plan.issues());var b=plan.bridges().getFirst();
    var mesh=PressPortalSketch.steel(PressPortalSketch.steel(plan)).getFirst();
    require(PortalPressArtSample.isArtLine(b)&&PortalPressArtSample.isArtLine(mesh),"same casting family");
    require(PortalPressArtSample.wheel(b)==PressFlywheelProfile.THICK_CAST&&PortalPressArtSample.wheel(mesh)==PressFlywheelProfile.THICK_CAST,"same single 1.624 wheel");
    require(b.drives().size()==1&&b.drives().getFirst().port().equals(link.relative(d)),"unchanged drive position");
    require(PortalPressSkin.artDies(plan).size()==active.length&&mesh.seats().size()==active.length,"real count from both ends");
    var tags=PortalPressSkin.sections(plan);
    require(cells.keySet().containsAll(tags.keySet()),"a removed cell cannot own metal");
    var journals=PortalPressFrameProfile.intermediate(b.crown(),link,b.stations().stream().map(p->p.ram().above()).toList());
    for(int x=0;x<=width;x++){
       var p=die.relative(axis,x);var cap=p.above(3);boolean real=seats.contains(x);
       require(tags.containsKey(p.above(2))==real&&PortalPressSkin.artDies(plan).containsKey(p)==real,"fictitious tool at "+x);
       String mask=width==0?"":x==0?"_R":x==width?"_L":"_LR";
       require(tags.get(p.below()).name().equals("ART_FRONT_FOOT"+mask+"_"+f.name().charAt(0)),"actual endcaps");
       if(x!=0){
         var token=tags.get(cap);require(token.name().startsWith(journals.contains(cap)?"ART_BEARING_":real?"ART_FRONT_HEAD_":"VOID_FRONT_HEAD_"),"wrong crown type "+token);
         if(journals.contains(cap)){
            var s=PortalPressSkin.shape(token,Shapes.empty());
            require(intersects(s,.5,.29,.5),"missing cradle");
            require(!intersects(s,.5,.50,.5),"filled axle bore");bearings++;
         }
       }
       if(x==1){ require(!tags.containsKey(p.relative(back))&&!tags.containsKey(p.relative(back).below()),"missing rear pier was fabricated");holes++; }
       if(!real){var v=new AABB(p.getX()+.47,p.getY()+.5,p.getZ()+.47,p.getX()+.53,p.getY()+2.2,p.getZ()+.53);
          for(var a:b.motionFullSweeps(Map.of())){require(!a.box().intersects(v),"ghost moving tool at "+p);sweeps++;}}
       cellCases++;
    }
 }
 public static void main(String[] args) {
   for(var f:Direction.Plane.HORIZONTAL){ one(f,0,0);one(f,2,0);one(f,2,0,2);one(f,3,0,3);one(f,7,0,3,7);one(f,7,0,7); }
   System.out.printf("EXPANDED_CLAIM_PASS rotations=4 cases=24 cells=%d bearingBores=%d rearHoles=%d nonintersectingSweeps=%d%n",cellCases,bearings,holes,sweeps);
 }
}
