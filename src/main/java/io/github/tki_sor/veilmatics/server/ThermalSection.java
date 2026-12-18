package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeManager;

/// Underground heat sections measure a direction and a depth envelope, not a
/// deposit coordinate. Wide beams cannot tell which of three districts is warmer.
public final class ThermalSection {
    private ThermalSection(){}
    public record Mark(int dir,int band,boolean narrow,int low,int high,int q0,int q1){
        public Component direction(){return SeismicSection.way(dir);}
        public int wattsLow(){return output(q0);}
        public int wattsHigh(){return output(q1);}
        public Component caption(){return GeothermalWell.word("section_band",SeismicSection.way(dir),band*64,low,high,wattsLow(),wattsHigh());}
    }
    private static int output(int q){return new FormationHeat.Field(0,0,q,0).flux()*20;}
    static List<Mark> sample(ServerLevel l,BlockPos origin,List<SeismicSection.Beam> beams){
        if(l.dimension()!=Level.OVERWORLD||beams.isEmpty())return List.of();
        int cx=Math.floorDiv(origin.getX(),64),cz=Math.floorDiv(origin.getZ(),64);
        var result=new ArrayList<Mark>();
        for(var b:beams)for(int r=1;r<=b.reach();r++){
            int dx=SeismicSection.DX[b.dir()],dz=SeismicSection.DZ[b.dir()];
            int low=127,high=-127,q0=4,q1=0;boolean within=true;
            for(int j=b.narrow()?0:-1;j<=(b.narrow()?0:1);j++){
                int x=(cx+r*dx+j*dz)*64+32,z=(cz+r*dz-j*dx)*64+32;
                if(!l.getWorldBorder().isWithinBounds(x+.5,z+.5)){within=false;break;}
                var field=FormationHeat.at(l.getSeed(),new BlockPos(x,0,z));int y=8*Math.floorDiv(field.top(),8);
                low=Math.min(low,y);high=Math.max(high,y+7);q0=Math.min(q0,field.quality());q1=Math.max(q1,field.quality());
            }
            if(within)result.add(new Mark(b.dir(),r,b.narrow(),low,high,q0,q1));
        }
        return List.copyOf(result);
    }
    static void put(CompoundTag n,List<Mark> marks){
        if(marks.isEmpty())return;
        int[] raw=new int[marks.size()];int i=0;
        for(var m:marks)raw[i++]=m.dir|((m.band-1)<<3)|(m.narrow?32:0)|(((m.low+64)/8)<<6)|(((m.high+1+64)/8)<<11)|(m.q0<<16)|(m.q1<<18);
        n.putIntArray("thermal",raw);
    }
    static List<Mark> read(CompoundTag n){
        var a=n.getIntArray("thermal").orElse(null);if(a==null||a.length>24)return List.of();
        var result=new ArrayList<Mark>(a.length);int seen=0;
        for(int v:a){
            int d=v&7,b=1+((v>>>3)&3),lo=8*((v>>>6)&31)-64,hi=8*((v>>>11)&31)-65,q0=(v>>>16)&3,q1=(v>>>18)&3;
            if(v<0||v>=1<<20||b>3||lo>hi||lo< -48||hi>39||q0<1||q1<q0)return List.of();
            int flag=1<<(3*d+b-1);if((seen&flag)!=0)return List.of();seen|=flag;
            result.add(new Mark(d,b,(v&32)!=0,lo,hi,q0,q1));
        }
        return List.copyOf(result);
    }
    static List<Component> legend(List<Mark> marks){
        if(marks.isEmpty())return List.of();
        // Keep even a fully encircling survey legible; the chart draws all the
        // measured depths. The text points to the most dependable reservoir.
        var best=marks.stream().max(Comparator.comparingInt(Mark::q0).thenComparingInt(Mark::q1)
                .thenComparing(Mark::narrow).thenComparingInt(m->-m.band)).orElseThrow();
        return List.of(best.caption().copy().withStyle(ChatFormatting.GOLD),GeothermalWell.word("section_help").copy().withStyle(ChatFormatting.GRAY));
    }
    static Component navigate(SeismicSection.Record chart,ServerLevel l,BlockPos at){
        if(l.dimension()!=Level.OVERWORLD||chart.world()!=BiomeManager.obfuscateSeed(l.getSeed()))return SeismicSection.word("other_world");
        Mark best=null;long distance=Long.MAX_VALUE;int tx=0,tz=0;
        for(var m:chart.thermal()){
            int dx=SeismicSection.DX[m.dir],dz=SeismicSection.DZ[m.dir];
            int score=m.q0*16+m.q1*4+(m.narrow?1:0),prev=best==null?-1:best.q0*16+best.q1*4+(best.narrow?1:0);
            if(score<prev)continue;
            for(int j=m.narrow?0:-1;j<=(m.narrow?0:1);j++){
                int x=(chart.originX()+m.band*dx+j*dz)*64,z=(chart.originZ()+m.band*dz-j*dx)*64;
                if(!l.getWorldBorder().isWithinBounds(x+32.5,z+32.5))continue;
                int px=Math.clamp(at.getX(),x,x+63),pz=Math.clamp(at.getZ(),z,z+63);long a=(long)px-at.getX(),b=(long)pz-at.getZ(),dist=a*a+b*b;
                if(score>prev||dist<distance){prev=score;best=m;tx=px;tz=pz;distance=dist;}
            }
        }
        if(best==null)return SeismicSection.word("no_lead");
        return distance==0?GeothermalWell.word("section_here",best.low,best.high):
                GeothermalWell.word("section_lead",GeologicSamplerItem.bearing(tx-at.getX(),tz-at.getZ()),best.low,best.high);
    }
}
