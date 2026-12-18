package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.PressHallPlan.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;

/// Exact C-back survey tests. This does not start a world or claim actual production.
public final class PortalPressPlanTest {
    private static final BlockPos ROOT=BlockPos.ZERO, LINK=ROOT.above(4);
    private static final BlockPos RIGHT=new BlockPos(1,4,0), LEFT=ROOT.west(2), MOVED=ROOT.west(3);
    public static void main(String[] args){
        var a=frame(0,0,0);tool(a,0);
        var single=only(survey(a,Rotation.NONE));
        check(single.drives().equals(List.of(new Drive(RIGHT,Direction.EAST))),"one actual terminal flywheel");
        check(single.stations().size()==1&&single.span()==3&&single.bearingDistance()==0,"one complete self-supporting press");
        check(single.rear().contains(new BlockPos(0,-1,1))&&single.rear().contains(new BlockPos(0,1,1)),
            "actual rear column closes into bed; front has no guide posts");
        near(single.slideAt(0).getXsize(),.60,"normal short slider width");
        near(single.upperAt(single.stations().getFirst(),PressDieWork.FLAT,1).minY,.43,"same material contact plane");

        var b=frame(-4,0,-3,0);tool(b,0);
        var expanded=only(survey(b,Rotation.NONE));
        check(expanded.crown().size()==5&&expanded.stations().size()==1&&expanded.drives().equals(single.drives()),"only real width and rear support added");
        var free=new AABB(new BlockPos(-2,1,0));
        check(expanded.motionFullSweeps(Map.of()).stream().noneMatch(s->s.box().intersects(free)),
              "empty span adds no flying slab");
        near(expanded.slideAt(0).getXsize(),single.slideAt(0).getXsize(),"the short slide never scales with extension");

        var lacking=new LinkedHashMap<>(b);tool(lacking,-2);
        var issue=PortalPressPlan.readMembers(survey(lacking,Rotation.NONE));
        check(only(survey(lacking,Rotation.NONE)).stations().size()==1
                  &&issue.reservedDies().contains(LEFT)
                  &&issue.issueFor(LINK).reason()==PortalPressPlan.Fault.MISSING_GUIDE_BACK,
              "a real ram without its rear guide is diagnosed, not a phantom second machine");

        var c=new LinkedHashMap<>(b);tool(c,-2);guide(c,-2);
        var paired=only(survey(c,Rotation.NONE));
        check(paired.stations().stream().map(Bay::die).toList().equals(List.of(LEFT,ROOT)),
              "the pair uses makers' unequal absolute positions");
        check(paired.rear().contains(LEFT.south().above())&&!paired.rear().contains(LEFT.south()),
              "the supported high rear guide does not fill the actual low feed opening");
        var gap=new AABB(new BlockPos(-1,1,0));
        check(paired.stepSweeps(0,1,Map.of()).stream().noneMatch(s->s.box().intersects(gap)),
              "no shared sliding collision across the actual empty gap");
        var shortMove=paired.stepSweeps(.24,.26,Map.of(LEFT,PressDieWork.CROWN));
        check(shortMove.size()==4&&shortMove.getFirst().id().equals(PortalPressPlan.slideId(LEFT)),
            "each real local slide and upper mold claim independent motion IDs");
        near(shortMove.get(1).box().getXsize(),.875,"the true wide tool is wide along the axis");
        near(shortMove.get(1).box().getZsize(),.50,"the wide tool does not pass into the rear rails");
        check(shortMove.getFirst().box().getYsize()<paired.slideSweep().getYsize(),"short slice doesn't scan whole motion");

        c.remove(LEFT);c.remove(LEFT.above(3));tool(c,-3);
        var moved=only(survey(c,Rotation.NONE));
        check(moved.stations().stream().map(Bay::die).toList().equals(List.of(MOVED,ROOT))
                &&moved.drives().equals(single.drives())&&moved.rightFoot().equals(paired.rightFoot()),"move only the left mechanisms");
        check(moved.motionFullSweeps(Map.of()).stream().noneMatch(q->q.id().equals(PortalPressPlan.crankId(LEFT))),
            "old location loses the real crank");
        tool(c,-1);guide(c,-1);
        check(only(survey(c,Rotation.NONE)).stations().stream().map(Bay::die).toList().equals(List.of(MOVED,ROOT.west(),ROOT)),
              "three unsupported-by-pattern positions without regular spacing");
        tool(c,-4);guide(c,-4);
        var four=PortalPressPlan.readMembers(survey(c,Rotation.NONE));
        check(four.bridges().isEmpty()&&four.reservedDies().size()==4&&
              four.issueFor(LINK).reason()==PortalPressPlan.Fault.EXCESS_DIES,"no silent fallback or cropped fourth die");

        var wrong=new LinkedHashMap<>(b);tool(wrong,-2);guide(wrong,-2);
        wrong.remove(LEFT);wrong.put(LEFT.above(),BED);
        var offHeight=PortalPressPlan.readMembers(survey(wrong,Rotation.NONE));
        check(offHeight.bridges().size()==1&&offHeight.bridges().getFirst().stations().size()==1&&
              offHeight.issueFor(LINK).pos().equals(LEFT),"misleveled added die leaves the working right station");

        var hole=new LinkedHashMap<>(a);var missing=ROOT.south().above();hole.remove(missing);
        var broken=PortalPressPlan.readMembers(survey(hole,Rotation.NONE));
        check(broken.bridges().isEmpty()&&broken.reservedDies().contains(ROOT)
              && broken.issueFor(LINK).pos().equals(missing),"real rear bearing gap is reported");
        var old=new LinkedHashMap<>(b);old.keySet().removeIf(p->p.getZ()==1);
        check(PortalPressPlan.readMembers(survey(old,Rotation.NONE)).issueFor(LINK).reason()==PortalPressPlan.Fault.OPEN_REAR,
            "the old bare portal is not a default C press");
        var lower=new LinkedHashMap<>(b);var base=ROOT.west().below();lower.remove(base);
        check(PortalPressPlan.readMembers(survey(lower,Rotation.NONE)).issueFor(LINK).pos().equals(base),
            "the real continuous bed names a missing member");

        for(var turn:Rotation.values()){
            var rr=only(survey(b,turn));var station=rr.stations().getFirst();
            near(rr.slideAt(0).getXsize(),rr.front().getAxis()==Direction.Axis.Z?.60:11/16d,"true rotation X");
            near(rr.slideAt(0).getZsize(),rr.front().getAxis()==Direction.Axis.Z?11/16d:.60,"true rotation Z");
            check(rr.drives().getFirst().port().equals(RIGHT.rotate(turn)),"input follows actual terminal");
            var head=PortalPressSkin.link(rr.front(),true).toAabbs().stream().map(q->q.move(station.ram().above())).toList();
            for(var q:rr.motionFullSweeps(Map.of(station.die(),PressDieWork.CROWN)))
                if(q.id().equals(PortalPressPlan.crankId(station.die()))||q.id().startsWith("portal_rod_"))
                    check(head.stream().noneMatch(q.box()::intersects),"same true crank and rod clear shaped casting");
        }
        var mirror=new LinkedHashMap<>(a);mirror.remove(RIGHT);mirror.put(LINK.west(),ECCENTRIC);
        check(only(survey(mirror,Rotation.NONE)).drives().equals(List.of(new Drive(LINK.west(),Direction.WEST))),"left drive is real");

        check(!PortalPressPlan.canDiagnose(new VoxelPlant.Snapshot(VoxelPlant.Phase.OFFLINE,LINK,PressHallPlan.FAMILY,
          Map.of(),new VoxelPlant.Bounds(LINK,LINK),Set.of())),"never guess at missing chunks");
        System.out.println("C_PRESS_PLAN_CONTRACT single=true empty_span_no_slide=true two_true_stations=true left_moved=true three_irregular=true fourth_rejected=true physical_guide_required=true back_gap=true four_rotations=true mirrored_actual_drive=true head_clear=true");
    }

    private static Map<BlockPos,String> frame(int lo,int hi,int... feet){
        var a=new LinkedHashMap<BlockPos,String>();
        for(int x=lo;x<=hi;x++){
            a.put(new BlockPos(x,-1,0),BEAM);
            a.put(new BlockPos(x,4,0),x==0?PortalPressPlan.CROWN_LINK:BEAM);
            a.put(new BlockPos(x,4,1),BEAM);
        }
        for(int x:feet){
            a.put(new BlockPos(x,-1,1),BEAM);
            for(int y=0;y<4;y++)a.put(new BlockPos(x,y,1),COLUMN);
        }
        a.put(new BlockPos(hi+1,4,0),ECCENTRIC);
        return a;
    }
    private static void tool(Map<BlockPos,String> a,int x){a.put(new BlockPos(x,0,0),BED);a.put(new BlockPos(x,3,0),RAM);}
    private static void guide(Map<BlockPos,String> a,int x){for(int y=1;y<4;y++)a.put(new BlockPos(x,y,1),COLUMN);}
    private static Map<BlockPos,PortalPressPlan.Member> survey(Map<BlockPos,String> roles,Rotation turn){
        var rotated=new LinkedHashMap<BlockPos,String>();roles.forEach((p,r)->rotated.put(p.rotate(turn),r));
        var cells=new LinkedHashMap<BlockPos,PortalPressPlan.Member>();
        roles.forEach((p,r)->{
            var at=p.rotate(turn);int mask=0;
            for(var f:Direction.values())if(!rotated.containsKey(at.relative(f)))mask|=1<<f.get3DDataValue();
            var face=r.equals(ECCENTRIC)?p.getX()<0?Direction.WEST:Direction.EAST:Direction.NORTH;
            cells.put(at,new PortalPressPlan.Member(r,turn.rotate(face),mask));
        });
        return Map.copyOf(cells);
    }
    private static PortalPressPlan.Bridge only(Map<BlockPos,PortalPressPlan.Member> cells){
        var plan=PortalPressPlan.readMembers(cells);
        check(plan.bridges().size()==1,"expected one real supported C press: "+plan.issues());
        return plan.bridges().getFirst();
    }
    private static void near(double a,double b,String why){check(Math.abs(a-b)<1e-6,why+" "+a+" != "+b);}
    private static void check(boolean yes,String why){if(!yes)throw new AssertionError(why);}
}
