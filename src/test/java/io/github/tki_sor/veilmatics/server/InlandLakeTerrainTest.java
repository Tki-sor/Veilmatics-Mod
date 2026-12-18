package io.github.tki_sor.veilmatics.server;

import java.util.*;

/// Exercise generated shores rather than making the regression test depend
/// on one convenient seed or the order in which a player explores chunks.
public final class InlandLakeTerrainTest {
    public static void main(String[] args){
        int tested=0,crossings=0,minArea=Integer.MAX_VALUE,maxArea=0;
        for(int i=0;i<40;i++){
            long seed=IndustrialTerrain.hash(85913,i,27);IndustrialTerrain.Tarn lake=null;
            for(int k=0;k<64 && lake==null;k++){int x=(k%8-4)*320,z=(k/8-4)*320;var c=IndustrialTerrain.catchment(seed,x,z);if(c.valid())lake=c;}
            if(lake==null)throw new AssertionError("industrial land has no lake");
            final var a=lake;int y=a.level();var probe=new LakeOutline(a.x(),a.z());
            java.util.function.IntBinaryOperator depth=(x,z)->IndustrialTerrain.waterline(seed,x,z)==y?Math.max(0,y-IndustrialTerrain.surface(seed,x,z)):0;
            while(!probe.finished)probe.sample(depth,17);var s=probe.pool;
            if(s==null||y<=63)throw new AssertionError("industrial lake must close above the main channel");
            var other=new LakeOutline(a.x()+3,a.z()-2);while(!other.finished)other.sample(depth,63);
            if(!s.equals(other.pool))throw new AssertionError("different shores must agree");
            int sum=0;for(long k:probe.wet){sum+=depth.applyAsInt(LakeOutline.x(k),LakeOutline.z(k))*1000;}
            if(sum!=s.volume()||sum<=s.area()*1000)throw new AssertionError("water stock ignores real depth");
            if(Math.floorDiv(s.ax(),16)!=Math.floorDiv(a.x(),16))crossings++;
            tested++;minArea=Math.min(minArea,s.area());maxArea=Math.max(maxArea,s.area());
        }
        if(crossings<15||minArea==maxArea)throw new AssertionError("no actual variation across chunks");
        var channel=new LakeOutline(0,0);while(!channel.finished)channel.sample((x,z)->Math.abs(z)<=1?2:0,19);
        if(channel.pool!=null)throw new AssertionError("a river is not a closed lake");
        var lagoon=new LakeOutline(0,0);
        while(!lagoon.finished)lagoon.sample((x,z)->x==5&&z==0?-1:Math.abs(x)<5&&Math.abs(z)<4?2:0,11);
        if(lagoon.pool!=null)throw new AssertionError("a closed cove touching a marine or river column is not freshwater");
        System.out.println("INLAND_TERRAIN_PASS seeds="+tested+" acrossChunks="+crossings+" surfaceAreaRange="+minArea+".."+maxArea);
    }
}
