package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.EtchingGallery;
import io.github.tki_sor.veilmatics.server.EtchingPart;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;

/// Replace exactly the formed rails covered by the active, validated mesh.
/// Unbound rail pieces remain visible. Draw fail-safe parts on missing data.
@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
@SuppressWarnings("deprecation")
final class EtchGuideFallback implements BlockStateModel {
    private record Claim(EtchingGallery owner,EtchGantryBody body,Set<BlockPos> cells,Set<ChunkPos> chunks) {}
    private static final HashMap<BlockPos,Claim> BY_MACHINE=new HashMap<>();
    private static final ConcurrentHashMap<BlockPos,Claim> UNDER_MODEL=new ConcurrentHashMap<>();
    private static ClientLevel scene;
    private final BlockStateModel raw;

    private EtchGuideFallback(BlockStateModel raw){this.raw=raw;}

    @SubscribeEvent public static void bake(ModelEvent.ModifyBakingResult e){
        for(var state:ContentRegistry.ETCHING_GANTRY_RAIL.get().getStateDefinition().getPossibleStates())
            if(state.getValue(VoxelPlantBlock.FORMED))e.getBakingResult().blockStateModels()
                    .computeIfPresent(state,(s,m)->new EtchGuideFallback(m));
    }

    static boolean claim(EtchingGallery owner,EtchGantryBody layout){
        var game=Minecraft.getInstance();
        if(!game.isSameThread()||!(owner.getLevel() instanceof ClientLevel l)||game.level!=l)return false;
        scene(l);
        var origin=owner.getBlockPos();var existing=BY_MACHINE.get(origin);
        if(existing!=null&&existing.owner==owner&&existing.body==layout)return true;
        if(existing!=null)stop(origin);
        if(layout.empty()||l.getBlockEntity(origin)!=owner)return false;
        var cells=new HashSet<BlockPos>();
        var chunks=new HashSet<ChunkPos>();
        chunks.add(ChunkPos.containing(origin));
        for(var offset:layout.nodes()){
            var at=origin.offset(offset);
            if(!l.hasChunkAt(at)||UNDER_MODEL.containsKey(at))return false;
            var state=l.getBlockState(at);
            if(!(state.getBlock() instanceof EtchingPart.GantryRail)||!state.getValue(VoxelPlantBlock.FORMED))return false;
            cells.add(at);chunks.add(ChunkPos.containing(at));
        }
        var live=new Claim(owner,layout,Set.copyOf(cells),Set.copyOf(chunks));
        BY_MACHINE.put(origin,live);
        for(var at:cells)UNDER_MODEL.put(at,live);
        dirty(cells);
        return true;
    }

    static void release(EtchingGallery owner){
        if(!Minecraft.getInstance().isSameThread())return;
        var p=owner.getBlockPos();var current=BY_MACHINE.get(p);
        if(current!=null&&current.owner==owner)stop(p);
    }

    private static void scene(ClientLevel level){
        if(scene==level)return;
        BY_MACHINE.clear();UNDER_MODEL.clear();scene=level;
    }

    private static void stop(BlockPos origin){
        var item=BY_MACHINE.remove(origin);
        if(item==null)return;
        for(var at:item.cells)UNDER_MODEL.remove(at,item);
        dirty(item.cells);
    }

    private static void dirty(Set<BlockPos> cells){
        var c=Minecraft.getInstance();
        if(c.level!=scene||c.levelExtractor==null)return;
        var sections=new HashSet<SectionPos>();
        for(var at:cells)sections.add(SectionPos.of(at));
        for(var section:sections)c.levelExtractor.setSectionDirty(section.x(),section.y(),section.z());
    }

    @SubscribeEvent public static void unload(ChunkEvent.Unload e){
        // Process the client event on the extraction owner thread.
        if(!(e.getLevel() instanceof ClientLevel level))return;
        var client=Minecraft.getInstance();var chunk=e.getChunk().getPos();
        Runnable release=()->{
            if(scene!=level)return;
            var owners=BY_MACHINE.entrySet().stream().filter(c->c.getValue().chunks.contains(chunk))
                    .map(java.util.Map.Entry::getKey).toList();
            for(var p:owners)stop(p);
        };
        if(client.isSameThread())release.run();else client.execute(release);
    }

    @SubscribeEvent public static void clean(ClientTickEvent.Post event){
        scene(Minecraft.getInstance().level);
        var owners=BY_MACHINE.entrySet().stream().filter(c->c.getValue().owner.isRemoved())
                .map(java.util.Map.Entry::getKey).toList();
        for(var p:owners)stop(p);
    }

    @Override public void collectParts(BlockAndTintGetter level,BlockPos at,BlockState state,RandomSource random,
                                       List<BlockStateModelPart> out){
        if(at==null||level==null||!state.getValue(VoxelPlantBlock.FORMED)||!UNDER_MODEL.containsKey(at))
            raw.collectParts(level,at,state,random,out);
    }
    @Override public void collectParts(RandomSource random,List<BlockStateModelPart> out){raw.collectParts(random,out);}
    @Override public Material.Baked particleMaterial(){return raw.particleMaterial();}
    @Override public int materialFlags(){return raw.materialFlags();}
}
