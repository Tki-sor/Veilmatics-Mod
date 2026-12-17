package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

/// The volume supplies only locations and shape. Each physical rotor still has
/// its own brake, sweep, weather output and payment window. Missing a rotor is
/// not replaced by a virtual one and adding a second outlet never yields power.
final class WindFarm {
    private WindFarm() {}
    private record Mount(VoxelPlant.Snapshot shape,List<BlockPos> heads) {}
    private static final Map<ServerLevel,LinkedHashMap<Long,Mount>> INDEX=new WeakHashMap<>();
    static boolean structural(VoxelPlant.Part p) {
        return p!=null && ("frame".equals(p.role())||"girder".equals(p.role())||"collector".equals(p.role()));
    }
    static boolean supported(VoxelPlant.Snapshot shape,BlockPos head){
        var part=shape.parts().get(head);
        return structural(shape.parts().get(head.below())) || part!=null&&part.state().getBlock() instanceof SailBearingBlock
                &&structural(shape.parts().get(head.relative(part.state().getValue(RidgeTurbineBlock.FACING))));
    }
    static boolean seated(ServerLevel l,BlockPos head) {
        var shape=VoxelPlant.read(l,head);
        return usable(l,shape) && supported(shape,head);
    }
    private static boolean usable(ServerLevel l,VoxelPlant.Snapshot s) {
        if(!s.formed() || !"wind".equals(s.family()) || s.core()==null)return false;
        var floor=s.core().below();
        if(s.parts().containsKey(floor))return false;
        var support=PowerCableBlock.loaded(l,floor);
        return support!=null && support.isFaceSturdy(l,floor,Direction.UP);
    }
    static List<BlockPos> heads(ServerLevel l,BlockPos foot) {
        var s=VoxelPlant.read(l,foot);
        if(!usable(l,s)||!foot.equals(s.core()))return List.of();
        var byCore=INDEX.computeIfAbsent(l,key->new LinkedHashMap<>(16,.75f,true));
        var k=foot.asLong();var existing=byCore.get(k);
        if(existing!=null && existing.shape==s)return existing.heads;
        var heads=new ArrayList<BlockPos>();
        for(var part:s.parts().values())if(part.state().getBlock() instanceof RidgeTurbineBlock
                && supported(s,part.pos()))heads.add(part.pos());
        heads.sort(Comparator.naturalOrder());
        var result=List.copyOf(heads);
        if(byCore.size()>=64)byCore.pollFirstEntry();
        byCore.put(k,new Mount(s,result));
        return result;
    }
}
