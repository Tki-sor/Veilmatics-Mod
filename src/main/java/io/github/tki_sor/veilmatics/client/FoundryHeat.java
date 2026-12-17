package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.InductionHearth;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import io.github.tki_sor.veilmatics.simulation.HotBlast;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/// Look into the opening over the working bath. A paid winding identifies
/// the adjacent vessel; empty frames never acquire a generic glowing face.
final class FoundryHeat {
    private FoundryHeat() {}
    static void sample(ProcessBuffer unit,VesselRenderer.State s,Vec3 camera,Level level){
        if(unit.mode()!=ProcessBuffer.RUNNING || s.blockPos.distToCenterSqr(camera)>32*32
                || !unit.getBlockState().getValue(VoxelPlantBlock.FORMED))return;
        var d=InductionHearth.coupledBath(unit.recipe());
        if(d==null)return;
        var p=s.blockPos.relative(d);
        if(p.getY()>WorkshopCutaway.ceiling() || !level.hasChunkAt(p))return;
        var shell=level.getBlockState(p);
        if(!shell.is(ContentRegistry.MELT_CRUCIBLE.get()) || !shell.getValue(VoxelPlantBlock.FORMED)
                || VoxelPlantBlock.joined(shell,Direction.UP))return;
        s.kind=VesselRenderer.State.FOUNDRY_HEAT;
        s.facing=d;
        s.outlets=shell.getValue(io.github.tki_sor.veilmatics.server.OpenCrucible.SEAMS);
        s.recipe=unit.recipe()&HotBlast.METAL;
    }
    static void submit(VesselRenderer.State s,PoseStack poses,SubmitNodeCollector out,CameraRenderState camera){
        var d=s.facing;var p=s.blockPos.relative(d);
        if(camera.pos.y<=p.getY()+.46)return;
        poses.pushPose();poses.translate(d.getStepX(),d.getStepY(),d.getStepZ());poses.scale(1f/16,1f/16,1f/16);
        int top=s.recipe==HotBlast.COPPER?0xffd38757:s.recipe==HotBlast.STEEL?0xffc98057:0xffd89a6e;
        int lip=s.recipe==HotBlast.COPPER?0xffae6550:0xffa46b54;
        int light=LightCoordsUtil.lightCoordsWithEmission(s.lightCoords,7);
        out.submitCustomGeometry(poses,RenderTypes.entitySolid(LiquidMesh.SPRITE),(pose,v)->{
            // Each coil owns only its paid tile of metal. Contiguous active
            // cells have one continuous lip and a low refractory sill between
            // pools, so unlike metals do not visibly pour into each other.
            int m=s.outlets;
            float x0=(m&8)!=0?.38f:2.6f,x1=(m&2)!=0?15.62f:13.4f;
            float z0=(m&1)!=0?.38f:2.6f,z1=(m&4)!=0?15.62f:13.4f;
            LiquidMesh.cap(pose,v,light,x0,7.15f,z0,x1,z1,lip);
            LiquidMesh.cap(pose,v,light,x0+(x0<1?0:.32f),7.17f,z0+(z0<1?0:.32f),
                    x1-(x1>15?0:.32f),z1-(z1>15?0:.32f),top);
        });
        poses.popPose();
    }
}
