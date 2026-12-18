package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.resources.Identifier;

/// The crosshead makes one stroke for a paid admission only. Its guides, cylinder,
/// receiver shells and gauge bands stay in the baked chunk model.
final class AirWorksMotion {
    static final Identifier SHEET=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"textures/block/air_works.png");
    private static final KineticSkin COPPER=KineticSkin.cut(4,4,8,8),CROWN=KineticSkin.cut(8,4,12,8),STEEL=KineticSkin.cut(4,12,8,16),
        IRON=KineticSkin.cut(0,12,4,16),EDGE=KineticSkin.cut(12,0,16,4);
    static void draw(PoseStack.Pose fixed,VertexConsumer sink, HydroKinetics.State s){
        var eye=s.eye;int light=s.lightCoords;
        double rad=s.turns*Math.TAU,si=Math.sin(rad),co=Math.cos(rad);float slide=(float)((1-co)*1.08);
        KineticSkin.box(fixed,sink,light,eye,-.67f,-.7f,-2.7f+slide,.67f,.7f,3.55f+slide,STEEL,IRON);
        KineticSkin.box(fixed,sink,light,eye,-1.3f,-1.25f,.12f+slide,1.3f,1.25f,1.15f+slide,CROWN,COPPER);
        if(s.far)return;
        var crank=fixed.copy();crank.rotateDegrees(Axis.ZP,(float)Math.toDegrees(rad));
        var rotEye=new SolidView(co*eye.x()+si*eye.y(),co*eye.y()-si*eye.x(),eye.z());
        KineticSkin.box(crank,sink,light,rotEye,-2.24f,-.59f,-4.5f,2.24f,.59f,-3.05f,EDGE,IRON);
        KineticSkin.box(crank,sink,light,rotEye,1.08f,-.61f,-3.15f,2.03f,.61f,-2.65f,CROWN,COPPER);
        // Connecting rod joins the eccentric to the sliding crosshead. The cylinder wall
        // masks the far end; no plate or facsimile spinning flywheel is needed.
        var rod=fixed.copy();double cx=1.58*co,cy=1.58*si,cz=-2.77,end=.55+slide;
        rod.translate((float)cx,(float)cy,(float)cz);
        float yaw=(float)Math.toDegrees(Math.atan2(-cx,end-cz)),pitch=(float)Math.toDegrees(Math.atan2(cy,Math.hypot(cx,end-cz)));
        rod.rotateDegrees(Axis.YP,yaw);rod.rotateDegrees(Axis.XP,pitch);
        double a=Math.toRadians(yaw),c=Math.cos(a),sine=Math.sin(a);var rEye=eye.relativeTo(cx,cy,cz);
        rEye=new SolidView(c*rEye.x()-sine*rEye.z(),rEye.y(),sine*rEye.x()+c*rEye.z()).pitched(pitch);
        float len=(float)Math.sqrt(cx*cx+cy*cy+(end-cz)*(end-cz));
        KineticSkin.box(rod,sink,light,rEye,-.36f,-.41f,0,.36f,.41f,len,STEEL,IRON);
    }
    private AirWorksMotion(){}
}
