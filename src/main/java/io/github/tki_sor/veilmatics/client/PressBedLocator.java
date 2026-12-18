package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.PressBayEntity;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/// Two pop-up side jaws sit just beyond the real tool face. The material
/// owner supplies their orientation and lock state; rendering never claims
/// work and does not search the press to invent another station.
final class PressBedLocator {
    record View(Direction front,double lift){}
    private record Motion(Direction front,boolean raised,double from,double at) {
        double offset(double time){
            // The safe-top signal comes before the first ejection tick.
            // Clear the rim in that one tick so the following plate cannot
            // visually catch on half-raised jaws.
            double step=Math.clamp((time-at)/(raised?2:1),0,1);
            return from+((raised?1:0)-from)*step;
        }
    }
    private static final double RISE=.129;
    private static final AssemblyGeometry.Plan SLEEVES=sleeves(),STOPS=stops();
    private final WeakHashMap<PressBayEntity,Motion> positions=new WeakHashMap<>();

    @Nullable View take(PressBayEntity bed,double time){
        var approach=bed.locatorFeed();
        if(approach==null){positions.remove(bed);return null;}
        // The jaws face the actual arriving blank; their mounting is on
        // the other rim, abreast of the ejection route when the die opens.
        var front=approach.getOpposite();
        boolean raised=bed.locatorRaised();
        var old=positions.get(bed);
        if(old==null||old.front()!=front||time<old.at()){
            old=new Motion(front,raised,raised?1:0,time);
            positions.put(bed,old);
        }else if(old.raised()!=raised){
            double signalled=Math.clamp((double)bed.sampleTick(),old.at(),time);
            old=new Motion(front,raised,old.offset(signalled),signalled);
            positions.put(bed,old);
        }
        return new View(front,RISE*(WorkshopMotion.reduced()?(raised?1:0):old.offset(time)));
    }

    static void draw(@Nullable View view,PoseStack p,SubmitNodeCollector out,int light){
        if(view==null)return;
        p.pushPose();p.translate(.5,0,.5);p.rotateDegrees(Axis.YP,180-view.front().toYRot());
        MachineAssemblyView.world(p,out,SLEEVES,AssemblyGeometry.Mode.FORMED,true,1,light);
        p.translate(0,view.lift(),0);
        MachineAssemblyView.world(p,out,STOPS,AssemblyGeometry.Mode.FORMED,true,1,light);
        p.popPose();
    }

    private static AssemblyGeometry.Plan sleeves(){
        var b=new AssemblyGeometry.Builder();
        var m=b.part("portal_press_positioner_socket",AssemblyGeometry.Layer.WORKING);
        for(double x:new double[]{-.166,.166}){
            m.box(0xff29414b,x-.068,.272,-.438,x+.068,.377,-.344)
             .box(0xff805d46,x-.054,.353,-.429,x+.054,.399,-.356)
             .box(0xff1b2e36,x-.038,.389,-.420,x+.038,.409,-.368);
        }
        m.finish();return PortalPressFinish.bake(b.build());
    }
    private static AssemblyGeometry.Plan stops(){
        var b=new AssemblyGeometry.Builder();
        var m=b.part("portal_press_positioner_jaw",AssemblyGeometry.Layer.WORKING);
        for(double x:new double[]{-.166,.166}){
            m.box(0xff48616b,x-.025,.244,-.408,x+.025,.389,-.380)
             .box(0xffb4784c,x-.041,.370,-.421,x+.041,.424,-.363)
             .box(0xff8ca0a1,x-.039,.401,-.414,x+.039,.432,-.355);
        }
        m.finish();return PortalPressFinish.bake(b.build());
    }
}
