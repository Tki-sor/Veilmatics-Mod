package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Builder;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Layer;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Mode;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Plan;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Point;
import net.minecraft.client.renderer.SubmitNodeCollector;

/// Coupling inside the continuous crown, under a real external shaft fitting.
/// It does not add another powered end or take up an empty crown bay.
final class PortalShaftBend {
    private static final double MOUNT_TO_CROWN=1+PortalPressDriveGeometry.WHEEL_OUTWARD;
    private record Metal(int body,int edge,int shaft,int bearing,int bronze,int tooth){}
    private record Models(Plan journal,Plan saddle,Plan pinion,Plan output){}
    private static final Models STEEL=make(new Metal(0xff29414b,0xff607a81,0xff48616b,0xff805d46,0xffb4784c,0xff8ca0a1));
    private static final Models GRAY=make(new Metal(0xff404747,0xff707779,0xff576363,0xff696561,0xff8f8c85,0xffa0a7a7));

    /// Port-local X points out of the installed fitting. Projecting the actual
    /// connection towards the centre of the observed crown selects the gear
    /// shoulder; a mirrored installation does not need a second prefab.
    static int handedness(double fittingAlongCrown,double outwardAlongBack){
        int towardsCrown=fittingAlongCrown<0?1:-1;
        return outwardAlongBack>0?-towardsCrown:towardsCrown;
    }
    static boolean needsBend(double outwardAlongBack){return Math.abs(outwardAlongBack)>.5;}

    static void draw(PoseStack stack,SubmitNodeCollector out,Mode mode,boolean gray,boolean detail,
                     double ceiling,int light,int hand,double incomingAngle){
        var m=gray?GRAY:STEEL;
        stack.pushPose();
        stack.translate(-MOUNT_TO_CROWN,0,0);
        MachineAssemblyView.world(stack,out,m.saddle(),mode,detail,ceiling,light);
        stack.pushPose();
        stack.rotateDegrees(Axis.XP,(float)incomingAngle);
        MachineAssemblyView.world(stack,out,m.journal(),mode,detail,ceiling,light);
        MachineAssemblyView.world(stack,out,m.pinion(),mode,detail,ceiling,light);
        stack.popPose();
        stack.rotateDegrees(Axis.YP,hand*-90f);
        // The keyed common axle follows the actual press phase even when it
        // is held or receives electrical work while the input is stopped.
        stack.rotateDegrees(Axis.XP,(float)outputDegrees(incomingAngle,hand));
        MachineAssemblyView.world(stack,out,m.output(),mode,detail,ceiling,light);
        stack.popPose();
    }
    // Positive world rotation is the same on the rigid crown. The
    // inward-facing bevel changes sign with both the input and the turn.
    static double outputDegrees(double incomingAngle,int hand){return incomingAngle*hand;}

    private static Models make(Metal m){
        var tube=new Builder();
        tube.part("side_drive_journal_to_bearing",Layer.WORKING)
            .tube(m.shaft(),x(.226),x(1.225),.074,.024,12,true,true)
            .tube(m.bearing(),x(.360),x(.428),.098,.075,12,true,true)
            .box(m.edge(),.240,.048,-.021,.516,.084,.021).finish();

        var cradle=new Builder();
        var ribs=cradle.part("fixed_bevel_bearing_saddle",Layer.FRAME);
        ribs.box(m.body(),-.170,-.238,-.204,.256,-.179,.204);
        // Two converging load paths seat the radial forces below the two
        // real shaft axes. The open top leaves the mating teeth visible.
        for(int side:new int[]{-1,1}){
            ribs.beam(m.body(),new Point(-.122,-.209,side*.188),new Point(.205,-.072,side*.155),.073,.076)
                .beam(m.edge(),new Point(.195,-.079,side*.156),new Point(.242,-.032,side*.134),.052,.060);
        }
        ribs.tube(m.bearing(),x(.282),x(.366),.127,.076,12,true,true)
            .tube(m.edge(),x(.347),x(.361),.129,.088,12,true,true).finish();
        return new Models(tube.build(),cradle.build(),pinion(m,"driven_input_bevel",false),
            pinion(m,"keyed_bevel_on_common_axle",true));
    }
    private static Plan pinion(Metal m,String id,boolean output){
        var b=new Builder();
        b.part(id,Layer.WORKING)
            .tube(m.bearing(),x(.172),x(.286),.115,.080,16,true,true)
            .tube(m.shaft(),x(.233),x(.259),.182,.104,16,true,true)
            .tube(m.bronze(),x(.247),x(.283),.219,.168,16,true,true).finish();
        var count=16;
        var teeth=b.detail(id+"_teeth",Layer.WORKING);
        for(int i=0;i<count;i++){
            double a=Math.TAU*(i+(output?.5:0))/count;
            var la=rad(.157,.128,a-.099);var lb=rad(.157,.128,a+.099);
            var ra=rad(.256,.229,a-.087);var rb=rad(.256,.229,a+.087);
            var lc=rad(.171,.112,a-.088);var ld=rad(.171,.112,a+.088);
            var rc=rad(.271,.197,a-.073);var rd=rad(.271,.197,a+.073);
            teeth.quad(m.tooth(),la,lb,rb,ra).quad(m.bearing(),lc,rc,rd,ld)
                 .quad(m.bronze(),la,ra,rc,lc).quad(m.bronze(),lb,ld,rd,rb)
                 .quad(m.edge(),ra,rb,rd,rc).quad(m.shaft(),la,lc,ld,lb);
        }
        teeth.finish();
        return b.build();
    }
    private static Point x(double n){return new Point(n,0,0);}
    private static Point rad(double x,double r,double a){return new Point(x,r*Math.cos(a),r*Math.sin(a));}
}
