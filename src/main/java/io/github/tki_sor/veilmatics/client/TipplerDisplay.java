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
    private record Roll(float angle,float axisX,float axisZ,float x,float y,float z,float step,int sign,
                        int material,float aboard,float age,int count,int depth,boolean near,PoseStack fixed){}
    private static final ContextKey<Roll> ROLL=new ContextKey<>(Identifier.fromNamespaceAndPath("veilmatics","tippler_roll"));
    private TipplerDisplay(){}
    static void extractCart(MinecartChest cart,MinecartRenderState s){
        var pos=cart.getCurrentBlockPosOrRailBelow();
        for(var f:Direction.Plane.HORIZONTAL) {
            var p=pos.relative(f.getOpposite());
            if(!(cart.level().getBlockEntity(p) instanceof ShuttleDockEntity dock) ||dock.face()!=f
                    ||!dock.tippler.holdsClient(cart)||dock.tippler.sign()==0)continue;
            long now=cart.level().getGameTime();float step=dock.tippler.visualStep(now,s.partialTick);
            float age=dock.tippler.spillAge(now,s.partialTick);
            float aboard=dock.tippler.visibleCargo()+dock.tippler.lastBatch()*(1-RotaryTippler.ease(age/5f));
            s.setRenderData(ROLL,new Roll(-dock.tippler.sign()*RotaryTippler.angle(step),
                    f.getStepX(),f.getStepZ(),(float)(pos.getX()+.5-cart.getX()),
                    (float)(pos.getY()+.51-cart.getY()),(float)(pos.getZ()+.5-cart.getZ()),step,dock.tippler.sign(),
                    dock.tippler.spillMaterial(),aboard,age,dock.tippler.spillSize(),dock.tippler.spillDepth(),s.distanceToCameraSq<=28*28,new PoseStack()));
            return;
        }
    }
    public static void rotateCart(MinecartRenderState s,PoseStack pose){
        Roll r=s.getRenderData(ROLL);if(r==null)return;
        r.fixed().last().set(pose.last());if(r.angle()==0)return;
        pose.translate(r.x(),r.y(),r.z());
        if(r.axisZ()!=0)pose.rotateDegrees(Axis.ZP,r.axisZ()*r.angle());else pose.rotateDegrees(Axis.XP,r.axisX()*r.angle());
        pose.translate(-r.x(),-r.y(),-r.z());
    }

    static boolean drawCartChest(MinecartRenderState s,PoseStack p,SubmitNodeCollector out,int light){
        Roll r=s.getRenderData(ROLL);if(r==null||s.isInvisible)return false;
        // Project gravity onto the actual native chest floor to find the lowest lip,
        // including mirrored cradles, the real wagon heading and a rail's tangent.
        var shell=new org.joml.Matrix4f(p.last().pose()).mul(
                net.minecraft.client.renderer.blockentity.ChestRenderer.modelTransformation(Direction.NORTH).getMatrix());
        var down=r.fixed().last().pose().transformDirection(0,-1,0,new org.joml.Vector3f()).normalize();
        float sx=shell.transformDirection(1,0,0,new org.joml.Vector3f()).normalize().dot(down);
        float sz=shell.transformDirection(0,0,1,new org.joml.Vector3f()).normalize().dot(down);
        float len=(float)Math.hypot(sx,sz);if(len>.01f){sx/=len;sz/=len;}else{sx=0;sz=0;}
        TipplerCargoChest.draw(p,out,light,r.step(),r.material(),r.aboard(),sx,sz,r.near());
        if(r.near()&&r.count()>0&&r.age()>=0&&r.age()<22){
            var fixed=r.fixed();fixed.pushPose();fixed.translate(r.x(),r.y(),r.z());
            fixed.rotateDegrees(Axis.YP,(float)Math.toDegrees(Math.atan2(r.axisX(),r.axisZ())));
            fixed.scale(1/16f,1/16f,1/16f);
            var rim=new org.joml.Matrix4f(fixed.last().pose()).invert().mul(shell).transformPosition(
                    (8+7*sx)/16f,10/16f,(8+7*sz)/16f,new org.joml.Vector3f());
            drawSpill(fixed,out,light,r.sign(),r.age(),r.material(),r.count(),r.depth(),rim.x,rim.y,rim.z);
            fixed.popPose();
        }
        return true;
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
        for(int k=1;k<=2;k++)c.block(rail,0,0,-k,1);
        var p=c.pose();p.pushPose();p.rotateDegrees(Axis.YP,180);p.translate(0,-.5,-1);p.scale(1/16f,1/16f,1/16f);
        draw(p,c.out(),light,1,motion);
        p.translate(0,8.16,16+16*offset);
        if(motion>=40&&motion<=62)drawSpill(p,c.out(),light,1,motion-40,0,7,1,-1f,-8.1f,0);
        p.rotateDegrees(Axis.ZP,-RotaryTippler.angle(motion));
        p.pushPose();p.translate(0,-8.16,0);p.rotateDegrees(Axis.YP,90);p.translate(0,0,-16);
        c.out().submitCustomGeometry(p,RenderTypes.entitySolid(LiquidMesh.SPRITE),(pose,mesh)->ShuttleDockRenderer.wagonTub(pose,mesh,light,0));
        p.popPose();p.translate(0,-.9f,0);p.scale(12,12,12);p.translate(-.5f,0,-.5f);
        TipplerCargoChest.draw(p,c.out(),light,motion,0,16*(1-RotaryTippler.ease((motion-40)/5)),-1,0,true);
        p.popPose();
    }
    static void draw(PoseStack p,SubmitNodeCollector out,int light,int sign,float tick) {
        draw(p,out,light,sign,tick,true,tick-40,0,5,1,tick>40?16:0,16);
    }
    static void draw(PoseStack p,SubmitNodeCollector out,int light,int sign,float tick,boolean near,float spillAge,int material,int count,int depth,int stock,int pulse) {
        out.submitCustomGeometry(p,RenderTypes.entitySolid(LiquidMesh.SPRITE),(base,mesh)->{
            PoseStack draw=new PoseStack();draw.last().set(base);emit(draw,mesh,light,sign,tick,near,spillAge,material,count,depth,stock,pulse);
        });
    }
    private record V(float x,float y,float z,float nx,float ny,float nz,int rgba){}
    private static final V[] RIMS=rim(true), DISTANT_RIMS=rim(false);
    private static V[] rim(boolean near){
        var vertices=new java.util.ArrayList<V>();
        for(int end:new int[]{-1,1})for(int i=0;i<16;i++){
            float a=(float)Math.toRadians(i*22.5),z=end*RotaryTippler.RING_STATION;
            solid(vertices,a,-2.5f,11.15f,z-1.2f,2.5f,13.2f,z+1.2f,i%4==0?BRONZE:STEEL);
            if(!near)continue;
            solid(vertices,a,-2.36f,10.9f,z-RotaryTippler.RING_LIP,2.36f,12.03f,z-1.1f,SHADOW);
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
    private static void emit(PoseStack p,VertexConsumer mesh,int light,int sign,float tick,boolean near,float spillAge,int material,int count,int depth,int stock,int pulse){
        // Entered in station coordinates, sixteen pixels to a metre, track along Z.
        p.pushPose();p.translate(0,8.16,16);
        float angle=-sign*RotaryTippler.angle(tick);
        for(int end:new int[]{-1,1})for(int side:new int[]{-1,1}){
            p.pushPose();p.translate(side*9.5,-10.7,end*RotaryTippler.RING_STATION);
            box(p,mesh,light,-3.3f,-4,-2.1f,3.3f,0,2.1f,SHADOW);
            p.rotateDegrees(Axis.ZP,-angle*3);
            box(p,mesh,light,-2.6f,-2.3f,-1.7f,2.6f,2.3f,1.7f,STEEL);
            box(p,mesh,light,-1.1f,-2.55f,-1.85f,1.1f,2.55f,1.85f,LIGHT);
            p.popPose();
        }
        // Low receiving apron: a rigid plate, two short wear edges and a clear drop.
        p.pushPose();p.translate(sign*5.8f,-12.8f,0);p.rotateDegrees(Axis.ZP,-sign*18);
        box(p,mesh,light,-8.95f,-.65f,-4.6f,8.95f,0,4.6f,STEEL);
        for(int side:new int[]{-1,1}){
            float z=side*4.55f;
            box(p,mesh,light,-8.95f,-.52f,z-.33f,8.95f,1.15f,z+.33f,SHADOW);
            box(p,mesh,light,-8.95f,1.12f,z-.32f,8.95f,1.39f,z+.32f,MACHINED);
        }
        // Only the receiving edge is polished. The middle stays dark enough to see falling ore.
        box(p,mesh,light,-sign*4.5f-.24f,-.05f,-4.21f,-sign*4.5f+.24f,.09f,4.21f,MACHINED);
        box(p,mesh,light,-2.4f,-1.42f,-4.4f,-1.67f,-.5f,4.4f,INNER);
        box(p,mesh,light,3.1f,-1.42f,-4.4f,3.83f,-.5f,4.4f,INNER);
        p.popPose();
        if(near && (stock>0||count>0)){
            float rim=-8.16f-16*depth+.26f,cx=sign*16;
            // Render arrivals at the times the visible packet actually reaches the pit.
            float flight=6.4f+3+1.3f*depth;
            float settledParts=spillAge<0?1:RotaryTippler.ease((spillAge-flight+.20f)/Math.max(1.0f,(count-1)*.64f+.35f));
            float settled=Math.max(0,stock-pulse*(1-settledParts));
            box(p,mesh,light,cx-4.75f,rim,-4.6f,cx+4.75f,rim+.14f,4.6f,INNER);
            for(int side:new int[]{-1,1}){float z=side*4.55f;
                box(p,mesh,light,cx-4.75f,rim,z-.24f,cx+4.75f,rim+.64f,z+.24f,STEEL);}
            if(settled>.1f){
                float fullness=1-(float)Math.exp(-settled/14f),h=.3f+2.1f*fullness,width=1.05f+2.6f*fullness;
                int tint=TipplerCargoChest.ore(material);
                box(p,mesh,light,cx-width,rim+.15f,-width*.81f,cx+width,rim+h,width*.81f,tint);
                box(p,mesh,light,cx-width*.6f,rim+h,-width*.47f,cx+width*.54f,rim+h+.35f,width*.5f,tint);
            }
        }
        p.pushPose();p.rotateDegrees(Axis.ZP,angle);
        var pose=p.last();
        for(V v:near?RIMS:DISTANT_RIMS)mesh.addVertex(pose,v.x,v.y,v.z).setColor(v.rgba)
                .setUv(LiquidMesh.WHITE,LiquidMesh.WHITE).setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose,v.nx,v.ny,v.nz);
        for(int end:new int[]{-1,1}){
            float z=end*RotaryTippler.RING_STATION;
            box(p,mesh,light,-8.8f,-9.1f,z-1.12f,8.8f,-7.8f,z+1.12f,SHADOW);
        }
        for(int z:new int[]{-6,-2,2,6}){
            box(p,mesh,light,-7.15f,-8.9f,z-.62f,7.15f,-7.42f,z+.62f,SHADOW);
            box(p,mesh,light,-6.4f,-7.52f,z-.42f,6.4f,-7.21f,z+.42f,STEEL);
        }
        float stroke=Math.min(tick,90-tick);
        float shoeTravel=RotaryTippler.ease(stroke/4),clamp=RotaryTippler.ease((stroke-2)/5);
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
                float shoe=i*(7.65f-1.75f*shoeTravel),high=-5.7f+1.65f*shoeTravel;
                box(p,mesh,light,shoe-.72f,-6.7f,z-.73f,shoe+.72f,high,z+.73f,BRONZE);
                box(p,mesh,light,x-.71f,-6.56f,z-.69f,x+.71f,-.1f,z+.69f,STEEL);
                box(p,mesh,light,x-1.08f,-1,z-1.37f,x+1.08f,.6f,z+1.37f,TOP_EDGE);
                float toe=i*(7.9f-1.05f*clamp),padY=1.16f-1.65f*clamp;
                box(p,mesh,light,Math.min(x,toe)-.58f,padY,z-.8f,Math.max(x,toe)+.58f,padY+1.05f,z+.8f,BRONZE);
                box(p,mesh,light,toe-.59f,padY-.28f,z-.77f,toe+.59f,padY+.2f,z+.77f,INNER);
            }
        }
        p.popPose();
        p.popPose();
    }
    private static void drawSpill(PoseStack frame,SubmitNodeCollector out,int light,int sign,float age,int material,int count,int depth,float rx,float ry,float rz){
        // One finite packet per real receipt. Free fall to the plate, sliding
        // contact, and a second free fall into the physical receiving bay.
        out.submitCustomGeometry(frame,RenderTypes.entitySolid(LiquidMesh.SPRITE),(base,mesh)->{
            PoseStack p=new PoseStack();p.last().set(base);
            float floor=-8.16f-16*depth+.25f, exit=sign*14.18f;
            for(int i=0;i<count;i++){
                float t=age-i*.64f;if(t<0)continue;
                float weight=.56f+(i%3)*.19f;
                // Follow one piece from the transformed mouth to the actual plate and pit.
                // Previously the fall ended at rx and the slide started at clamp(rx,-6,6):
                // on the mirrored wagon that could jump visibly across the impact on one frame.
                float fz=rz+(i%5-2)*.40f, inlet=Math.clamp(sign*rx+.42f+(i%3)*.11f,-2.5f,12.5f)*sign;
                float iz=Math.clamp(fz,-3.54f,3.54f), ez=iz*.65f;
                float impact=-12.8f-(sign*inlet-5.8f)*.325f+weight*.78f;
                float lip=-12.8f-(sign*exit-5.8f)*.325f+weight*.78f;
                float x,y,z;
                if(t<2.5f){
                    float k=t/2.5f;x=rx+(inlet-rx)*k;z=fz+(iz-fz)*k;y=ry+(impact-ry)*k*k;
                }else if(t<6.4f){
                    float k=(t-2.5f)/3.9f;k*=.48f+.52f*k;
                    x=inlet+(exit-inlet)*k;z=iz+(ez-iz)*k;y=impact+(lip-impact)*k;
                }else{
                    float k=(t-6.4f)/(3+1.3f*depth);if(k>=1)continue;
                    x=exit+(sign*16f-exit)*k;z=ez*(1-.18f*k);y=lip+(floor-lip)*k*k;
                }
                p.pushPose();p.translate(x,y,z);p.rotateDegrees(Axis.ZP,sign*(29*i+15*t));
                int tint=TipplerCargoChest.ore(material);
                box(p,mesh,light,-weight,-weight*.74f,-weight*.82f,weight,weight*.74f,weight*.82f,tint);
                box(p,mesh,light,-weight,-weight*.6f,-weight*.4f,-weight*.48f,weight*.65f,weight*.56f,shade(tint));p.popPose();
            }
        });
    }
    private static void box(PoseStack p,VertexConsumer mesh,int light,float x,float y,float z,float X,float Y,float Z,int color){
        LiquidMesh.volume(p.last(),mesh,light,x,y,z,X,Y,Z,color,color,shade(color));
    }
    private static int shade(int c){return 0xff000000|((((c>>>16)&255)*3/5)<<16)|((((c>>>8)&255)*3/5)<<8)|((c&255)*3/5);}
}
