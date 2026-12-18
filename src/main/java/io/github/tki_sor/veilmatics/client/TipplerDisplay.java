package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.RotaryTippler;
import io.github.tki_sor.veilmatics.server.ShuttleDockEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.MinecartRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;

/// The steel rings roll on four paired bearing wheels. The original cart
/// renderer rotates around the same world axis; no stand-in vehicle is drawn.
public final class TipplerDisplay {
    private static final int STEEL=0xff617b7d,SHADOW=0xff243b43,BRONZE=0xffad7850,
            LIGHT=0xffb5aaa0,DARK=0xff23313a,ORE=0xffbc9577,
            MACHINED=0xffadbdba,INNER=0xff192c34,TOP_EDGE=0xff688889;
    private record Roll(float angle,float axisX,float axisZ,float x,float y,float z){}
    private static final ContextKey<Roll> ROLL=new ContextKey<>(Identifier.fromNamespaceAndPath("veilmatics","tippler_roll"));
    private TipplerDisplay(){}
    static void extractCart(MinecartChest cart,MinecartRenderState s){
        var pos=cart.getCurrentBlockPosOrRailBelow();
        for(var f:Direction.Plane.HORIZONTAL) {
            var p=pos.relative(f.getOpposite());
            if(!(cart.level().getBlockEntity(p) instanceof ShuttleDockEntity dock) ||dock.face()!=f
                    ||dock.tippler.cartId()!=cart.getId()||!dock.tippler.attached())continue;
            s.setRenderData(ROLL,new Roll(-dock.tippler.sign()*RotaryTippler.angle(dock.tippler.visualStep(cart.level().getGameTime(),s.partialTick)),
                    f.getStepX(),f.getStepZ(),(float)(pos.getX()+.5-cart.getX()),
                    (float)(pos.getY()+.51-cart.getY()),(float)(pos.getZ()+.5-cart.getZ())));
            return;
        }
    }
    public static void rotateCart(MinecartRenderState s,PoseStack pose){
        Roll r=s.getRenderData(ROLL);if(r==null||r.angle()==0)return;
        pose.translate(r.x(),r.y(),r.z());
        if(r.axisZ()!=0)pose.rotateDegrees(Axis.ZP,r.axisZ()*r.angle());else pose.rotateDegrees(Axis.XP,r.axisX()*r.angle());
        pose.translate(-r.x(),-r.y(),-r.z());
    }

    /// A repeatable demonstration only. The world path always turns the existing minecart entity.
    static void exhibit(io.github.tki_sor.veilmatics.client.processscene.BenchRenderer.Canvas c,float time){
        var reg=io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.TIPPLER_CRADLE;
        var south=Direction.SOUTH;
        float t=time%130, motion=Math.clamp(t-16,0,90);
        float arrive=Math.clamp((16-t)/16,0,1),depart=Math.clamp((t-106)/20,0,1);
        float offset=arrive*arrive*1.35f+depart*depart*1.35f;
        int light=net.minecraft.util.LightCoordsUtil.FULL_BRIGHT;
        var ring=io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.TIPPLER_RING.get().defaultBlockState();
        var rail=net.minecraft.world.level.block.Blocks.RAIL.defaultBlockState();
        c.block(io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.SHUTTLE_DOCK.get().defaultBlockState()
                .setValue(io.github.tki_sor.veilmatics.server.ShuttleDockBlock.FACING,south),0,0,1,1);
        c.block(reg.get().defaultBlockState(),0,-1,0,1);
        c.block(ring,0,-1,1,1);c.block(ring,0,-1,-1,1);
        c.block(io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.TIPPLER_DRIVE.get().defaultBlockState()
                .setValue(io.github.tki_sor.veilmatics.server.TipplerPart.FACE,Direction.WEST),1,-1,0,1);
        c.block(io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.WORKS_CRATE.get().defaultBlockState(),-1,-2,0,1);
        for(int k=0;k<=2;k++)c.block(rail,0,0,-k,1);
        var p=c.pose();p.pushPose();p.rotateDegrees(Axis.YP,180);p.translate(0,-.5,-1);p.scale(1/16f,1/16f,1/16f);
        draw(p,c.out(),light,1,motion);
        p.translate(0,8.16,16+16*offset);p.rotateDegrees(Axis.ZP,-RotaryTippler.angle(motion));
        p.translate(0,-8.16,0);p.rotateDegrees(Axis.YP,90);p.translate(0,0,-16);
        c.out().submitCustomGeometry(p,RenderTypes.entitySolid(LiquidMesh.SPRITE),(pose,mesh)->ShuttleDockRenderer.wagon(pose,mesh,light,0));
        p.popPose();
    }
    static void draw(PoseStack p,SubmitNodeCollector out,int light,int sign,float tick) {
        draw(p,out,light,sign,tick,true,tick-40,0,5,1);
    }
    static void draw(PoseStack p,SubmitNodeCollector out,int light,int sign,float tick,boolean near,float spillAge,int material,int count,int depth) {
        out.submitCustomGeometry(p,RenderTypes.entitySolid(LiquidMesh.SPRITE),(base,mesh)->{
            PoseStack draw=new PoseStack();draw.last().set(base);emit(draw,mesh,light,sign,tick,near,spillAge,material,count,depth);
        });
    }
    private record V(float x,float y,float z,float nx,float ny,float nz,int rgba){}
    private static final V[] RIMS=rim(true), DISTANT_RIMS=rim(false);
    private static V[] rim(boolean near){
        var vertices=new java.util.ArrayList<V>();
        for(int end:new int[]{-1,1})for(int i=0;i<16;i++){
            float a=(float)Math.toRadians(i*22.5),z=end*8.3f;
            solid(vertices,a,-2.5f,11.15f,z-1.2f,2.5f,13.2f,z+1.2f,i%4==0?BRONZE:STEEL);
            if(!near)continue;
            solid(vertices,a,-2.36f,10.9f,z-1.42f,2.36f,12.03f,z-1.1f,SHADOW);
            if(i%2==0)solid(vertices,a,-.8f,12.9f,z-.84f,.8f,13.7f,z+.84f,LIGHT);
        }
        return vertices.toArray(V[]::new);
    }
    private static void solid(java.util.ArrayList<V> out,float a,float x,float y,float z,float X,float Y,float Z,int color){
        float c=(float)Math.cos(a),s=(float)Math.sin(a);
        for(var face:LiquidMesh.FACES)for(int i=0;i<4;i++){
            int bits=face[i];float u=(bits&1)==0?x:X,v=(bits&2)==0?y:Y;
            out.add(new V(u*c-v*s,u*s+v*c,(bits&4)==0?z:Z,face[4]*c-face[5]*s,face[4]*s+face[5]*c,face[6],face[5]<0?shade(color):color));
        }
    }
    private static void emit(PoseStack p,VertexConsumer mesh,int light,int sign,float tick,boolean near,float spillAge,int material,int count,int depth){
        // Entered in station coordinates, sixteen pixels to a metre, track along Z.
        p.pushPose();p.translate(0,8.16,16);
        float angle=-sign*RotaryTippler.angle(tick);
        for(int end:new int[]{-1,1})for(int side:new int[]{-1,1}){
            p.pushPose();p.translate(side*9.5,-10.7,end*8.3);
            box(p,mesh,light,-3.3f,-4,-2.1f,3.3f,0,2.1f,SHADOW);
            p.rotateDegrees(Axis.ZP,-angle*3);
            box(p,mesh,light,-2.6f,-2.3f,-1.7f,2.6f,2.3f,1.7f,STEEL);
            box(p,mesh,light,-1.1f,-2.55f,-1.85f,1.1f,2.55f,1.85f,LIGHT);
            p.popPose();
        }
        // Separate, fixed receiving cheek. Its throat faces the real pit column.
        // All steel stays within the chute space already reserved by the ring.
        p.pushPose();p.translate(sign*14,-12,0);if(sign<0)p.rotateDegrees(Axis.YP,180);
        box(p,mesh,light,-3.4f,-1.6f,-6.6f,3.4f,-.75f,6.6f,INNER);
        p.pushPose();p.rotateDegrees(Axis.ZP,-26);
        box(p,mesh,light,-4.2f,-.8f,-6.5f,3.4f,0,6.5f,STEEL);
        for(int side:new int[]{-1,1}){
            float z=side*6.35f;
            box(p,mesh,light,-4.2f,0,z-.42f,3.4f,2.2f,z+.42f,SHADOW);
            box(p,mesh,light,-4.15f,2.1f,z-.39f,3.33f,2.65f,z+.39f,MACHINED);
        }
        p.popPose();
        box(p,mesh,light,2.2f,-3.3f,-6.9f,3.25f,1,6.9f,STEEL);
        box(p,mesh,light,2.17f,.7f,-6.9f,3.28f,1.3f,6.9f,BRONZE);
        box(p,mesh,light,-2.7f,-3.3f,-6.4f,2.2f,-2.7f,-5.3f,SHADOW);
        box(p,mesh,light,-2.7f,-3.3f,5.3f,2.2f,-2.7f,6.4f,SHADOW);
        p.popPose();
        p.pushPose();p.rotateDegrees(Axis.ZP,angle);
        var pose=p.last();
        for(V v:near?RIMS:DISTANT_RIMS)mesh.addVertex(pose,v.x,v.y,v.z).setColor(v.rgba)
                .setUv(LiquidMesh.WHITE,LiquidMesh.WHITE).setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose,v.nx,v.ny,v.nz);
        for(int end:new int[]{-1,1}){
            float z=end*8.3f;
            box(p,mesh,light,-8.8f,-9.1f,z-1.12f,8.8f,-7.8f,z+1.12f,SHADOW);
        }
        for(int z:new int[]{-6,-2,2,6}){
            box(p,mesh,light,-7.15f,-8.9f,z-.62f,7.15f,-7.42f,z+.62f,SHADOW);
            box(p,mesh,light,-6.4f,-7.52f,z-.42f,6.4f,-7.21f,z+.42f,STEEL);
        }
        float t=Math.clamp(Math.min(tick,90-tick)/10f,0,1);
        float clamp=t*t*(3-2*t);
        for(int i:new int[]{-1,1}) {
            // Track carried by the inner cradle only: the approach rails remain in the world.
            float rail=i*5.4f;
            box(p,mesh,light,rail-.76f,-8.1f,-8,rail+.76f,-7.46f,8,STEEL);
            box(p,mesh,light,rail-.53f,-7.51f,-8,rail+.53f,-6.92f,8,MACHINED);
            for(int j:new int[]{-1,1}){
                float z=5.1f*j,x=i*8.2f;
                box(p,mesh,light,x-1.1f,-8.35f,z-1.64f,x+1.1f,-6.4f,z+1.64f,SHADOW);
                if(!near)continue;
                // The low wheel shoe enters at rail height before the upper dog takes the wagon flange.
                float shoe=i*(7.65f-1.75f*clamp),high=-5.7f+1.65f*clamp;
                box(p,mesh,light,shoe-.72f,-6.7f,z-.73f,shoe+.72f,high,z+.73f,BRONZE);
                box(p,mesh,light,x-.71f,-6.56f,z-.69f,x+.71f,-.1f,z+.69f,STEEL);
                box(p,mesh,light,x-1.08f,-1,z-1.37f,x+1.08f,.6f,z+1.37f,TOP_EDGE);
                float toe=i*(7.9f-1.05f*clamp),padY=1.16f-1.65f*clamp;
                box(p,mesh,light,Math.min(x,toe)-.58f,padY,z-.8f,Math.max(x,toe)+.58f,padY+1.05f,z+.8f,BRONZE);
                box(p,mesh,light,toe-.59f,padY-.28f,z-.77f,toe+.59f,padY+.2f,z+.77f,INNER);
            }
        }
        p.popPose();
        // A short, non-looping fall is keyed to cargo the receiving pit actually accepted.
        // It may finish falling after a power cut, but a stopped gate cannot emit more.
        if(near&&spillAge>=0&&spillAge<22){
            int tint=switch(material){case 1->0xffda9163;case 2->0xffd6b78a;case 3->0xffa9afb1;default->ORE;};
            float endY=-8.16f-16*depth+.25f; // top of actual container at throat.below(depth)
            float duration=9+(depth-1)*2.65f;
            for(int i=0;i<count;i++){
                float flight=(spillAge-i*.67f)/duration;if(flight<0||flight>=1)continue;
                float x=sign*(6.6f+9.2f*flight+(i%3-1)*.82f),y=-3.4f+(endY+3.4f)*flight*flight;
                float z=(i%5-2)*1.33f,weight=.68f+(i%3)*.23f;
                p.pushPose();p.translate(x,y,z);p.rotateDegrees(Axis.ZP,sign*(29*i+45*flight));
                box(p,mesh,light,-weight,-weight*.74f,-weight*.82f,weight,weight*.74f,weight*.82f,tint);
                box(p,mesh,light,-weight,-weight*.6f,-weight*.4f,-weight*.5f,weight*.65f,weight*.56f,shade(tint));
                p.popPose();
            }
        }
        p.popPose();
    }
    private static void box(PoseStack p,VertexConsumer mesh,int light,float x,float y,float z,float X,float Y,float Z,int color){
        LiquidMesh.volume(p.last(),mesh,light,x,y,z,X,Y,Z,color,color,shade(color));
    }
    private static int shade(int c){return 0xff000000|((((c>>>16)&255)*3/5)<<16)|((((c>>>8)&255)*3/5)<<8)|((c&255)*3/5);}
}
