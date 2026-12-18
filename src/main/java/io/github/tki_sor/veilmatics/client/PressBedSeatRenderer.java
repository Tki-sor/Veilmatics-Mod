package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PressBayEntity;
import io.github.tki_sor.veilmatics.server.PressBedRoute;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import io.github.tki_sor.veilmatics.server.PressBedSeat;
import io.github.tki_sor.veilmatics.server.PressBedTransferBlock;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.standalone.SimpleUnbakedStandaloneModel;
import net.neoforged.neoforge.client.model.standalone.StandaloneModelKey;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// A real paid press piece stays visible waiting on the physical short bed.
/// Only its transmitted pose drives the slide and pusher; no redstone or
/// render-clock guess generates a moving blank.
@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
public final class PressBedSeatRenderer implements BlockEntityRenderer<PressBedSeat,PressBedSeatRenderer.State>{
    private static final Identifier FORK_ID=Identifier.fromNamespaceAndPath("veilmatics","block/hall_press_pusher_tongue");
    private static final StandaloneModelKey<BlockStateModelPart> FORK=new StandaloneModelKey<>(FORK_ID::toString);
    private static final int[] TINT={-1};
    private static final double DECK_CENTER=PressBedRoute.STOCK_Y+.073;
    private static final double DIE_SURFACE=.402;
    private static final double POCKET_SURFACE=5.10/16, POCKET_CENTER=POCKET_SURFACE+.06;

    public PressBedSeatRenderer(BlockEntityRendererProvider.Context ignored){}
    @SubscribeEvent static void register(RegisterEvent event){
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER,ContentRegistry.HALL_PRESS_TRANSFER_ENTITY.getId(),
                ()->(BlockEntityRendererProvider<PressBedSeat,State>)PressBedSeatRenderer::new);
    }
    @SubscribeEvent static void models(ModelEvent.RegisterStandalone event){
        event.register(FORK,SimpleUnbakedStandaloneModel.simpleModelWrapper(FORK_ID));
    }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState[] items={new ItemStackRenderState(),new ItemStackRenderState(),new ItemStackRenderState()};
        final Vec3[] centers={Vec3.ZERO,Vec3.ZERO,Vec3.ZERO};
        final boolean[] drawn={false,false,false};
        final boolean[] flatSprite={false,false,false};
        final int[] nativeStock={0,0,0};
        final float[] scales={.53f,.53f,.53f};
        @Nullable Direction fork;
        Vec3 forkAnchor=Vec3.ZERO;
        double travel;
    }

    @Override public State createRenderState(){return new State();}
    @Override public AABB getRenderBoundingBox(PressBedSeat seat){return new AABB(seat.getBlockPos()).inflate(1,0,1);}
    @Override public boolean shouldRender(PressBedSeat seat,Vec3 eye){
        return seat.occupied()&&eye.distanceToSqr(Vec3.atCenterOf(seat.getBlockPos()))<48*48;
    }
    @Override public void extractRenderState(PressBedSeat seat,State state,float partial,Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay effect){
        BlockEntityRenderer.super.extractRenderState(seat,state,partial,eye,effect);
        state.fork=null;state.forkAnchor=Vec3.ZERO;state.travel=0;
        java.util.Arrays.fill(state.drawn,false);
        java.util.Arrays.fill(state.nativeStock,0);
        var level=seat.getLevel();var at=seat.getBlockPos();
        if(level==null||at.getY()+PressBedRoute.STOCK_Y>WorkshopCutaway.ceiling()+1d)return;
        double t=seat.displayedProgress((double)level.getGameTime()+partial);
        var previous=seat.previous();
        var target=seat.motionTarget();
        var side=seat.getBlockState().getValue(PressBedTransferBlock.FACING).getClockWise();
        var inlet=seat.getBlockState().is(ContentRegistry.HALL_PRESS_INTAKE.get());
        var pusher=seat.getBlockState().is(ContentRegistry.HALL_PRESS_PUSHER.get());
        boolean fitted=seat.getBlockState().getValue(PressBedTransferBlock.FITTED);
        boolean fromDie=fitted&&previous!=null&&level.hasChunkAt(previous)
                &&level.getBlockEntity(previous) instanceof PressBayEntity;

        for(int i=0;i<state.items.length;i++){
            var item=seat.shown(i);
            if(item.isEmpty())continue;
            boolean launched=seat.movingSlot()==i&&previous!=null;
            Vec3 deck=new Vec3(.5,DECK_CENTER,.5);
            Vec3 center=deck;
            boolean recessed=inlet&&i>0;
            Vec3 pocket=recessed?new Vec3(.5,POCKET_CENTER,.5).relative(side,i==1?-.265:.265):deck;
            var scale=!inlet||launched?.53f:.36f;
            if(launched){
                var from=deck.add(previous.getX()-at.getX(),0,previous.getZ()-at.getZ());
                if(item.is(Items.IRON_INGOT)&&item.isComponentsPatchEmpty()&&seat.stagedDie()==null){
                    var across=face(previous,at);
                    if(across!=null&&level.hasChunkAt(previous)
                            &&PressBedStockPath.takesFrom(seat.getBlockState(),across.getOpposite())
                            &&level.getBlockEntity(previous) instanceof TransportBlockEntity belt){
                        var beltState=belt.getBlockState();
                        if(beltState.is(ContentRegistry.BELT.get())
                                &&beltState.getValue(TransportBlock.SLOPE)==TransportBlock.Slope.FLAT
                                &&TransportBlock.output(beltState)==across&&belt.entrySide()==across.getOpposite())
                            from=from.relative(across,PressBedStockPath.BILLET_FROM_CENTER);
                    }
                }
                var to=deck.add(target.getX()-at.getX(),0,target.getZ()-at.getZ());
                if(recessed&&seat.stagedDie()!=null){
                    center=t<.28?pocket.lerp(deck,t/.28):deck.lerp(to,(t-.28)/.72);
                    scale=(float)(.30+.23*Math.min(1,t/.28));
                }else if(recessed){
                    center=t<.72?from.lerp(deck,t/.72):deck.lerp(pocket,(t-.72)/.28);
                    scale=(float)(.53-.23*Math.max(0,(t-.72)/.28));
                }else center=from.lerp(to,t);
            }else if(recessed){
                center=pocket;scale=.30f;
            }
            int nativeStock=pressStock(item,fitted);
            if(nativeStock!=0){
                // Use the same actual ingot or drawn plate as the die under
                // the tool. Lower it only at the real die-owner seam, not
                // when the normal outside belt happens to cross the window.
                double onDie=launched?(seat.stagedDie()!=null?edge(t):fromDie?edge(1-t):0):0;
                double height=PressBedRoute.STOCK_Y+(DIE_SURFACE-PressBedRoute.STOCK_Y)*onDie;
                double pocketLift=recessed?Math.clamp((center.y-POCKET_CENTER)/(DECK_CENTER-POCKET_CENTER),0,1):1;
                double floor=POCKET_SURFACE+(height-POCKET_SURFACE)*pocketLift;
                double width=nativeStock==2?PressBedStockPath.PLATE_SCALE+(1-PressBedStockPath.PLATE_SCALE)*onDie:1;
                center=new Vec3(center.x,floor,center.z);
                scale=(float)(.39+(width-.39)*pocketLift);
            }else{
                Minecraft.getInstance().getItemModelResolver().updateForTopItem(state.items[i],item,ItemDisplayContext.FIXED,level,null,0);
            }
            double bottom=nativeStock!=0?0:fixedBottom(item);
            boolean sprite=Double.isNaN(bottom);
            if(nativeStock==0&&!sprite){
                // Baked block/item models use centered FIXED coordinates
                // with scale .5, before the seat's own visual stock scale.
                // Rest the flat object on the same paid path's support, not
                // at the taller sprite center (which floats a thin plate).
                double floor=PressBedRoute.STOCK_Y;
                if(recessed){
                    double lift=Math.clamp((center.y-POCKET_CENTER)/(DECK_CENTER-POCKET_CENTER),0,1);
                    floor=POCKET_SURFACE+(floor-POCKET_SURFACE)*lift;
                }
                center=new Vec3(center.x,nativeY(floor,bottom,scale),center.z);
            }
            state.drawn[i]=true;state.flatSprite[i]=sprite;state.nativeStock[i]=nativeStock;
            state.centers[i]=center;state.scales[i]=scale;
            if(launched&&t>0&&t<1){
                if(pusher||seat.stagedDie()!=null){
                    state.fork=face(at,pusher?previous:target);
                    state.travel=.23*Math.sin(Math.PI*t);
                }else if(!inlet&&previous!=null
                        &&seat.getBlockState().getValue(PressBedTransferBlock.FITTED)){
                    // The roller owns the real piece as it leaves the pusher.
                    // Show the short sideways mechanical stroke on that
                    // actual installed part, not an idle relay in the roller.
                    var out=face(previous,at);
                    var source=level.getBlockState(previous);
                    if(out!=null&&source.is(ContentRegistry.HALL_PRESS_PUSHER.get())
                            &&source.getValue(PressBedTransferBlock.FITTED)
                            &&source.getValue(PressBedTransferBlock.FACING)==out
                            &&(source.getValue(PressBedTransferBlock.ENTRY)&6)!=0){
                        state.fork=out;
                        state.forkAnchor=new Vec3(previous.getX()-at.getX(),0,previous.getZ()-at.getZ());
                        state.travel=sideStroke(t);
                    }
                }
            }
        }
    }

    private static int pressStock(ItemStack item,boolean fitted){
        if(!fitted||!item.isComponentsPatchEmpty())return 0;
        if(item.is(Items.IRON_INGOT))return 1;
        return item.is(ContentRegistry.IRON_PLATE.get())?2:0;
    }

    /// A small chamfer at the true transfer seam. The paid center still
    /// comes directly from the synchronized slide; this changes only height.
    private static double edge(double paid){
        return Math.clamp((paid-.75)/.25,0,1);
    }

    private static double sideStroke(double paid){
        // Push with the plate along the real centerline, then retract
        // underneath after the plate has moved onto the attached roller.
        double t=Math.clamp(paid,0,1);
        return t<=.58?.39*t/.58:.39*Math.pow((1-t)/.42,2);
    }

    /// Fixed-context sprites stand in XY, but the press's actual native
    /// plates and frame products are already authored on the rolling plane.
    /// Do not use block lighting or an arbitrary item's class to guess this.
    private static double fixedBottom(ItemStack item){
        if(item.is(ContentRegistry.IRON_PLATE.get())||item.is(ContentRegistry.STEEL_PLATE.get()))return 7;
        if(item.is(ContentRegistry.PLANT_FRAME_ITEM.get()))return .8;
        if(item.is(ContentRegistry.HALL_PRESS_BEAM_ITEM.get()))return 4.5;
        return Double.NaN;
    }
    private static double nativeY(double floor,double bottom,float scale){
        return floor+.003+(8-bottom)*scale/32;
    }

    private static @Nullable Direction face(BlockPos a,BlockPos b){
        for(var d:Direction.Plane.HORIZONTAL)if(a.relative(d).equals(b))return d;
        return null;
    }

    @Override public void submit(State s,PoseStack p,SubmitNodeCollector out,CameraRenderState camera){
        if(s.fork!=null){
            p.pushPose();p.translate(s.forkAnchor.x+.5,0,s.forkAnchor.z+.5);p.rotateDegrees(Axis.YP,180-s.fork.toYRot());p.translate(-.5,0,-.5-s.travel);
            var model=Minecraft.getInstance().getModelManager().getStandaloneModel(FORK);
            out.submitBlockModel(p,RenderTypes.solidMovingBlock(),List.of(model),TINT,s.lightCoords,OverlayTexture.NO_OVERLAY,0);
            p.popPose();
        }
        for(int i=0;i<s.drawn.length;i++)if(s.drawn[i]){
            p.pushPose();var at=s.centers[i];p.translate(at.x,at.y,at.z);
            int nativeStock=s.nativeStock[i];
            if(nativeStock!=0){
                p.scale(s.scales[i],s.scales[i],s.scales[i]);
                p.translate(-.5,0,-.5);
                PressHallMotion.drawStock(p,out,nativeStock,1,s.lightCoords,false);
            }else{
                if(s.flatSprite[i])p.rotateDegrees(Axis.XP,90);
                p.scale(s.scales[i],s.scales[i],s.scales[i]);
                s.items[i].submit(p,out,s.lightCoords,OverlayTexture.NO_OVERLAY,0);
            }
            p.popPose();
        }
    }
}
