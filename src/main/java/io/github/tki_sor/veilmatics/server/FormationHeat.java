package io.github.tki_sor.veilmatics.server;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.Expansion;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.*;

/// Subsurface heat belongs to one geological district, never to the last well.
/// Untapped fields do not tick or allocate a save; recovery uses elapsed game time.
final class FormationHeat extends SavedData {
    record Field(int x,int z,int quality,int top){
        int capacity(){return (2+quality*2)*Expansion.EXPANDED_J;}
        int flux(){return switch(quality){case 1->25;case 2->70;default->150;};}
    }
    static Field at(long seed,BlockPos p){
        int cx=Math.floorDiv(p.getX(),64),cz=Math.floorDiv(p.getZ(),64);
        long h=seed^(((long)cx<<32)|Integer.toUnsignedLong(cz))^0x4ef183ee560cb92aL;
        h=(h^(h>>>30))*0xbf58476d1ce4e5b9L;h=(h^(h>>>27))*0x94d049bb133111ebL;h^=h>>>31;
        int roll=(int)(h&7),q=roll==0?3:roll<4?2:1;
        return new Field(cx,cz,q,-46+(q-1)*32+(int)((h>>>24)&15));
    }
    record Foot(int key,long until) {
        static final Codec<Foot> CODEC=RecordCodecBuilder.create(i->i.group(
                Codec.intRange(0,255).fieldOf("pocket").forGetter(Foot::key),
                Codec.LONG.fieldOf("ready").forGetter(Foot::until)).apply(i,Foot::new));
    }
    private static final Codec<FormationHeat> CODEC=RecordCodecBuilder.create(i->i.group(
            Codec.intRange(0,100000).fieldOf("spent").forGetter(a->a.debt),Codec.LONG.fieldOf("time").forGetter(a->a.asOf),
            Foot.CODEC.listOf(0,256).fieldOf("bores").forGetter(a->a.pockets.entrySet().stream().map(e->new Foot(e.getKey(),e.getValue())).toList())
    ).apply(i,FormationHeat::new));
    private int debt;
    private long asOf;
    private final Map<Integer,Long> pockets=new HashMap<>();
    private FormationHeat(){}
    private FormationHeat(int d,long t,List<Foot> used){
        debt=d;asOf=t;for(var f:used)pockets.merge(f.key(),f.until(),Math::max);
    }
    private static int pocket(BlockPos p){return (Math.floorMod(p.getX(),64)>>2)+16*(Math.floorMod(p.getZ(),64)>>2);}
    private static SavedDataType<FormationHeat> key(Field f){
        return new SavedDataType<>(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"formation_heat/"+f.x()+"_"+f.z()),FormationHeat::new,CODEC);
    }
    private int owed(Field f,long now){
        long elapsed=now>=asOf?now-asOf:0;
        return Math.max(0,debt-(int)Math.min(f.capacity(),Math.min(elapsed,100000L)*f.flux()));
    }
    static int available(ServerLevel l,Field f){
        var data=l.getDataStorage().get(key(f));return f.capacity()-(data==null?0:data.owed(f,l.getGameTime()));
    }
    static boolean ready(ServerLevel l,BlockPos p,Field f){
        if(l.dimension()!=Level.OVERWORLD||!l.getServer().isSameThread())return false;
        var d=l.getDataStorage().get(key(f));if(d==null)return true;
        long now=l.getGameTime();return now>=d.pockets.getOrDefault(pocket(p),Long.MIN_VALUE)&&f.capacity()-d.owed(f,now)>=Expansion.EXPANDED_J;
    }
    static boolean take(ServerLevel l,BlockPos p,Field f,int cooldown){
        if(!ready(l,p,f))return false;
        var d=l.getDataStorage().computeIfAbsent(key(f));long now=l.getGameTime();
        d.debt=d.owed(f,now)+Expansion.EXPANDED_J;d.asOf=now;d.pockets.put(pocket(p),now+cooldown);d.setDirty();return true;
    }
}
