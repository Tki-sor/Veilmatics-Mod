package io.github.tki_sor.veilmatics.server;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;

/** Two real bills of materials, not a bounding-box renderer. Coordinates are relative to the southwest floor corner. */
public final class VesselYard {
    public record Yard(BlockPos core,BlockPos inlet,BlockPos lowOutlet,BlockPos highOutlet,
                       List<BlockPos> windows,List<BlockPos> motors,int parts,int capacity){}
    public static boolean occupied(int n,int x,int y,int z){return VesselLayouts.occupied(n,x,y,z);}
    public static Yard install(ServerLevel l,BlockPos p,int n){
        var e=VesselLayouts.choose(p,n);
        e.cells().forEach((pos,state)->l.setBlock(pos,state,Block.UPDATE_ALL));
        VoxelPlant.refresh(l,e.core());
        return new Yard(e.core(),e.inlet(),e.lowOutlet(),e.highOutlet(),e.windows(),e.motors(),e.cells().size(),e.courses().capacity());
    }
    public static int stock(ServerLevel level,Yard v){
        return level.getBlockEntity(v.core()) instanceof WaterworksEntity store?store.volume():-1;
    }
}
