package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.client.core.registries.ClientRegistries;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.CanalLockEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// A wet shaft follows the surveyed floor polygon. Only its paid volume and
/// one actual cargo sample move; rails and banks are baked native models.
@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
public final class CanalLiftRenderer implements BlockEntityRenderer<CanalLockEntity,CanalLiftRenderer.View> {
    private record Skin(int[] cells,int tier,int base,long check,java.util.List<Wall> walls){}
    private record Wall(int x,int z,int dx,int dz,int lo,int hi){}
    private final java.util.WeakHashMap<CanalLockEntity,Skin> jackets=new java.util.WeakHashMap<>();
    private final DeckIcons icons;private final java.util.WeakHashMap<int[],int[]> outlines=new java.util.WeakHashMap<>();
    private CanalLiftRenderer(BlockEntityRendererProvider.Context ctx){icons=new DeckIcons(ctx.itemModelResolver());}
    @SubscribeEvent public static void register(RegisterEvent e){e.register(ClientRegistries.BLOCK_ENTITY_RENDERER,ContentRegistry.CANAL_LIFT_BODY.getId(),()->(BlockEntityRendererProvider<CanalLockEntity,View>)CanalLiftRenderer::new);}
    public static final class View extends BlockEntityRenderState {int[] xy=new int[0],masks=new int[0];java.util.List<Wall> walls=java.util.List.of();float water,base,cap;@Nullable ItemStackRenderState cargo;}
    @Override public View createRenderState(){return new View();}
    @Override public AABB getRenderBoundingBox(CanalLockEntity e){
        int[] a=e.floor();var p=e.getBlockPos();var box=new AABB(p);
        for(int n=0;n<a.length;n+=2){var q=p.offset(a[n],e.base(),a[n+1]);box=box.minmax(new AABB(q).expandTowards(0,17,0));}return box;
    }
    @Override public void extractRenderState(CanalLockEntity e,View v,float partial,Vec3 eye,ModelFeatureRenderer.@Nullable CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(e,v,partial,eye,overlay);var l=e.getLevel();v.xy=e.floor();v.cargo=null;
        if(l==null||v.xy.length==0||e.width()==0){v.xy=new int[0];return;}
        v.masks=outlines.computeIfAbsent(v.xy,CanalLiftRenderer::edges);
        var skin=jackets.get(e);long now=l.getGameTime();
        if(skin==null||skin.check()<=now||skin.tier()!=e.rise()||skin.base()!=e.base()||!java.util.Arrays.equals(skin.cells(),v.xy)){
            var rows=new java.util.ArrayList<Wall>();var root=e.getBlockPos();
            for(int i=0;i<v.xy.length;i+=2)for(var face:net.minecraft.core.Direction.Plane.HORIZONTAL){
                int x=v.xy[i],z=v.xy[i+1],dx=face.getStepX(),dz=face.getStepZ();
                if(java.util.stream.IntStream.range(0,v.xy.length/2).anyMatch(j->v.xy[j*2]==x+dx&&v.xy[j*2+1]==z+dz))continue;
                int lo=-1;for(int y=0;y<=e.rise();y++){
                    var q=root.offset(x+dx,e.base()+y,z+dz);
                    var st=y==e.rise()||!l.hasChunkAt(q)?null:l.getBlockState(q);
                    boolean wet=st!=null&&st.hasProperty(io.github.tki_sor.veilmatics.server.MillGantryFrame.LOCK_PIER)&&st.getValue(io.github.tki_sor.veilmatics.server.MillGantryFrame.LOCK_PIER);
                    if(wet&&lo<0)lo=y;else if(!wet&&lo>=0){rows.add(new Wall(x,z,dx,dz,e.base()+lo,e.base()+y));lo=-1;}
                }
            }
            skin=new Skin(v.xy,e.rise(),e.base(),now+36,java.util.List.copyOf(rows));jackets.put(e,skin);
        }
        v.walls=skin.walls();var p=e.getBlockPos();v.base=e.base();v.cap=(float)(WorkshopCutaway.upperEdge()-p.getY());
        float blend=Math.clamp((l.getGameTime()-e.motionTime()+partial)/5f,0,1);float mb=e.previousWater()+(e.water()-e.previousWater())*blend;
        v.water=v.base+mb/(1000*e.width());if(v.water+0.27<v.cap&&eye.distanceToSqr(p.getX()+.5,p.getY()+v.water,p.getZ()+.5)<32*32)v.cargo=icons.parcel(e.cargo(),l);
    }
    @Override public void submit(View v,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){submitLift(v,pose,out);}
    static int[] edges(int[] xy){int[] masks=new int[xy.length/2];for(int i=0;i<xy.length;i+=2){int mask=63;
            for(int j=0;j<xy.length;j+=2){int x=xy[j]-xy[i],z=xy[j+1]-xy[i+1];if(z==0&&x==-1)mask&=~4;else if(z==0&&x==1)mask&=~8;else if(x==0&&z==-1)mask&=~16;else if(x==0&&z==1)mask&=~32;}
            masks[i/2]=mask;}return masks;}
    static void submitLift(View v,PoseStack pose,SubmitNodeCollector out){
        if(v.xy.length<2||v.base>=v.cap)return;float y=v.water;int light=v.lightCoords;int[] coords=v.xy;
        out.submitCustomGeometry(pose,RenderTypes.entityTranslucentCull(LiquidMesh.SPRITE),(m,b)->{
            // The liner is behind the trestles only on the actual wet side.
            // Dry outer trusses stay hollow and no sheet is drawn across a door or valve.
            for(var w:v.walls){
                float hi=Math.min(w.hi,v.cap-.008f);if(hi<=w.lo)continue;
                float x0=w.x+.01f,z0=w.z+.01f,x1=w.x+.99f,z1=w.z+.99f;
                if(w.dx!=0){x0=w.x+(w.dx<0?-.045f:1.015f);x1=x0+.03f;}else{z0=w.z+(w.dz<0?-.045f:1.015f);z1=z0+.03f;}
                LiquidMesh.volume(m,b,light,x0,w.lo+.004f,z0,x1,hi,z1,0x64849a9a,0x5456767a,0x46405c65);
                LiquidMesh.volume(m,b,light,x0,w.lo+.015f,z0,x1,Math.min(hi,w.lo+.075f),z1,0xff485755,0xff364346,0xff243137);
            }
            for(int n=0;n<coords.length;n+=2){float x=coords[n],z=coords[n+1];float h=Math.min(y,v.cap-.004f);
                int edge=v.masks[n/2];if(h>v.base+.005f)LiquidMesh.joinedVolume(edge,m,b,light,x,v.base+.002f,z,x+1,h,z+1,0x99476977,0x882c515d,0x882d4148);
                if(y+.27f>v.cap)continue;
                LiquidMesh.joinedVolume(edge,m,b,light,x+((edge&4)!=0?.045f:0),y+.02f,z+((edge&16)!=0?.055f:0),x+((edge&8)!=0?.955f:1),y+.17f,z+((edge&32)!=0?.945f:1),0xff38525b,0xff263c44,0xff192b31);
                for(int k=0;k<3;k++)LiquidMesh.volume(m,b,light,x+.065f,y+.17f,z+.075f+k*.285f,x+.935f,y+.228f,z+.335f+k*.285f,0xff647878,0xff455b61,0xff2c4148);
                LiquidMesh.volume(m,b,light,x+.063f,y+.228f,z+.085f,x+.13f,y+.244f,z+.91f,0xffb78861,0xff806047,0xff42464a);
            }
        });
        if(v.cargo!=null){pose.pushPose();pose.translate(coords[0]+.53f,y+.245f,coords[1]+.48f);CarriedPart.bed(v.cargo,pose,out,light,.62f,.62f,false);pose.popPose();}
    }
}
