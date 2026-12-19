package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.RotaryTippler;
import java.util.EnumSet;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;

/// An opened insert for a single captive chest, with vanilla dimensions, texture, hinge and UVs.
final class TipplerCargoChest {
    private static final Identifier WOOD=Identifier.withDefaultNamespace("textures/entity/chest/normal.png");
    private static final ModelPart.Cube WALLS=cube(0,19,1,0,1,14,10,14,false),
            COVER=cube(0,0,1,0,0,14,5,14,true), CATCH=cube(0,0,7,-2,14,2,4,1,true);
    private static final int INNER=0xff473321,RAIL=0xffaa804a,STEEL=0xff516b72,BRASS=0xffca9863;
    private static final int[] ORE={0xffbb9980,0xffce8255,0xffdbc38b,0xff9b9fa3,0xff977e6a,0xffa26349};
    private static final float[][] HEAP={{-.29f,-.26f,1.3f},{.23f,.23f,1.7f},{-.22f,.23f,1.5f},{.23f,-.22f,1.25f},{0,0,1.55f},{.06f,.35f,1},{-.31f,.01f,1}};
    private static final float[] WALL_CENTERS={1.53f,14.47f};
    private static final int[] STRAPS={3,11};
    private TipplerCargoChest(){}
    private static ModelPart.Cube cube(int u,int v,int x,int y,int z,int w,int h,int d,boolean top){
        var faces=EnumSet.allOf(Direction.class);if(!top)faces.remove(Direction.UP);
        return new ModelPart.Cube(u,v,x,y,z,w,h,d,0,0,0,false,64,64,faces);
    }
    static int ore(int kind){return ORE[Math.clamp(kind,0,ORE.length-1)];}
    static int dark(int c,float k){return 0xff000000|((int)(((c>>16)&255)*k)<<16)|((int)(((c>>8)&255)*k)<<8)|(int)((c&255)*k);}
    static void draw(PoseStack pose,SubmitNodeCollector out,int light,float step,int material,float aboard,float sideX,float sideZ,boolean near){
        pose.pushPose();pose.mulPose(ChestRenderer.modelTransformation(Direction.NORTH));
        float lid=RotaryTippler.lid(step),reach=RotaryTippler.hook(step);
        out.submitCustomGeometry(pose,RenderTypes.entitySolid(WOOD),(base,mesh)->{
            PoseStack p=new PoseStack();p.last().set(base);
            WALLS.compile(p.last(),mesh,light,OverlayTexture.NO_OVERLAY,-1);
            p.translate(0,9/16f,1/16f);p.rotateDegrees(Axis.XP,-lid);
            COVER.compile(p.last(),mesh,light,OverlayTexture.NO_OVERLAY,-1);
            CATCH.compile(p.last(),mesh,light,OverlayTexture.NO_OVERLAY,-1);
        });
        pose.scale(1/16f,1/16f,1/16f);
        out.submitCustomGeometry(pose,RenderTypes.entitySolid(LiquidMesh.SPRITE),(base,v)->{
            PoseStack p=new PoseStack();p.last().set(base);
            b(p,v,light,1.02f,.3f,1.02f,14.98f,1.15f,14.98f,INNER);
            b(p,v,light,1.02f,1,1.02f,2.07f,9.72f,14.98f,INNER);
            b(p,v,light,13.93f,1,1.02f,14.98f,9.72f,14.98f,INNER);
            b(p,v,light,2.04f,1,1.02f,13.96f,9.72f,2.07f,INNER);
            b(p,v,light,2.04f,1,13.93f,13.96f,9.72f,14.98f,INNER);
            for(float x:WALL_CENTERS)b(p,v,light,x-.51f,9.67f,1.02f,x+.51f,10f,14.98f,RAIL);
            for(float z:WALL_CENTERS)b(p,v,light,2.05f,9.67f,z-.51f,13.95f,10f,z+.51f,RAIL);
            if(near){
                for(int x=4;x<=12;x+=4)b(p,v,light,x,1.15f,2,x+.22f,1.21f,14,0xff322b26);
                // The staple belongs to the body. The vanilla latch above it follows the lid.
                b(p,v,light,7.06f,6.95f,14.94f,8.94f,7.28f,15.27f,STEEL);
            }
            // Alternating leaves on a common pin: fixed knuckles stay on the
            // back wall; narrow copper straps rotate with the cover itself.
            if(near){
                for(int x:STRAPS){
                    b(p,v,light,x-.45f,8.1f,.62f,x+.35f,9.48f,1.44f,STEEL);
                    b(p,v,light,x-.6f,8.78f,.74f,x+1.42f,9.18f,1.26f,0xffb7bcad);
                    p.pushPose();p.translate(0,9,1);p.rotateDegrees(Axis.XP,-lid);
                    b(p,v,light,x+.45f,-.37f,-.35f,x+1.24f,.43f,.41f,BRASS);
                    b(p,v,light,x+.46f,.08f,.25f,x+1.21f,.43f,2.35f,RAIL);p.popPose();
                }
            }
            if(aboard>.01f){
                float fullness=(float)(1-Math.exp(-aboard/12f)),span=1.35f+3.5f*fullness;
                float shift=Math.min(3f,4.9f-span)*RotaryTippler.ease(RotaryTippler.angle(step)/72f);
                float cx=8+sideX*shift,cz=8+sideZ*shift,h=1.2f+4.9f*fullness;
                int tint=ore(material);
                if(aboard>=3)b(p,v,light,cx-span,1.16f,cz-span,cx+span,h,cz+span,dark(tint,.83f));
                int pieces=Math.clamp((int)Math.ceil(aboard),1,near?HEAP.length:3);
                for(int i=0;i<pieces;i++){
                    float[] g=HEAP[i];float a=g[2]*(.72f+.38f*fullness);
                    p.pushPose();p.translate(cx+g[0]*span*2,h-.12f,cz+g[1]*span*2);
                    p.rotateDegrees(Axis.YP,15+i*26);p.rotateDegrees(Axis.ZP,i%2==0?14:-11);
                    b(p,v,light,-a,-.2f,-a*.76f,a,a,a*.76f,i%2==0?tint:dark(tint,.86f));p.popPose();
                }
            }
            // The lid latch and the copper hook follow the same hinge arc.
            float angle=(float)Math.toRadians(lid),sin=(float)Math.sin(angle),cos=(float)Math.cos(angle);
            float targetY=9-1.7f*cos+14.6f*sin,targetZ=1+1.7f*sin+14.6f*cos;
            float py=3.8f,pz=16.3f,bx=13.3f,y=py+(targetY-py)*reach,z=pz+(targetZ-pz)*reach;
            float aim=(float)Math.toDegrees(Math.atan2(z-pz,y-py)),len=(float)Math.hypot(z-pz,y-py);
            if(step>0 && step<90){
                b(p,v,light,bx-.9f,-1.45f,15.8f,bx+.9f,.31f,17.1f,0xff2c4048);
                b(p,v,light,bx-.75f,.25f,15.94f,bx+.71f,4.05f,17f,STEEL);
                b(p,v,light,bx-1.04f,py-.29f,pz-.33f,bx+1.03f,py+.29f,pz+.33f,0xffafbebc);
                p.pushPose();p.translate(bx,py,pz);p.rotateDegrees(Axis.XP,aim);
                b(p,v,light,-.48f,0,-.5f,.48f,Math.max(1.5f,len*.61f),.5f,STEEL);
                if(len>.8f)b(p,v,light,-.30f,.72f,-.32f,.30f,len,.32f,BRASS);
                p.popPose();
                b(p,v,light,bx-.58f,y-.42f,z-.39f,bx+.58f,y+.42f,z+.4f,BRASS);
                if(reach>.01f){
                    float end=bx-5.6f*reach;
                    b(p,v,light,end,y-.35f,z-.4f,bx,y+.20f,z+.21f,STEEL);
                    // The small contrasting toe, not the whole crossbar, picks up the catch.
                    b(p,v,light,end-.23f,y-.44f,z-.45f,end+.56f,y+.26f,z+.23f,BRASS);
                }
            }
            if(near){
                p.pushPose();p.translate(0,9,1);p.rotateDegrees(Axis.XP,-lid);
                // Shadowed, inset inner planks leave the original pale lid rim exposed.
                if(lid>1){
                    for(int board=0;board<3;board++){
                        float x=1.68f+4.26f*board;
                        b(p,v,light,x,-.13f,.58f,x+4.16f,-.04f,13.39f,board==1?0xff775235:0xff69472e);
                    }
                }
                for(int x:STRAPS)b(p,v,light,x,-.25f,.10f,x+.72f,-.14f,13.5f,INNER);
                p.popPose();
            }
        });pose.popPose();
    }
    private static void b(PoseStack p,VertexConsumer v,int l,float x,float y,float z,float X,float Y,float Z,int c){
        LiquidMesh.volume(p.last(),v,l,x,y,z,X,Y,Z,c,dark(c,.91f),dark(c,.65f));
    }
}
