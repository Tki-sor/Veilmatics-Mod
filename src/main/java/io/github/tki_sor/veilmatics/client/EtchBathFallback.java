package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.EtchBathLayout;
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

/// The baked construction part stays until this particular client owns the
/// verified whole-vessel model. Never hide a distant bath just because a server
/// changed its formed bit: the controller's chunk or view might not be here yet.
@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
@SuppressWarnings("deprecation")
public final class EtchBathFallback implements BlockStateModel {
    private record Live(EtchingGallery owner,EtchBathLayout layout,Set<BlockPos> cells,Set<ChunkPos> chunks) {}
    private static final HashMap<BlockPos,Live> BY_CONTROLLER=new HashMap<>();
    private static final ConcurrentHashMap<BlockPos,Live> BAKED_SKIP=new ConcurrentHashMap<>();
    private static volatile ClientLevel scene;
    private final BlockStateModel raw;

    private EtchBathFallback(BlockStateModel raw){this.raw=raw;}

    @SubscribeEvent public static void bake(ModelEvent.ModifyBakingResult e){
        for(var state:ContentRegistry.ETCHING_BATH.get().getStateDefinition().getPossibleStates())
            if(state.getValue(VoxelPlantBlock.FORMED))e.getBakingResult().blockStateModels()
                    .computeIfPresent(state,(s,m)->new EtchBathFallback(m));
    }

    /// Call when a real synchronized MachineView has been decoded and the hull
    /// can be submitted. Call again after chunk loads; unchanged layouts cost a
    /// single identity check. Returns false if the older baked model must stay.
    public static boolean claim(EtchingGallery owner,EtchBathLayout layout){
        var client=Minecraft.getInstance();
        if(!client.isSameThread()||!(owner.getLevel() instanceof ClientLevel l)||l!=client.level)return false;
        scene(l);
        var anchor=owner.getBlockPos();
        var prior=BY_CONTROLLER.get(anchor);
        if(prior!=null&&prior.owner==owner&&prior.layout==layout)return true;
        if(prior!=null)stop(anchor);
        if(layout.basins().index().isEmpty()||l.getBlockEntity(anchor)!=owner)return false;
        var cells=new HashSet<BlockPos>();
        var chunks=new HashSet<ChunkPos>();
        chunks.add(ChunkPos.containing(anchor));
        for(var relative:layout.basins().index().keySet()){
            var at=anchor.offset(relative.x(),relative.y(),relative.z());
            if(!l.hasChunkAt(at)||BAKED_SKIP.containsKey(at))return false;
            var s=l.getBlockState(at);
            if(!(s.getBlock() instanceof EtchingPart.Bath)||!s.getValue(VoxelPlantBlock.FORMED))return false;
            cells.add(at);chunks.add(ChunkPos.containing(at));
        }
        var live=new Live(owner,layout,Set.copyOf(cells),Set.copyOf(chunks));
        BY_CONTROLLER.put(anchor,live);
        for(var at:cells)BAKED_SKIP.put(at,live);
        dirty(cells);
        return true;
    }

    public static void release(EtchingGallery owner){
        var c=Minecraft.getInstance();
        if(c.isSameThread()){
            var p=owner.getBlockPos();var present=BY_CONTROLLER.get(p);if(present!=null&&present.owner==owner)stop(p);
        }
    }

    private static void scene(ClientLevel level){
        if(scene==level)return;
        BY_CONTROLLER.clear();BAKED_SKIP.clear();scene=level;
    }

    private static void stop(BlockPos anchor){
        var stale=BY_CONTROLLER.remove(anchor);
        if(stale==null)return;
        for(var at:stale.cells)BAKED_SKIP.remove(at,stale);
        dirty(stale.cells);
    }

    private static void dirty(Set<BlockPos> cells){
        var c=Minecraft.getInstance();
        if(c.level!=scene||c.levelExtractor==null)return;
        var sections=new HashSet<SectionPos>();
        for(var at:cells)sections.add(SectionPos.of(at));
        for(var section:sections)c.levelExtractor.setSectionDirty(section.x(),section.y(),section.z());
    }

    @SubscribeEvent public static void unload(ChunkEvent.Unload e){
        if(e.getLevel()!=scene)return;
        var client=Minecraft.getInstance();var chip=e.getChunk().getPos();var origin=scene;
        Runnable releaseChunk=()->{
            if(scene!=origin)return;
            var stale=BY_CONTROLLER.entrySet().stream().filter(x->x.getValue().chunks.contains(chip)).map(java.util.Map.Entry::getKey).toList();
            for(var anchor:stale)stop(anchor);
        };
        if(client.isSameThread())releaseChunk.run();else client.execute(releaseChunk);
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post e){
        var level=Minecraft.getInstance().level;
        scene(level);
        // Only owners, never the footprint or all entities in the world.
        var dropped=BY_CONTROLLER.entrySet().stream().filter(x->x.getValue().owner.isRemoved())
                .map(java.util.Map.Entry::getKey).toList();
        for(var p:dropped)stop(p);
    }

    @Override public void collectParts(BlockAndTintGetter level,BlockPos at,BlockState state,RandomSource random,
                                       List<BlockStateModelPart> out){
        if(at==null||level==null||!state.getValue(VoxelPlantBlock.FORMED)||!BAKED_SKIP.containsKey(at))
            raw.collectParts(level,at,state,random,out);
    }

    @Override public void collectParts(RandomSource random,List<BlockStateModelPart> out){raw.collectParts(random,out);}
    @Override public Material.Baked particleMaterial(){return raw.particleMaterial();}
    @Override public int materialFlags(){return raw.materialFlags();}
}
