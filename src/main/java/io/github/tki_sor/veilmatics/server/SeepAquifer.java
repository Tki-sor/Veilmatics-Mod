package io.github.tki_sor.veilmatics.server;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/// Sparse, shared groundwater accounts. Dry weather cannot refill one by unloading,
/// adding a second well, switching screens or setting the world time forward.
/// No terrain or individual well is ticked to apply regional recharge.
@EventBusSubscriber(modid="veilmatics")
final class SeepAquifer extends SavedData {
    record Field(int x,int z,int top,int capacity,int recharge) {
        int reserve(int screenY){return  Math.clamp(screenY-top+3,0,4)*capacity/4;}
    }
    private static long mix(long x){x=(x^(x>>>30))*0xbf58476d1ce4e5b9L;x=(x^(x>>>27))*0x94d049bb133111ebL;return x^(x>>>31);}
    static Field field(ServerLevel l,BlockPos p){
        int x=Math.floorDiv(p.getX(),64),z=Math.floorDiv(p.getZ(),64);
        long k=mix(l.getSeed()^0x5c4a27d9ff17ad95L^((long)x<<32)^Integer.toUnsignedLong(z));
        int head=Math.max(l.getMinY()+5,l.getSeaLevel()-3-(int)(k>>>60));
        // Interiors are predictable from a sample; shifting a shaft by one block
        // in the same catchment does not reroll the vein, table or local climate.
        // Leave dry ground worth surveying. Every two-by-two district keeps
        // one guaranteed wet field so a poor spawn still has a discoverable alternative.
        boolean dry=(k&7)==0&&(Math.floorMod(x,2)!=0||Math.floorMod(z,2)!=0);
        int cap=dry?0:(9+3*(int)(k>>>53&7))*1000;
        return new Field(x,z,head,cap,3+(int)(k>>>50&3));
    }
    private record Debit(int slot,int left,long rain,boolean replenishes){
        static final Codec<Debit> CODEC=RecordCodecBuilder.create(i->i.group(
                Codec.intRange(0,1023).fieldOf("cell").forGetter(Debit::slot),Codec.intRange(0,30000).fieldOf("left").forGetter(Debit::left),
                Codec.LONG.fieldOf("rain").forGetter(Debit::rain),Codec.BOOL.fieldOf("replenishes").forGetter(Debit::replenishes)).apply(i,Debit::new));
        int stock(Field f,long epoch){
            long elapsed=replenishes?Math.min(40000,Math.max(0,epoch-rain)):0;
            return (int)Math.min(f.capacity,left+elapsed*f.recharge);
        }
    }
    private static final class Weather extends SavedData {
        long pulses;Weather(){} Weather(long n){pulses=Math.max(0,n);}
        static final Codec<Weather> CODEC=Codec.LONG.fieldOf("rain_seconds").codec().xmap(Weather::new,w->w.pulses);
        static final SavedDataType<Weather> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("veilmatics","aquifer_rain"),Weather::new,CODEC);
    }
    @SubscribeEvent public static void rain(LevelTickEvent.Post event){
        if(!(event.getLevel() instanceof ServerLevel l)||l.dimension()!=Level.OVERWORLD||l.getGameTime()%20!=0||!l.isRaining())return;
        var w=l.getDataStorage().get(Weather.TYPE);if(w!=null){w.pulses++;w.setDirty();}
    }
    private static final Codec<SeepAquifer> CODEC=Debit.CODEC.listOf(0,1024).fieldOf("beds").codec().xmap(SeepAquifer::new,a->List.copyOf(a.used.values()));
    private final Map<Integer,Debit> used=new HashMap<>();
    private SeepAquifer(){}private SeepAquifer(List<Debit> rows){for(var d:rows)used.put(d.slot,d);}
    private static SavedDataType<SeepAquifer> page(Field f){return new SavedDataType<>(Identifier.fromNamespaceAndPath("veilmatics","aquifers/"+Math.floorDiv(f.x,32)+"_"+Math.floorDiv(f.z,32)),SeepAquifer::new,CODEC);}
    private static int slot(Field f){return 32*Math.floorMod(f.x,32)+Math.floorMod(f.z,32);}
    private static long rain(ServerLevel l){var w=l.getDataStorage().get(Weather.TYPE);return w==null?0:w.pulses;}
    static int stock(ServerLevel l, Field f){
        if(l.dimension()!=Level.OVERWORLD)return 0;
        var page=l.getDataStorage().get(page(f));var debit=page==null?null:page.used.get(slot(f));
        return debit==null?f.capacity:debit.stock(f,rain(l));
    }
    /// The debit goes straight into the pumping well's persisted sump on this
    /// server thread. Observations and fluid simulation never call this method.
    static int lift(ServerLevel l,Field f,int floor,int ask){
        if(ask<=0||!l.getServer().isSameThread()||l.dimension()!=Level.OVERWORLD)return 0;
        int prior=stock(l,f),n=Math.min(ask,Math.max(0,prior-floor));if(n<=0)return 0;
        var book=l.getDataStorage().computeIfAbsent(page(f));var weather=l.getDataStorage().computeIfAbsent(Weather.TYPE);
        int slot=slot(f);var last=book.used.get(slot);boolean replenishes=last!=null?last.replenishes:climate(l,f);
        book.used.put(slot,new Debit(slot,prior-n,weather.pulses,replenishes));book.setDirty();return n;
    }
    /// Only a formation which previously supplied water has space. Merely
    /// probing or inserting a test transfer never creates a groundwater account.
    static int refill(ServerLevel l,Field f,int ask){
        if(ask<=0||!l.getServer().isSameThread()||l.dimension()!=Level.OVERWORLD)return 0;
        var book=l.getDataStorage().get(page(f));if(book==null)return 0;
        int slot=slot(f);var last=book.used.get(slot);if(last==null)return 0;
        long epoch=rain(l);int before=last.stock(f,epoch),n=Math.min(ask,f.capacity-before);
        if(n>0){book.used.put(slot,new Debit(slot,before+n,epoch,last.replenishes));book.setDirty();}
        return n;
    }
    private static boolean climate(ServerLevel l,Field f){
        var g=l.getChunkSource();int x=f.x*64+32,z=f.z*64+32;
        var loaded=g.getChunkNow(SectionPos.blockToSectionCoord(x),SectionPos.blockToSectionCoord(z));
        if(loaded!=null)return loaded.getBiome(x,f.top,z).value().hasPrecipitation();
        return g.getGenerator().getBiomeSource().createUncachedResolver(g.randomState()).getNoiseBiome(
                QuartPos.fromBlock(f.x*64+32),QuartPos.fromBlock(f.top),QuartPos.fromBlock(f.z*64+32)).value().hasPrecipitation();
    }
}
