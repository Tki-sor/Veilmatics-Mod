package io.github.tki_sor.veilmatics.client;

import java.util.ArrayList;
import java.util.Arrays;
import io.github.tki_sor.veilmatics.server.ArtPressToolBed;
import io.github.tki_sor.veilmatics.server.PortalPressArtProfile;
import io.github.tki_sor.veilmatics.server.PortalPressArtProfile.Group;
import io.github.tki_sor.veilmatics.server.PortalPressArtProfile.Variant;
import io.github.tki_sor.veilmatics.server.PressPortalSketch;
import io.github.tki_sor.veilmatics.server.PortalPressMotion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;

public final class PortalPressArtLineTest {
    private static void check(boolean yes,String msg){if(!yes)throw new AssertionError(msg);}
    private static PressPortalSketch.Shape shape(Direction f,int... active){
        var link=new BlockPos(-7,11,23);var end=link.relative(f.getClockWise(),6);
        var bed=new ArrayList<BlockPos>();var crown=new ArrayList<BlockPos>();var rear=new ArrayList<BlockPos>();
        var seats=new ArrayList<PressPortalSketch.Seat>();
        for(int i=0;i<=6;i++){
            var at=link.relative(f.getClockWise(),i);crown.add(at);bed.add(at.below(4));
            final int col=i;boolean fitted=Arrays.stream(active).anyMatch(slot->slot==col);
            if(fitted)seats.add(new PressPortalSketch.Seat(at.below(3),at.below()));
            for(int d=0;d<5;d++)if(fitted||i==0||i==6||d==0)rear.add(at.below(d).relative(f.getOpposite()));
        }
        return new PressPortalSketch.Shape(link,f,link,end,link.below(4),end.below(4),crown,bed,seats,rear);
    }
    public static void main(String[] args){
        var variant=Variant.THICK_BODY;
        for(var f:Direction.Plane.HORIZONTAL){
            for(var sites:new int[][]{{1},{1,5},{1,3},{0,2,6},{2,6}}){
                var shape=shape(f,sites);
                var result=PortalPressArtGeometry.buildLine(shape,variant,false,sites.length>1?2:0);
                var found=result.slider().fragments().stream().filter(p->p.name().equals("compact_c_press_local_slide_block"))
                    .mapToInt(p->(int)Math.round(p.bounds().center().x())).sorted().toArray();
                check(Arrays.equals(found,sites),"working slides must follow actual die cells");
                for(int mid=0;mid<sites.length;mid++){
                    final double x=sites[mid];var mould=result.upperTools().fragments().stream()
                       .filter(p->p.name().equals(midName(sites,x))).anyMatch(p->Math.abs(p.bounds().center().x()-x)<.01);
                    check(mould,"true under-ram tool type follows fitted station");
                }
                var feet=result.foundation().fragments().stream().filter(p->p.name().equals("line_c_press_continuous_cast_foot"))
                    .findFirst().orElseThrow();
                for(int j=0;j<feet.faces();j++){
                    double xx=feet.position(j,0,0);
                    if(Math.abs(feet.normal(j,0))<.99||xx<=0||xx>=6||Math.abs((xx-Math.floor(xx))-.5)>.00001)continue;
                    check(feet.position(j,0,2)>=.5,"internal front foot must never present an end cap");
                }
            }
        }
        var machine=PortalPressArtProfile.solids(variant);
        for(double down:new double[]{0,.25,.5,.75,1}){
            var bottom=PortalPressMotion.slideBottom(0,2,down);
            var envelope=new AABB(-.3,bottom,-.34375,.3,bottom+.625,.34375);
            for(var p:machine)if(p.group()==Group.GUIDE)check(!p.box().intersects(envelope),"fixed way touches moving envelope");
            // At every pose there is an actual back and side jaw within 0.004
            // blocks of the moving shoe. The front/workpiece throat stays clear.
            for(int sign:new int[]{-1,1}){
                double y=bottom+.34;
                check(machine.stream().anyMatch(p->p.group()==Group.GUIDE&&p.box().contains(sign*.284,y,.347)),"rear keyway");
                check(machine.stream().anyMatch(p->p.group()==Group.GUIDE&&p.box().contains(sign*.304,y,.287)),"side gib");
            }
        }
        // An installed forming die opens a real channel rather than displaying
        // one against the original invisible flat collision.
        for(boolean wide:new boolean[]{false,true}){
            var parts=ArtPressToolBed.profile(wide);
            check(parts.stream().anyMatch(p->p.box().contains(.249,.394,.05)),"both dies support the blank at their shoulders");
            check(parts.stream().anyMatch(p->p.box().contains(0,.394,.05))!=wide,"wide tool has an actual relieved center");
            check(parts.stream().anyMatch(p->p.box().contains(0,.379,.05)),"channel bottom remains solid");
            check(parts.stream().anyMatch(p->p.name().equals("c_press_art_worktable_foot")),"same actual table");
        }
        check(PortalPressArtProfile.solids(variant,false,true,true).stream().noneMatch(s->s.group()==Group.GUIDE),"no floating guides at empty stations");
        System.out.println("A+ actual die/slider/wide-tool topology, gap-preserving end caps, keyed running clearance: passed (4 facings, 5 layouts, 5 stroke samples).");
    }
    private static String midName(int[] sites,double x){
        return sites.length>1&&x==sites[1]?"c_press_local_wide_forming_tool":"compact_c_press_local_flat_upper_die";
    }
}
