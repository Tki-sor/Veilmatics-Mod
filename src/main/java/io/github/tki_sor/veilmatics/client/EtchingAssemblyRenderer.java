package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Layer;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Mode;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Plan;
import io.github.tki_sor.veilmatics.server.EtchBathLayout;
import io.github.tki_sor.veilmatics.server.EtchingGallery;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// One formed wet machine in the world. Its static body changes only upon a
/// synchronized revision; relative water, lift and real cargo have separate
/// state. Neither terrain meshing nor the render worker surveys the factory.
@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
public final class EtchingAssemblyRenderer implements BlockEntityRenderer<EtchingGallery,EtchingAssemblyRenderer.View> {
    private record Body(int revision,EtchBathLayout layout,EtchBathBody vessel,EtchGantryBody gantry,AABB hull){}
    private record Basket(float x,float y,float z,float immersion,boolean turn,float bridgeY,boolean moving,boolean loaded,float boil,float drain,float surface,float ripple,
                          @Nullable ItemStackRenderState sample){}
    private static final int METAL=0xff4d686c, DARK=0xff21363e, PIN=0xffb98b5b, LIP=0xff819598;
    private static final Plan EMPTY=clamp(false,false),CLOSE=clamp(true,false),TOW=clamp(false,true),HOLD=clamp(true,true);
    private static final Plan DIP_JAWS=dipJaws(), TRUCK=truck(), WINDOW=driveWindow(), SUBSTRATE=substrate(), FALLS=falls(), BEAD=bead(), MENISCUS=meniscus();
    private final WeakHashMap<EtchingGallery,Body> formed=new WeakHashMap<>();
    private final DeckIcons icons;

    private EtchingAssemblyRenderer(BlockEntityRendererProvider.Context c){icons=new DeckIcons(c.itemModelResolver());}

    @SubscribeEvent public static void register(RegisterEvent e){
        e.register(ClientRegistries.BLOCK_ENTITY_RENDERER,ContentRegistry.ETCHING_GALLERY.getId(),
                ()->(BlockEntityRendererProvider<EtchingGallery,View>)EtchingAssemblyRenderer::new);
    }

    public static final class View extends BlockEntityRenderState {
        @Nullable Body body;
        float cut;
        boolean showWater,showGuide,detail;
        EtchingGallery.MachineView fluids;int[] pools=new int[0];
        int water;
        List<Basket> work=List.of();
    }

    @Override public View createRenderState(){return new View();}

    private synchronized Body body(EtchingGallery core,EtchingGallery.MachineView shared){
        var known=formed.get(core);
        if(known!=null&&known.revision==shared.revision())return known;
        var origin=core.getBlockPos();
        var vessel=EtchBathLayout.read(shared.vessel());var gantry=EtchGantryBody.compile(shared.guide());
        AABB hull=new AABB(origin);
        for(var c:vessel.basins().index().keySet())
            hull=hull.minmax(new AABB(origin.offset(c.x(),c.y(),c.z())));
        if(!gantry.empty())hull=hull.minmax(gantry.hull(origin));
        var baked=new Body(shared.revision(),vessel,EtchBathBody.compile(vessel),gantry,hull.inflate(.23));
        formed.put(core,baked);
        return baked;
    }

    @Override public AABB getRenderBoundingBox(EtchingGallery core){return body(core,core.machineView()).hull;}

    @Override public boolean shouldRender(EtchingGallery core,Vec3 eye){
        // Never distance-cull claimed geometry at the controller alone: a
        // long working end may be just in front of the player.
        var a=body(core,core.machineView()).hull;
        double x=eye.x()-Math.clamp(eye.x(),a.minX,a.maxX);
        double y=eye.y()-Math.clamp(eye.y(),a.minY,a.maxY);
        double z=eye.z()-Math.clamp(eye.z(),a.minZ,a.maxZ);
        return x*x+y*y+z*z<getViewDistance()*getViewDistance();
    }

    // A rail can be visible through a different chunk than its own controller.
    // Keep the renderer in the global candidate collection; the hull-aware
    // distance test still drops distant bodies without touching the world.
    @Override public boolean shouldRenderOffScreen(){return true;}
    @Override public int getViewDistance(){return 256;}

    @Override public void extractRenderState(EtchingGallery core,View out,float delta,Vec3 eye,
            ModelFeatureRenderer.@Nullable CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(core,out,delta,eye,overlay);
        var level=core.getLevel();var got=core.machineView();var origin=core.getBlockPos();
        if(out.fluids!=got){out.fluids=got;out.pools=got.poolWater();}
        var shape=body(core,got);
        out.body=shape;out.work=List.of();
        out.showWater=!shape.vessel.empty()&&EtchBathFallback.claim(core,shape.layout);
        out.showGuide=!shape.gantry.empty()&&EtchGuideFallback.claim(core,shape.gantry);
        if(!out.showWater)EtchBathFallback.release(core);
        if(!out.showGuide)EtchGuideFallback.release(core);
        out.cut=(float)(WorkshopCutaway.upperEdge()-origin.getY());
        out.detail=shape.hull.inflate(32).contains(eye);
        out.water=Math.max(0,got.waterMb());
        if(level==null||!out.showGuide||got.clamps().isEmpty())return;
        double now=level.getGameTime()+delta;
        var baskets=new ArrayList<Basket>(got.clamps().size());
        for(var paid:got.clamps()){
            var a=paid.from();var b=paid.to();
            // Proximity to the accepted hull is validation, not an alternate
            // travel path. The world never extrapolates past a paid endpoint.
            if(!shape.hull.contains(a)||!shape.hull.contains(b))continue;
            float p=Math.clamp(1-(float)((paid.until()-now)/paid.duration()),0,1);
            boolean moving=!a.equals(b)&&p<1;
            var shown=a.lerp(b,p);
            float x=(float)(shown.x-origin.getX()),y=(float)(shown.y-origin.getY()),z=(float)(shown.z-origin.getZ());
            if(y-.14f>=out.cut)continue;
            var rig=EtchHoistGuide.locate(shape.gantry.nodes(),origin,a,b,shown);
            boolean turn=rig!=null?rig.alongX():Math.abs(b.x-a.x)>Math.abs(b.z-a.z);
            var item=switch(paid.item()){
                case 1->Items.AMETHYST_SHARD;
                case 2->ContentRegistry.ETCHED_CRYSTAL.get();
                case 3->Items.COPPER_INGOT;
                case 4->Items.COPPER_NUGGET;
                default->null;
            };
            // The paid seat does not move when the bath gets low. Only the deep
            // gripping fingers extend, inside the authoritative swept volume.
            var station=paid.bath();
            boolean overPool=Math.abs(shown.x-station.getX()-.5)<.02&&Math.abs(shown.z-station.getZ()-.5)<.02;
            float immersion=overPool?(float)Math.clamp((station.getY()+.54-shown.y)/.17,0.,1.):0;
            var sample=item!=null&&y+.022<out.cut&&eye.distanceToSqr(shown)<40*40?icons.icon(item,level):null;
            // The paid wet reaction and the later stationary drain last one
            // process window each, never an endlessly looping particle effect.
            boolean reacted=paid.item()==2&&overPool;
            float boil=reacted&&a.equals(b)&&paid.until()>now&&y+origin.getY()<station.getY()+.54?p:-1;
            float drain=reacted&&a.equals(b)&&paid.until()>now&&y+origin.getY()>station.getY()+.90?p:-1;
            float surface=station.getY()-origin.getY()+EtchBathLayout.FLOOR;
            float ripple=-1;
            boolean lowering=moving&&overPool&&b.y<a.y&&item!=null;
            if(boil>=0||drain>=0||lowering){
                var fluid=out.pools.length>0?shape.layout.levelAt(origin,station,out.pools):shape.layout.levelAt(origin,station,out.water);
                if(fluid!=null&&fluid.volumeMb()>0){
                    surface=station.getY()-origin.getY()+fluid.surfaceAboveBath();
                    // The immersed leading edge displaces this actual basin, not a
                    // nominally full tank. No clock-based waves on an idle bath.
                    if(lowering){
                        float edge=y-.063f-immersion*.038f;
                        float d=(surface-edge)/.105f;
                        if(d>=0&&d<1)ripple=d;
                    }
                }else boil=-1;
            }
            baskets.add(new Basket(x,y,z,immersion,turn,rig==null?Float.NaN:rig.headY(),moving,item!=null,boil,drain,surface,ripple,sample));
        }
        out.work=List.copyOf(baskets);
    }

    @Override public void submit(View s,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
        if(s.body==null)return;
        if(s.showWater){
            if(s.pools.length>0)s.body.vessel.submitAtLevels(pose,out,s.lightCoords,s.pools,s.cut,true,s.detail);
            else s.body.vessel.submit(pose,out,s.lightCoords,s.water,s.cut,true,s.detail);
        }
        if(s.showGuide)MachineAssemblyView.world(pose,out,s.body.gantry.mesh(),Mode.FORMED,s.detail,s.cut,s.lightCoords);
        for(var b:s.work)drawBasket(b,pose,out,s.lightCoords,s.cut,s.detail);
    }

    private static void drawBasket(Basket b,PoseStack pose,SubmitNodeCollector out,int light,float cut,boolean detail){
        pose.pushPose();pose.translate(b.x,b.y,b.z);
        if(b.turn)pose.rotateDegrees(Axis.YP,90);
        if(Float.isFinite(b.bridgeY)){
            float lift=b.bridgeY-b.y;
            pose.pushPose();pose.translate(0,lift,0);
            MachineAssemblyView.world(pose,out,TRUCK,Mode.FORMED,detail,cut-b.bridgeY,light);
            if(b.moving||b.boil>=0)MachineAssemblyView.world(pose,out,WINDOW,Mode.FORMED,detail,cut-b.bridgeY,light);
            pose.popPose();
            float free=lift-.060f;
            if(free>.006f){
                pose.pushPose();pose.translate(0,.063f,0);pose.scale(1,free,1);
                MachineAssemblyView.world(pose,out,FALLS,Mode.FORMED,detail,(cut-b.y-.063f)/free,light);
                pose.popPose();
            }
        }
        var profile=b.loaded?(b.moving?HOLD:CLOSE):(b.moving?TOW:EMPTY);
        MachineAssemblyView.world(pose,out,profile,Mode.FORMED,detail,cut-b.y,light);
        if(b.loaded&&b.immersion>.008f){
            pose.pushPose();pose.translate(0,-.087f,0);pose.scale(1,b.immersion,1);
            MachineAssemblyView.world(pose,out,DIP_JAWS,Mode.FORMED,detail,(cut-b.y+.087f)/b.immersion,light);
            pose.popPose();
        }
        if(detail&&b.ripple>=0&&b.surface+.005f<cut){
            pose.pushPose();pose.translate(0,b.surface-b.y+.004f,0);
            float radius=.115f+.115f*b.ripple;pose.scale(radius,1,radius);
            MachineAssemblyView.world(pose,out,MENISCUS,Mode.FORMED,true,Float.POSITIVE_INFINITY,light);
            pose.popPose();
        }
        if(detail&&(b.boil>=0||b.drain>=0)){
            // Two resolved droplets per paid event. Stop at the actual
            // liquid surface; an empty, freshly spent bath has only a floor.
            for(int i=0;i<2;i++){
                float t=(b.boil>=0?b.boil:b.drain)*1.42f-i*.40f;
                if(t<0||t>=1)continue;
                float dy=b.boil>=0?b.surface-b.y-.065f*(1-t):-.083f+(b.surface-b.y+.083f)*t*t;
                if(b.y+dy>=cut)continue;
                pose.pushPose();pose.translate(i==0?-.074f:.074f,dy,i==0?.034f:-.028f);
                pose.scale(1,b.boil>=0?.7f:1.4f,1);
                MachineAssemblyView.world(pose,out,BEAD,Mode.FORMED,true,Float.POSITIVE_INFINITY,light);
                pose.popPose();
            }
        }
        if(b.sample!=null){
            float low=-.063f-.038f*b.immersion;
            pose.translate(0,low,0);
            // A shallow tilt puts the actual chip's face toward the usual
            // isometric view. It still clears the guide's .17-deep seat.
            pose.rotateDegrees(Axis.XP,17);
            MachineAssemblyView.world(pose,out,SUBSTRATE,Mode.FORMED,detail,cut-b.y-low,light);
            CarriedPart.hold(b.sample,pose,out,light,.220f,.024f,0);
        }
        pose.popPose();
    }

    static void showLift(EtchLiftSample sample,float phase,java.util.Set<BlockPos> rails,BlockPos origin,PoseStack pose,SubmitNodeCollector out,
                         int light,float cut,DeckIcons deck){
        var step=sample.at(phase);var at=step.position();var seat=EtchHoistGuide.locate(rails,origin,step.from(),step.to(),at);
        if(seat==null||at.y-origin.getY()-.14>=cut)return;
        var item=step.cargo()==1?Items.AMETHYST_SHARD:step.cargo()==2?ContentRegistry.ETCHED_CRYSTAL.get():null;
        boolean over=Math.abs(at.x-sample.bath.getX()-.5)<.02&&Math.abs(at.z-sample.bath.getZ()-.5)<.02;
        float immersed=over?(float)Math.clamp((sample.bath.getY()+.54-at.y)/.17,0,1):0;
        var b=new Basket((float)(at.x-origin.getX()),(float)(at.y-origin.getY()),(float)(at.z-origin.getZ()),immersed,
                seat.alongX(),seat.headY(),!step.from().equals(step.to()),item!=null,-1,-1,0,-1,
                item==null?null:deck.icon(item,net.minecraft.client.Minecraft.getInstance().level));
        drawBasket(b,pose,out,light,cut,true);
    }

    /// A flanged trolley runs on the two polished heads of the formed guide.
    /// Its winding drum stays at the rail while twin falls feed out to the work.
    private static Plan truck(){
        var b=new AssemblyGeometry.Builder();var a=b.part("wet_hoist_truck",Layer.WORKING);
        for(int sign:new int[]{-1,1}){
            double x=EtchGantryBody.RUNWAY_GAUGE*sign;
            a.box(METAL,x-.028,.025,-.096,x+.028,.073,.096);
            for(double z:new double[]{-.073,.073}){
                double face=x+.036*sign;
                a.tube(DARK,new AssemblyGeometry.Point(x-.033,.009,z),new AssemblyGeometry.Point(x+.033,.009,z),.044,0,12,true,true)
                 .tube(0xffbb7950,new AssemblyGeometry.Point(face-.006*sign,.009,z),new AssemblyGeometry.Point(face+.010*sign,.009,z),.044,0,12,true,true)
                 .tube(LIP,new AssemblyGeometry.Point(face+.010*sign,.009,z),new AssemblyGeometry.Point(face+.020*sign,.009,z),.019,0,8,true,true);
            }
        }
        // One little cast bridge, broad across the travel direction. Only one
        // side carries the winding motor; the open front edge reveals its drum.
        a.box(0xff364c52,-.212,.057,-.074,.212,.090,.073)
         .box(0xff879a9b,-.215,.090,-.062,.215,.133,.057)
         .box(0xffb1c1bd,-.185,.132,-.058,.165,.143,-.031)
         .box(0xff657e81,-.211,.131,-.044,-.118,.162,.052)
         .box(0xff273c41,.046,.133,-.040,.139,.142,-.016)
         .tube(PIN,new AssemblyGeometry.Point(-.099,.037,.045),new AssemblyGeometry.Point(.099,.037,.045),.043,0,12,true,true);
        for(double x:new double[]{-.095,.095}){
            a.box(METAL,x-.015,.004,-.028,x+.015,.077,.062)
             .tube(DARK,new AssemblyGeometry.Point(x,-.042,.037),new AssemblyGeometry.Point(x,.024,.037),.024,0,8,true,true)
             .tube(PIN,new AssemblyGeometry.Point(x,-.044,.037),new AssemblyGeometry.Point(x,-.031,.037),.026,.010,8,true,true);
        }
        a.finish();return b.build();
    }
    private static Plan substrate(){
        var b=new AssemblyGeometry.Builder();var a=b.part("wafer_backing",Layer.WORKING);
        // The real chip sprite remains the face. Its beveled substrate gives the
        // presented piece a readable rim edge-on; no chip means no substrate.
        a.box(0xff52616a,-.108,-.020,-.100,.108,-.009,.100)
         .box(0xffbbbbb0,-.108,-.015,-.101,.108,-.008,-.093)
         .box(0xff839599,-.108,-.016,-.094,-.102,-.009,.098);
        a.finish();return b.build();
    }
    private static Plan driveWindow(){
        var b=new AssemblyGeometry.Builder();var a=b.part("powered_hoist_window",Layer.WORKING);
        a.box(0xff73c4bc,.055,.142,-.035,.129,.146,-.021);
        a.finish();return b.build();
    }
    private static Plan bead(){
        var b=new AssemblyGeometry.Builder();var a=b.part("rinse_bead",Layer.WORKING);
        a.box(0xff79a3a4,-.013,-.015,-.013,.013,.015,.013)
         .box(0xffb2c9be,-.009,.015,-.007,.006,.019,.006);
        a.finish();return b.build();
    }
    private static Plan meniscus(){
        var b=new AssemblyGeometry.Builder();var a=b.part("wet_wafer_surface",Layer.WORKING);
        // Three broken arcs rather than a luminous full ring.
        for(int start:new int[]{10,138,252})for(int i=start;i<start+48;i+=16){
            double u=Math.toRadians(i),v=Math.toRadians(i+16);
            a.beam(0xff88afb0,new AssemblyGeometry.Point(Math.cos(u),0,Math.sin(u)*.77),
                    new AssemblyGeometry.Point(Math.cos(v),0,Math.sin(v)*.77),.032,.003);
        }
        a.finish();return b.build();
    }
    private static Plan falls(){
        var b=new AssemblyGeometry.Builder();var a=b.part("twin_hoist_falls",Layer.WORKING);
        for(double x:new double[]{-.095,.095})
            a.box(0xffa2aaa3,x-.010,0,.026,x+.010,1,.047);
        a.finish();return b.build();
    }

    private static Plan dipJaws(){
        var b=new AssemblyGeometry.Builder();var a=b.part("dipping_fingers",Layer.WORKING);
        for(int sign:new int[]{-1,1}){
            double x=sign*.082;
            a.box(LIP,x-.010,-.053,-.027,x+.010,0,.029)
             .box(METAL,x-.015,-.053,-.031,x+.015,-.045,.033);
        }
        a.finish();return b.build();
    }

    /// Parts stay inside the signed motion box, with visible open jaws when
    /// unloaded. No dangling actuator crosses the free aisle during a lift.
    private static Plan clamp(boolean cargo,boolean active){
        var b=new AssemblyGeometry.Builder();var a=b.part("shuttle",Layer.WORKING);
        // Hands stay open above the part: a slim tie on the rear edge
        // holds both jaw blocks, never a full plate over the wafer.
        a.box(DARK,-.141,.033,.069,.141,.059,.104)
         .box(LIP,-.120,.059,.077,.120,.071,.102);
        for(int sign:new int[]{-1,1}){
            double x=sign*(cargo?.109:.122);
            a.box(METAL,x-.019,-.018,.015,x+.019,.069,.084)
             .box(LIP,x-.012,-.106,-.035,x+.012,-.016,.061)
             .box(0xff394b50,x-.021,-.110,-.049,x+.021,-.088,.057)
             .tube(active?PIN:LIP,new AssemblyGeometry.Point(x,.015,.016),
                     new AssemblyGeometry.Point(x,.015,.083),.017,0,8,true,true);
        }
        // Two small stepped edge shoes only. The middle is negative space even at rest.
        a.finish();return b.build();
    }
}
