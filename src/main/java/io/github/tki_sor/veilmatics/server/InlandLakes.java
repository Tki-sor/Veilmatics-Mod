package io.github.tki_sor.veilmatics.server;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.*;
import java.util.function.IntUnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.saveddata.*;

/// A pump on either bank spends the same original lake. Drainage and
/// spring recovery are saved apart from the blocks used to draw the water.
/// No lake causes background ticks or chunk loads when its district is idle.
final class InlandLakes extends SavedData {
    record View(LakeOutline.Pool pool,boolean pending,boolean artificial){
        static final View OPEN=new View(null,false,false),BOUNDARY=new View(null,true,false),DRY=new View(null,false,true);
    }
    private static final Map<ServerLevel,Survey> SURVEYS=new WeakHashMap<>();
    private static final int CACHE=12288, IN_FLIGHT=24;
    private record Sounding(int height,LakeOutline line){}
    private static final class Survey {
        final LinkedHashMap<Long,View> read=new LinkedHashMap<>(128,.75f,true);
        final LinkedHashMap<Long,Sounding> jobs=new LinkedHashMap<>(8,.75f,true);
        final LinkedHashMap<Long,Integer> probes=new LinkedHashMap<>(128,.75f,true);
        long step=Long.MIN_VALUE;int budget;
        net.minecraft.world.level.biome.NoiseBiomeResolver biomes;
        void remember(long key,View v){read.put(key,v);if(read.size()>CACHE)read.pollFirstEntry();}
        int measure(ServerLevel l,int x,int y,int z){
            long k=BlockPos.asLong(x,y,z);var known=probes.get(k);if(known!=null)return known;
            var cs=l.getChunkSource();var g=cs.getGenerator();int d;
            if(g instanceof IndustrialGenerator){var seed=cs.randomState().seed();d=y==IndustrialTerrain.waterline(seed,x,z)?Math.max(0,y-IndustrialTerrain.surface(seed,x,z)):0;}
            else if(g instanceof ValleyGenerator)d=y==ValleyTerrain.RIVER_LEVEL?Math.max(0,y-ValleyTerrain.surface(x,z)):0;
            else{
                var column=g.getBaseColumn(x,z,l,cs.randomState());
                if(y<=l.getMinY()||y>=l.getMaxY()||!column.getBlock(y).getFluidState().is(Fluids.WATER)||
                        !column.getBlock(y+1).isAir()||column.findTopSolidBlockY()>=y)d=0;
                else{
                    if(biomes==null)biomes=g.getBiomeSource().createCachingResolver(cs.randomState());
                    var nativeBiome=biomes.getNoiseBiome(Math.floorDiv(x,4),Math.floorDiv(y,4),Math.floorDiv(z,4));
                    if(nativeBiome.is(BiomeTags.IS_OCEAN)||nativeBiome.is(Biomes.RIVER)||nativeBiome.is(Biomes.FROZEN_RIVER))d=-1;
                    else{d=1;while(d<16 && y-d>=l.getMinY() && column.getBlock(y-d).getFluidState().is(Fluids.WATER))d++;}
                }
            }
            probes.put(k,d);if(probes.size()>CACHE)probes.pollFirstEntry();return d;
        }
        View at(ServerLevel l,BlockPos p,boolean cheap){
            long k=p.asLong(),now=l.getGameTime();var view=read.get(k);if(view!=null)return view;
            if(step!=now){step=now;budget=cheap?320:6;}
            var job=jobs.get(k);
            if(job==null){
                // Do not start a separate sounding for each adjacent intake.
                for(var known:jobs.values())if(known.height==p.getY()&&known.line.wet.contains(LakeOutline.key(p.getX(),p.getZ()))){job=known;break;}
            }
            if(job==null){
                if(budget==0)return View.BOUNDARY;
                budget--;int wet=measure(l,p.getX(),p.getY(),p.getZ());
                if(wet<=0){var origin=wet==0?View.DRY:View.OPEN;remember(k,origin);return origin;}
                job=new Sounding(p.getY(),new LakeOutline(p.getX(),p.getZ()));jobs.put(k,job);
                if(jobs.size()>IN_FLIGHT)jobs.pollFirstEntry();
            }
            var j=job;budget-=j.line.sample((x,z)->measure(l,x,j.height,z),budget);
            if(!j.line.finished)return View.BOUNDARY;
            var answer=j.line.pool==null?View.OPEN:new View(j.line.pool,false,false);
            remember(k,answer);for(long col:j.line.wet)remember(BlockPos.asLong(LakeOutline.x(col),j.height,LakeOutline.z(col)),answer);
            jobs.values().removeIf(active->active==j);
            return answer;
        }
    }
    static boolean waterWorld(ServerLevel l){
        return l.dimension()==Level.OVERWORLD;
    }
    static View lookup(ServerLevel l,BlockPos p){
        if(!waterWorld(l)||!l.getServer().isSameThread()||!l.isLoaded(p))return View.OPEN;
        return inspect(l,p);
    }
    // Surveying original terrain never forces neighboring chunks to load.
    static View inspect(ServerLevel l,BlockPos p){
        if(!l.isLoaded(p)||!l.getServer().isSameThread())return View.OPEN;
        var block=l.getBlockState(p);if(!block.is(Blocks.WATER)||!block.getFluidState().isSource())return View.OPEN;
        var cs=l.getChunkSource();var gen=cs.getGenerator();boolean cheap=gen instanceof IndustrialGenerator||gen instanceof ValleyGenerator;
        if(!cheap){
            if(!(gen instanceof NoiseBasedChunkGenerator))return View.OPEN;
        }
        return SURVEYS.computeIfAbsent(l,ignored->new Survey()).at(l,p,cheap);
    }
    private record Balance(long anchor,int left,long at){
        static final Codec<Balance> CODEC=RecordCodecBuilder.create(i->i.group(
                Codec.LONG.fieldOf("shore").forGetter(Balance::anchor),Codec.intRange(0,LakeOutline.LIMIT*16000).fieldOf("water_mb").forGetter(Balance::left),
                Codec.LONG.fieldOf("tick").forGetter(Balance::at)).apply(i,Balance::new));
        int available(long now,LakeOutline.Pool s){
            if(now<=at)return Math.min(left,s.volume());
            long elapsed=Math.min((long)s.volume(),Math.floorDiv(now,20)-Math.floorDiv(at,20));
            return (int)Math.min(s.volume(),left+elapsed*s.seepage());
        }
    }
    private static final Codec<InlandLakes> CODEC=Balance.CODEC.listOf().fieldOf("shorelines").codec()
            .xmap(InlandLakes::new,l->List.copyOf(l.used.values()));
    private final Map<Long,Balance> used=new HashMap<>();
    private InlandLakes(){}private InlandLakes(List<Balance> entries){for(var e:entries)used.put(e.anchor,e);}
    private static SavedDataType<InlandLakes> page(LakeOutline.Pool s){
        return new SavedDataType<>(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"inland_lakes/"+Math.floorDiv(s.ax(),512)+"_"+Math.floorDiv(s.az(),512)),InlandLakes::new,CODEC);
    }
    static int available(ServerLevel l,int y,LakeOutline.Pool s){
        var store=l.getDataStorage().get(page(s));var b=store==null?null:store.used.get(BlockPos.asLong(s.ax(),y,s.az()));
        return b==null?s.volume():b.available(l.getGameTime(),s);
    }
    private static final ScopedValue<Boolean> PAYING=ScopedValue.newInstance();
    static int deliver(ServerLevel l,int y,LakeOutline.Pool s,int requested,boolean whole,IntUnaryOperator receive){
        if(requested<=0||PAYING.isBound())return 0;
        int water=available(l,y,s),offer=Math.min(water,requested);
        if(offer==0||whole&&offer<requested)return 0;
        int n=ScopedValue.where(PAYING,true).call(()->receive.applyAsInt(offer));
        if(n<0||n>offer)throw new IllegalStateException("Invalid lakeside delivery "+n+" of "+offer);
        if(n>0){var book=l.getDataStorage().computeIfAbsent(page(s));long k=BlockPos.asLong(s.ax(),y,s.az());
            book.used.put(k,new Balance(k,water-n,l.getGameTime()));book.setDirty();}
        return n;
    }
}
