package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PressHallCabinet;
import io.github.tki_sor.veilmatics.server.PressHullSketch;
import io.github.tki_sor.veilmatics.server.PressPortalSketch;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
public final class PressHallStructureView implements BlockEntityRenderer<PressHallCabinet,PressHallStructureView.State>{
    private record Cache(List<PressHullSketch.Cell> stamp,io.github.tki_sor.veilmatics.server.PressLiftSketch.Steel lift,
                         List<PressPortalSketch.Shape> portals,AssemblyGeometry.Plan geometry,AABB bounds){}
    private final WeakHashMap<PressHallCabinet,Cache> forms=new WeakHashMap<>();
    public PressHallStructureView(BlockEntityRendererProvider.Context unused){}
    public static final class State extends BlockEntityRenderState{
        AssemblyGeometry.Plan model;PressLiftWorld.View lift;List<PortalPressWorld.Frame> portals=List.of();double layer;boolean near;AssemblyGeometry.Mode mode=AssemblyGeometry.Mode.FORMED;
    }
    @SubscribeEvent public static void register(RegisterEvent e){
        e.register(ClientRegistries.BLOCK_ENTITY_RENDERER,ContentRegistry.HALL_PRESS_CABINET_ENTITY.getId(),
            ()->(BlockEntityRendererProvider<PressHallCabinet,State>)PressHallStructureView::new);
    }
    private Cache cached(PressHallCabinet core){
        var c=forms.get(core);var stamp=core.visual();
        var lift=core.liftVisual();var portals=core.portalShell();
        if(c!=null&&c.stamp==stamp&&c.lift==lift&&c.portals==portals)return c;
        var raw=portals.isEmpty()?stamp:stamp.stream().filter(cell->{
            var world=core.getBlockPos().offset(cell.pos());
            return portals.stream().noneMatch(portal->portal.ownsOldShape(world));
        }).toList();
        var geometry=PressHullGeometry.build(raw);
        var box=new AABB(core.getBlockPos());
        for(var p:stamp)box=box.minmax(new AABB(core.getBlockPos().offset(p.pos())));
        for(var head:lift.heads())box=box.minmax(new AABB(head.top())).minmax(new AABB(head.base()));
        for(var dock:lift.rollers())box=box.minmax(new AABB(dock.at()));
        for(var press:portals)box=box.minmax(new AABB(press.leftCrown())).minmax(new AABB(press.rightCrown()))
            .minmax(new AABB(press.leftFoot())).minmax(new AABB(press.rightFoot()));
        c=new Cache(stamp,lift,portals,geometry,box);forms.put(core,c);return c;
    }
    @Override public boolean shouldRenderOffScreen(){return true;}
    @Override public boolean shouldRender(PressHallCabinet b,Vec3 eye){return cached(b).bounds.inflate(52).contains(eye);}
    @Override public AABB getRenderBoundingBox(PressHallCabinet b){return cached(b).bounds;}
    @Override public State createRenderState(){return new State();}
    @Override public void extractRenderState(PressHallCabinet b,State s,float partial,Vec3 eye,ModelFeatureRenderer.CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(b,s,partial,eye,overlay);

        s.model=null;s.lift=null;s.portals=List.of();var a=cached(b);
        if(!b.getBlockState().getValue(VoxelPlantBlock.FORMED)||(a.geometry.isEmpty()&&a.portals.isEmpty()))return;
        s.portals=PortalPressWorld.take(b,partial);
        s.model=a.geometry;s.layer=(double)WorkshopCutaway.ceiling()+1-b.getBlockPos().getY();s.near=a.bounds.inflate(22).contains(eye);
        s.mode=s.layer<a.bounds.maxY-b.getBlockPos().getY()?AssemblyGeometry.Mode.SECTION:AssemblyGeometry.Mode.FORMED;
        if(b.getLevel()!=null)s.lift=PressLiftWorld.View.read(b.getBlockPos(),b.liftVisual(),b.liftMotion(),b.getLevel(),partial);
    }
    @Override public void submit(State s,PoseStack pose,SubmitNodeCollector out,CameraRenderState ignored){
        if(s.model!=null)MachineAssemblyView.world(pose,out,s.model,s.mode,s.near,s.layer,s.lightCoords);
        PortalPressWorld.draw(s.portals,pose,out,s.mode,s.near,s.layer,s.lightCoords);
        PressLiftWorld.draw(s.lift,pose,out,s.mode,s.near,s.layer,s.lightCoords);
    }
}
