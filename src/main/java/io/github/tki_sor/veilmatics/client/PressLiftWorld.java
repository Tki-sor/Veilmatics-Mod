package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PressLiftCarriage;
import io.github.tki_sor.veilmatics.server.PressLiftDrum;
import io.github.tki_sor.veilmatics.server.PressLiftSketch;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.standalone.SimpleUnbakedStandaloneModel;
import net.neoforged.neoforge.client.model.standalone.StandaloneModelKey;
import org.jspecify.annotations.Nullable;

/// Rendering reads the real installation, purchased vertical pose and the one
/// carried item. Static assets never know the current load or power budget.
@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
final class PressLiftWorld {
    private record Part(Identifier id,StandaloneModelKey<BlockStateModelPart> key){}
    private static final int[] TINT={-1};
    private static final Part STRAIGHT=part("run"), LEFT=part("dock_left"),RIGHT=part("dock_right"),FORK=part("dock_fork");
    private static final Map<Integer,PressLiftGeometry.Head> HEADS=new HashMap<>();
    private static final int FEEDS=PressLiftGeometry.Feed.values().length;
    private record Car(PressLiftCarriage.Picture state,ItemStackRenderState payload){}
    private static final Map<PressLiftSketch.Steel,List<Roller>> ROLLERS=new WeakHashMap<>();
    private record Roller(BlockPos p,Direction from,Direction toward,boolean inbound,Part model){}
    private PressLiftWorld(){}
    private static Part part(String path){
        var id=Identifier.fromNamespaceAndPath("veilmatics","block/hall_press_lift_"+(path.equals("run")?"dock_run":path));
        return new Part(id,new StandaloneModelKey<>(id::toString));
    }
    @SubscribeEvent static void models(ModelEvent.RegisterStandalone e){
        for(var p:List.of(STRAIGHT,LEFT,RIGHT,FORK))e.register(p.key,SimpleUnbakedStandaloneModel.simpleModelWrapper(p.id));
    }
    private static void part(PoseStack p,SubmitNodeCollector out,Part m,int light){
        var state=Minecraft.getInstance().getModelManager().getStandaloneModel(m.key);
        out.submitBlockModel(p,RenderTypes.solidMovingBlock(),List.of(state),TINT,light,OverlayTexture.NO_OVERLAY,0);
    }

    record View(BlockPos core,PressLiftSketch.Steel frame,List<Car> cars,long time,float partial){
        static @Nullable View read(BlockPos core,PressLiftSketch.Steel frame,List<PressLiftCarriage.Picture> source,Level level,float partial){
            if(frame.heads().isEmpty())return null;
            var cars=new ArrayList<Car>(source.size());
            for(var pic:source){
                var payload=new ItemStackRenderState();
                if(pic.item()>0){
                    var item=BuiltInRegistries.ITEM.byId(pic.item());
                    if(item!=null)Minecraft.getInstance().getItemModelResolver().updateForTopItem(payload,item.getDefaultInstance(),
                            ItemDisplayContext.FIXED,level,null,0);
                }
                cars.add(new Car(pic,payload));
            }
            return new View(core,frame,List.copyOf(cars),level.getGameTime(),partial);
        }
    }

    static void draw(View v,PoseStack p,SubmitNodeCollector out,AssemblyGeometry.Mode mode,boolean detail,double layer,int light){
        if(v==null)return;
        var rollers=ROLLERS.computeIfAbsent(v.frame,frame->{
            var cooked=new ArrayList<Roller>();
            for(var r:frame.rollers()){
                var model=r.in()==r.out().getOpposite()?STRAIGHT:r.in()==r.out().getCounterClockWise()?LEFT:RIGHT;
                cooked.add(new Roller(r.at(),r.in(),r.out(),r.incoming(),model));
            }
            return List.copyOf(cooked);
        });
        for(var q:rollers){
            if(q.p.getY()-v.core.getY()+.44>layer)continue;
            p.pushPose();base(p,q.p,v.core,q.toward);part(p,out,q.model,light);p.popPose();
        }
        for(var frame:v.frame.heads()){
            Car found=null;for(var car:v.cars)if(car.state.head().equals(frame.top())){found=car;break;}
            var face=found==null?null:found.state.power();
            var feeding=face==frame.exposure().getClockWise()?PressLiftGeometry.Feed.EAST
                    :face==frame.exposure().getCounterClockWise()?PressLiftGeometry.Feed.WEST
                    :face==frame.exposure().getOpposite()?PressLiftGeometry.Feed.REAR
                    :face==frame.exposure()?PressLiftGeometry.Feed.FRONT
                    :face==Direction.UP?PressLiftGeometry.Feed.TOP:PressLiftGeometry.Feed.NONE;
            var head=HEADS.computeIfAbsent((frame.left()*9+frame.right())*FEEDS+feeding.ordinal(),
                    n->PressLiftGeometry.head(frame.left(),frame.right(),feeding));
            double top=layer-frame.top().getY()+v.core.getY();
            p.pushPose();base(p,frame.base(),v.core,frame.exposure());
            MachineAssemblyView.world(p,out,PressLiftGeometry.guide(frame.height()),mode,detail,layer+v.core.getY()-frame.base().getY(),light);
            p.popPose();
            p.pushPose();base(p,frame.top(),v.core,frame.exposure());
            if(top>.08){
                MachineAssemblyView.world(p,out,head.fixed(),mode,detail,top,light);
                if(top>PressLiftGeometry.DRUM_Y+.22){
                    p.pushPose();p.translate(0,PressLiftGeometry.DRUM_Y,PressLiftGeometry.DRUM_Z);
                    if(found!=null){
                        double rope=frame.top().getY()+PressLiftGeometry.DRUM_Y-height(v,found.state)-PressLiftGeometry.CARRIER_EYE;
                        p.rotateDegrees(Axis.XP,(float)Math.IEEEremainder(Math.toDegrees(-rope/PressLiftGeometry.DRUM_RADIUS),360));
                    }
                    MachineAssemblyView.world(p,out,head.drum(),mode,detail,Double.POSITIVE_INFINITY,light);
                    p.popPose();
                }
            }
            p.popPose();
            if(found==null)continue;
            var q=found.state;double y=height(v,q);
            // Double keeps the real half-tick beyond the 24-bit float clock.
            double transfer=q.slide().progress((double)v.time+v.partial);
            double bottom=y-v.core.getY();
            double high=frame.top().getY()-v.core.getY()+PressLiftGeometry.DRUM_Y;
            double handle=bottom+PressLiftGeometry.CARRIER_EYE;
            double rope=Math.min(high,layer)-handle;
            if(rope>.01){
                p.pushPose();base(p,frame.top(),v.core,frame.exposure());
                p.translate(0,Math.min(high,layer)+v.core.getY()-frame.top().getY(),0);
                p.scale(1,(float)rope,1);
                MachineAssemblyView.world(p,out,PressLiftGeometry.rope(),mode,detail,Double.POSITIVE_INFINITY,light);p.popPose();
            }
            if(bottom<layer){
                p.pushPose();base(p,frame.top(),v.core,frame.exposure());p.translate(0,y-frame.top().getY(),0);
                // The paid segment commits its destination before it arrives.
                // Close the jaws only after the billet reaches the carriage.
                boolean onDeck=q.item()>0&&q.roller()==null&&(q.prior()==null||transfer>=1);
                MachineAssemblyView.world(p,out,PressLiftGeometry.carrier(onDeck),mode,detail,layer-bottom,light);
                if(onDeck&&q.prior()==null&&bottom+.51<layer)payload(p,out,found.payload,.5,.52,PressLiftGeometry.ROPE_Z,light);
                p.popPose();
            }
            if(q.item()>0&&(q.roller()!=null||q.prior()!=null)&&bottom+.5<layer){
                var cab=center(frame.top(),frame.exposure(),y);
                var now=q.roller()==null?cab:point(q.roller());var prev=q.prior()==null?cab:point(q.prior());
                double t=transfer;
                // Lift motion and horizontal rollers never share a diagonal rope.
                var xy=prev.lerp(now,t).subtract(Vec3.atLowerCornerOf(v.core));
                payload(p,out,found.payload,xy.x,xy.y,xy.z,light);
                if(q.roller()!=null&&t>0&&t<1){
                    for(var r:rollers)if(r.p.equals(q.roller())){
                        p.pushPose();
                        var tongue=r.inbound?r.from:r.toward;
                        base(p,r.p,v.core,tongue);p.translate(0,0,-.14*(1-Math.abs(2*t-1)));
                        part(p,out,FORK,light);p.popPose();break;
                    }
                }
            }
        }
    }
    private static Vec3 point(BlockPos p){return new Vec3(p.getX()+.5,p.getY()+.52,p.getZ()+.5);}
    private static Vec3 center(BlockPos axis,Direction face,double y){return new Vec3(axis.getX()+.5,y+.52,axis.getZ()+.5).relative(face,.10);}
    private static double height(View v,PressLiftCarriage.Picture q){
        double rate=Math.clamp(((double)v.time-q.woundAt()+v.partial)/PressLiftDrum.WINDOW,0,1);
        return (q.previousY()+(q.y()-q.previousY())*rate)/256.0;
    }
    private static void payload(PoseStack p,SubmitNodeCollector out,ItemStackRenderState cargo,double x,double y,double z,int light){
        p.pushPose();p.translate(x,y,z);p.rotateDegrees(Axis.XP,90);p.scale(.53f,.53f,.53f);
        cargo.submit(p,out,light,OverlayTexture.NO_OVERLAY,0);p.popPose();
    }
    private static void base(PoseStack p,BlockPos at,BlockPos core,Direction facing){
        p.translate(at.getX()-core.getX()+.5,at.getY()-core.getY(),at.getZ()-core.getZ()+.5);
        p.rotateDegrees(Axis.YP,180-facing.toYRot());p.translate(-.5,0,-.5);
    }
}
