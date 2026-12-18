package io.github.tki_sor.veilmatics.server;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.*;
import java.util.function.IntUnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/// A river's available flow belongs to the landscape, not to a count of pumps.
/// No global tick or per-water-block inventory: advance the local account when
/// it is actually observed, and save only the catchments that supplied water.
public final class RiverReach extends SavedData {
    static final int DEPTH_MB=12000, RECOVERY_MB=20;
    private static final int REACH=64, PAGE=32;
    private static final ScopedValue<Boolean> BOOKING=ScopedValue.newInstance();
    private record Bed(int cell,int left,long at){
        static final Codec<Bed> CODEC=RecordCodecBuilder.create(i->i.group(
                Codec.intRange(0,PAGE*PAGE-1).fieldOf("cell").forGetter(Bed::cell),
                Codec.intRange(0,DEPTH_MB).fieldOf("water").forGetter(Bed::left),
                Codec.LONG.fieldOf("time").forGetter(Bed::at)).apply(i,Bed::new));
        int available(long now){
            if(now<=at)return left;
            if(now-at>=Math.ceilDiv(DEPTH_MB-left,RECOVERY_MB))return DEPTH_MB;
            return left+(int)(now-at)*RECOVERY_MB;
        }
    }
    private static final Codec<RiverReach> CODEC=Bed.CODEC.listOf(0,PAGE*PAGE).fieldOf("rivers").codec()
            .xmap(RiverReach::new,book->List.copyOf(book.used.values()));
    private final Map<Integer,Bed> used=new HashMap<>();
    private RiverReach(){}
    private RiverReach(List<Bed> beds){for(var b:beds)used.put(b.cell,b);}
    static boolean source(ServerLevel level,BlockPos pos){
        if(!InlandLakes.waterWorld(level)||pos.getY()!=level.getSeaLevel()-1||!level.isLoaded(pos))return false;
        var block=level.getBlockState(pos);
        if(!block.is(Blocks.WATER)||!block.getFluidState().isSource())return false;
        var biome=level.getBiome(pos);return biome.is(Biomes.RIVER)||biome.is(Biomes.FROZEN_RIVER);
    }
    private record Address(SavedDataType<RiverReach> page,int cell){}
    private static Address at(BlockPos p){
        int x=Math.floorDiv(p.getX(),REACH),z=Math.floorDiv(p.getZ(),REACH);
        var id=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"river_reaches/"+Math.floorDiv(x,PAGE)+"_"+Math.floorDiv(z,PAGE));
        return new Address(new SavedDataType<>(id,RiverReach::new,CODEC),Math.floorMod(x,PAGE)+PAGE*Math.floorMod(z,PAGE));
    }
    private static int available(ServerLevel l,Address a){
        var book=l.getDataStorage().get(a.page);var bed=book==null?null:book.used.get(a.cell);
        return bed==null?DEPTH_MB:bed.available(l.getGameTime());
    }
    static int available(ServerLevel l,BlockPos p){
        if(!l.getServer().isSameThread())return 0;
        var lake=InlandLakes.lookup(l,p);if(lake.pool()!=null)return InlandLakes.available(l,p.getY(),lake.pool());
        return !lake.pending()&&!lake.artificial()&&source(l,p)?available(l,at(p)):0;
    }
    /// Delivery callbacks are synchronous and must report only accepted water.
    /// Nested observations are safe; a nested debit cannot spend the same flow.
    static int draw(ServerLevel l,BlockPos p,int requested,boolean whole,IntUnaryOperator delivery){
        if(requested<=0||BOOKING.isBound()||!l.getServer().isSameThread())return 0;
        var lake=InlandLakes.lookup(l,p);
        if(lake.pool()!=null)return ScopedValue.where(BOOKING,true).call(()->InlandLakes.deliver(l,p.getY(),lake.pool(),requested,whole,delivery));
        if(lake.pending()||lake.artificial()||!source(l,p))return 0;
        var a=at(p);int stock=available(l,a),offer=Math.min(stock,requested);
        if(offer==0||whole&&offer<requested)return 0;
        int delivered=ScopedValue.where(BOOKING,true).call(()->delivery.applyAsInt(offer));
        if(delivered<0||delivered>offer)throw new IllegalStateException("Invalid river delivery: "+delivered+"/"+offer);
        if(delivered==0)return 0;
        var book=l.getDataStorage().computeIfAbsent(a.page);book.used.put(a.cell,new Bed(a.cell,stock-delivered,l.getGameTime()));
        book.setDirty();return delivered;
    }
}
