package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import io.github.tki_sor.veilmatics.server.WarehouseGate;
import java.util.List;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Only genuine active journeys have a visible loaded trolley. A departure
/// and arrival receipt, not a position packet on every tick, drives the mesh.
@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
public final class WarehouseFlightRenderer implements BlockEntityRenderer<WarehouseGate,WarehouseFlightRenderer.State> {
    private final ItemModelResolver models;
    @SubscribeEvent public static void register(RegisterEvent e){
        e.register(ClientRegistries.BLOCK_ENTITY_RENDERER,ContentRegistry.WAREHOUSE_GATE.getId(),
                ()->(BlockEntityRendererProvider<WarehouseGate,State>)WarehouseFlightRenderer::new);
    }
    private WarehouseFlightRenderer(BlockEntityRendererProvider.Context context){models=context.itemModelResolver();}
    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState item=new ItemStackRenderState();
        Vec3 where=Vec3.ZERO;
        float yaw;
        boolean draw,vertical;
    }
    @Override public State createRenderState(){return new State();}
    @Override public AABB getRenderBoundingBox(WarehouseGate gate){
        var trip=gate.railFlight();
        return trip==null?new AABB(gate.getBlockPos()):trip.bounds();
    }
    @Override public void extractRenderState(WarehouseGate gate,State s,float partial,Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(gate,s,partial,eye,overlay);
        s.draw=false;s.item.clear();
        var level=gate.getLevel();var route=gate.railFlight();
        if(level==null||route==null||!gate.getBlockState().getValue(VoxelPlantBlock.FORMED))return;
        var path=route.points();
        float time=Math.clamp((level.getGameTime()-route.since()+partial)/Math.max(1,route.arrival()-route.since()),0f,1f);
        float speed=time<.13f?time*time/(.26f*.87f):time>.87f?1-(1-time)*(1-time)/(.26f*.87f):(time-.065f)/.87f;
        if(route.output())speed=1-speed;
        double travelled=speed*(path.size()-1);
        int index=Math.min(path.size()-2,(int)travelled);
        var pose=rail(path,index,travelled-index);
        var pos=pose.point().add(0,-.10,0);
        var h=pose.heading();
        double distance=pos.distanceToSqr(eye);
        if(pos.y()>WorkshopCutaway.ceiling()+1||distance>44*44)return;
        s.draw=true;s.where=pos.subtract(Vec3.atLowerCornerOf(gate.getBlockPos()));
        s.vertical=h.y!=0;
        s.yaw=s.vertical?0:(float)Math.toDegrees(Math.atan2(h.x,h.z))+(route.output()?180:0);
        if(distance<24*24)models.updateForTopItem(s.item,route.item().getDefaultInstance(),ItemDisplayContext.FIXED,level,null,0);
    }
    private record RailPose(Vec3 point,Vec3 heading){}
    private static RailPose rail(List<BlockPos> path,int i,double f){
        var a=Vec3.atCenterOf(path.get(i));var b=Vec3.atCenterOf(path.get(i+1));
        var leg=b.subtract(a);
        final double r=.19;
        if(leg.y==0){
            if(i>0&&f<r){
                var from=a.subtract(Vec3.atCenterOf(path.get(i-1)));
                if(from.y==0&&from.dot(leg)==0)return around(a,from,leg,.5+.5*f/r,r);
            }
            if(i+2<path.size()&&f>1-r){
                var to=Vec3.atCenterOf(path.get(i+2)).subtract(b);
                if(to.y==0&&to.dot(leg)==0)return around(b,leg,to,.5*(f-1+r)/r,r);
            }
        }
        return new RailPose(a.lerp(b,f),leg);
    }
    private static RailPose around(Vec3 joint,Vec3 from,Vec3 to,double t,double radius){
        // Keep the smoothing inside the real orthogonal junction.
        var before=joint.subtract(from.scale(radius));var after=joint.add(to.scale(radius));
        return new RailPose(before.lerp(joint,t).lerp(joint.lerp(after,t),t),from.lerp(to,t));
    }
    @Override public void submit(State s,PoseStack poses,SubmitNodeCollector out,CameraRenderState camera){
        if(!s.draw)return;
        poses.pushPose();poses.translate(s.where.x,s.where.y,s.where.z);
        poses.rotateDegrees(Axis.YP,s.yaw);poses.scale(1f/16,1f/16,1f/16);
        out.submitCustomGeometry(poses,RenderTypes.entitySolid(LiquidMesh.SPRITE),(o,mesh)->{
            var light=s.lightCoords;
            LiquidMesh.volume(o,mesh,light,-4.2f,-3.2f,-3.3f,4.2f,-2.3f,3.3f,0xff517078,0xff2f4955,0xff192d36);
            for(int side=0;side<2;side++){
                float x=side==0?-3.8f:2.75f;
                LiquidMesh.volume(o,mesh,light,x,-2.33f,-2.69f,x+1.05f,-1.25f,2.69f,0xff8daca6,0xff41616a,0xff263d45);
                LiquidMesh.volume(o,mesh,light,x,1.2f,-1.47f,x+1.05f,s.vertical?2.24f:4.55f,1.47f,0xffaf8459,0xff795538,0xff493b33);
            }
            LiquidMesh.volume(o,mesh,light,-3.05f,1.22f,-1.45f,3.05f,2.19f,1.45f,0xff658282,0xff37545c,0xff263d47);
            LiquidMesh.volume(o,mesh,light,-2.35f,-1.88f,2.89f,2.35f,-.71f,3.32f,0xffa0b9a5,0xff527975,0xff2a494e);
        });
        poses.translate(0,-.11,0);poses.rotateDegrees(Axis.XP,60);poses.scale(5,5,5);
        s.item.submit(poses,out,s.lightCoords,OverlayTexture.NO_OVERLAY,0);
        poses.popPose();
    }
}
