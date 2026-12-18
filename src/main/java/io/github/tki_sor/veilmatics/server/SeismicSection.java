package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeManager;
import org.jspecify.annotations.Nullable;

/// A field section records *approximate* ore signatures in measured sectors,
/// never seed, reserve or grade. One paid impulse interrogates the measured
/// radial thresholds, not the entire square containing the array.
public final class SeismicSection {
    static final int[] DX={0,1,1,1,0,-1,-1,-1}, DZ={-1,-1,0,1,1,1,0,-1};
    static final int BANDS=3;
    private static final String KEY="veilmatics:seismic_line";
    static net.minecraft.network.chat.MutableComponent word(String id,Object... args){return Component.translatable("seismic.veilmatics."+id,args);}
    static int octant(int dx,int dz){return Math.floorMod((int)Math.round(Math.atan2(dx,-dz)*4/Math.PI),8);}
    static Component way(int sector){return GeologicSamplerItem.bearing(DX[sector],DZ[sector]);}
    record Beam(int dir,int reach,boolean narrow){}
    /** Two independent pickups spaced across a line reduce its fan from three
     * regional cells to one; collinear pickups increase distance, not clarity. */
    static List<Beam> beams(BlockPos source,List<BlockPos> sensors,int height){
        int[] spans=new int[8],lo=new int[8],hi=new int[8];
        Arrays.fill(lo,Integer.MAX_VALUE);Arrays.fill(hi,Integer.MIN_VALUE);
        for(var p:sensors){
            int x=p.getX()-source.getX(),z=p.getZ()-source.getZ(),span=Math.max(Math.abs(x),Math.abs(z));
            if(span<2||Math.abs(p.getY()-source.getY())>span)continue;
            int d=octant(x,z),cross=x*DZ[d]-z*DX[d];spans[d]=Math.max(spans[d],span);
            lo[d]=Math.min(lo[d],cross);hi[d]=Math.max(hi[d],cross);
        }
        var result=new ArrayList<Beam>();
        for(int d=0;d<8;d++)if(spans[d]>0)result.add(new Beam(d,Math.min(height,Math.min(BANDS,1+(spans[d]-2)/3)),hi[d]-lo[d]>=2));
        return List.copyOf(result);
    }
    public record Echo(int dir,int band,int mask,boolean narrow){
        int width(){return narrow?1:3;}
    }
    public record Record(int originX,int originZ,long world,List<Echo> echoes,List<ThermalSection.Mark> thermal) {
        public Record(int x,int z,long world,List<Echo> echoes){this(x,z,world,echoes,List.of());}
        public Record {echoes=List.copyOf(echoes);thermal=List.copyOf(thermal);}
        Component label(){return word("title",originX,originZ);}
        /// Bound the save/tooltip payload to eight compass sectors × three bands.
        CompoundTag encode(){
            var n=new CompoundTag();n.putInt("x",originX);n.putInt("z",originZ);n.putLong("world",world);
            int[] list=new int[echoes.size()];for(int i=0;i<list.length;i++){var e=echoes.get(i);list[i]=e.dir|(e.band-1)<<3|e.mask<<5|(e.narrow?128:0);}
            n.putIntArray("samples",list);ThermalSection.put(n,thermal);return n;
        }
        static @Nullable Record decode(CompoundTag n){
            int[] raw=n.getIntArray("samples").orElse(null);if(raw==null||raw.length==0||raw.length>24)return null;
            int x=n.getIntOr("x",Integer.MIN_VALUE),z=n.getIntOr("z",Integer.MIN_VALUE);
            if(Math.abs((long)x)>470000||Math.abs((long)z)>470000)return null;
            var es=new ArrayList<Echo>();int seen=0;
            for(int v:raw){if(v<0||v>255)return null;int d=v&7,b=(v>>>3)&3;if(b>=3)return null;int flag=1<<(3*d+b);if((seen&flag)!=0)return null;seen|=flag;
                es.add(new Echo(d,b+1,(v>>>5)&3,(v&128)!=0));}
            return new Record(x,z,n.getLongOr("world",0),es,ThermalSection.read(n));
        }
        ItemStack sheet(){
            var paper=new ItemStack(Items.PAPER);paper.set(DataComponents.CUSTOM_NAME,label());
            var lines=new ArrayList<Component>();
            for(int d=0;d<8;d++){
                final int dir=d;var row=echoes.stream().filter(e->e.dir==dir).toList();if(row.isEmpty())continue;
                var marks=Component.empty();
                for(int i=0;i<row.size();i++){if(i!=0)marks.append(" / ");marks.append(signal(row.get(i).mask));}
                lines.add(word("row",way(d),row.getFirst().width(),marks).withStyle(ChatFormatting.GRAY));
            }
            lines.addAll(ThermalSection.legend(thermal));lines.add(word("legend").withStyle(ChatFormatting.DARK_AQUA));paper.set(DataComponents.LORE,new ItemLore(lines));
            CustomData.update(DataComponents.CUSTOM_DATA,paper,n->n.put(KEY,encode()));return paper;
        }
        private static Component signal(int m){return word(switch(m){case 1->"iron";case 2->"copper";case 3->"mixed";default->"quiet";});}
        public int cx(Echo e){return originX+DX[e.dir]*e.band;}
        public int cz(Echo e){return originZ+DZ[e.dir]*e.band;}
        /// A heading points into a survey corridor, never to a surveyed ore face or a paid sample.
        Component lead(ServerLevel l,BlockPos p){
            if(l.dimension()!=Level.OVERWORLD||world!=BiomeManager.obfuscateSeed(l.getSeed()))return word("other_world");
            Echo best=null;long score=Long.MAX_VALUE;int destX=0,destZ=0,cellX=0,cellZ=0;
            for(var e:echoes){if(e.mask==0)continue;
                for(int side=e.narrow?0:-1;side<=(e.narrow?0:1);side++){
                    int cellx=cx(e)+side*DZ[e.dir],cellz=cz(e)-side*DX[e.dir];
                    int minX=cellx*64,minZ=cellz*64;
                    if(!l.getWorldBorder().isWithinBounds(minX+32.5,minZ+32.5))continue;
                    int x=Math.clamp(p.getX(),minX,minX+63),z=Math.clamp(p.getZ(),minZ,minZ+63);
                    long dx=(long)x-p.getX(),dz=(long)z-p.getZ(),distance=dx*dx+dz*dz;
                    if(distance<score||distance==score&&best!=null&&!best.narrow&&e.narrow){
                        best=e;score=distance;destX=x;destZ=z;cellX=cellx;cellZ=cellz;
                    }
                }
            }
            if(best==null)return word("no_lead");
            if(score==0)return word("ground_check",signal(best.mask),best.width());
            return word("follow",GeologicSamplerItem.bearing(destX-p.getX(),destZ-p.getZ()),cellX,cellZ,signal(best.mask),best.width());
        }
    }
    public static @Nullable Record read(ItemStack item){
        if(!item.is(Items.PAPER))return null;var data=item.get(DataComponents.CUSTOM_DATA);if(data==null)return null;
        return data.copyTag().getCompound(KEY).map(Record::decode).orElse(null);
    }
    /// Only touches the immutable regional lithology. Measuring a remote sector
    /// does not create/load its chunk, read an operator's mine or disclose reserves.
    static @Nullable Record sound(ServerLevel l,BlockPos impact,List<Beam> beams){
        if(l.dimension()!=Level.OVERWORLD)return null;int ox=DeepLodes.cell(impact.getX()),oz=DeepLodes.cell(impact.getZ());
        var out=new ArrayList<Echo>();
        for(var b:beams)for(int r=1;r<=b.reach;r++){
            int cx=ox+DX[b.dir]*r,cz=oz+DZ[b.dir]*r,mask=0;boolean whole=true;
            for(int q=b.narrow?0:-1;q<=(b.narrow?0:1);q++){
                int x=(cx+q*DZ[b.dir])*64+32,z=(cz-q*DX[b.dir])*64+32;
                if(!l.getWorldBorder().isWithinBounds(x+.5,z+.5)){whole=false;break;}
                mask|=switch(DeepLodes.at(l.getSeed(),x,z).material()){case IRON->1;case COPPER->2;default->0;};
            }
            if(whole)out.add(new Echo(b.dir,r,mask,b.narrow));
        }
        return out.isEmpty()?null:new Record(ox,oz,BiomeManager.obfuscateSeed(l.getSeed()),out);
    }
}
