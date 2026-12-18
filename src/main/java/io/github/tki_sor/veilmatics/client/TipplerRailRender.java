package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.ShuttleDockEntity;
import io.github.tki_sor.veilmatics.server.TipplerPart;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ModelEvent;

/// The cradle draws the one rail it actually rotates. No custom track or
/// collision block is needed; adjacent rails and all vanilla physics are untouched.
@EventBusSubscriber(modid="veilmatics",value=Dist.CLIENT)
final class TipplerRailRender implements BlockStateModel {
    private static final ConcurrentHashMap<BlockPos,ShuttleDockEntity> CLAIMS=new ConcurrentHashMap<>();
    private static ClientLevel scene;
    private final BlockStateModel fallback;
    private TipplerRailRender(BlockStateModel fallback){this.fallback=fallback;}

    @SubscribeEvent static void bake(ModelEvent.ModifyBakingResult e){
        for(var rail:List.of(Blocks.RAIL,Blocks.POWERED_RAIL,Blocks.DETECTOR_RAIL,Blocks.ACTIVATOR_RAIL))
            for(var s:rail.getStateDefinition().getPossibleStates()){
                var shape=s.getValue(((BaseRailBlock)rail).getShapeProperty());
                if(shape==RailShape.NORTH_SOUTH||shape==RailShape.EAST_WEST)e.getBakingResult().blockStateModels()
                        .computeIfPresent(s,(key,model)->new TipplerRailRender(model));
            }
    }

    private static void scene(ClientLevel next){
        if(scene==next)return;
        CLAIMS.clear();
        scene=next;
    }

    static void claim(ShuttleDockEntity owner){
        var m=Minecraft.getInstance();
        if(!m.isSameThread()||!(owner.getLevel() instanceof ClientLevel level)||level!=m.level)return;
        scene(level);
        var at=owner.getBlockPos().relative(owner.face());
        if(CLAIMS.get(at)==owner||!valid(owner,at))return;
        CLAIMS.put(at,owner);dirty(at);
    }

    private static boolean valid(ShuttleDockEntity dock,BlockPos rail){
        if(scene==null||dock.isRemoved()||!dock.tippler.attached()||!scene.hasChunkAt(rail)
                ||!dock.getBlockPos().relative(dock.face()).equals(rail))return false;
        var built=scene.getBlockState(rail.below());
        if(!built.is(ContentRegistry.TIPPLER_CRADLE.get())||built.getValue(TipplerPart.FACE).getAxis()!=dock.face().getAxis())return false;
        var s=scene.getBlockState(rail);
        if(!(s.is(Blocks.RAIL)||s.is(Blocks.POWERED_RAIL)||s.is(Blocks.DETECTOR_RAIL)||s.is(Blocks.ACTIVATOR_RAIL)))return false;
        var shape=s.getValue(((BaseRailBlock)s.getBlock()).getShapeProperty());
        return dock.face().getStepX()==0?shape==RailShape.NORTH_SOUTH:shape==RailShape.EAST_WEST;
    }

    @SubscribeEvent static void clean(ClientTickEvent.Post event){
        var m=Minecraft.getInstance();scene(m.level);
        for(var e:CLAIMS.entrySet()){
            var rail=e.getKey();var dock=e.getValue();var pos=dock.getBlockPos();var cam=m.gameRenderer.mainCamera().position();
            if(!valid(dock,rail)||cam.distanceToSqr(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)>64*64)
                if(CLAIMS.remove(rail,dock))dirty(rail);
        }
    }

    private static void dirty(BlockPos p){
        var m=Minecraft.getInstance();
        if(m.level!=scene||m.levelExtractor==null)return;
        var s=SectionPos.of(p);m.levelExtractor.setSectionDirty(s.x(),s.y(),s.z());
    }

    @Override public void collectParts(BlockAndTintGetter view,BlockPos pos,BlockState state,RandomSource random,List<BlockStateModelPart> out){
        if(pos==null||view==null||!CLAIMS.containsKey(pos))fallback.collectParts(view,pos,state,random,out);
    }
    @Override public void collectParts(RandomSource random,List<BlockStateModelPart> out){fallback.collectParts(random,out);}
    @Override public Material.Baked particleMaterial(){return fallback.particleMaterial();}
    @Override public int materialFlags(){return fallback.materialFlags();}
}
