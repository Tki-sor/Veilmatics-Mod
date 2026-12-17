package io.github.tki_sor.veilmatics.server;

import java.util.Comparator;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/// One optional reading, not a second machine UI. A neighbouring block is
/// identified without assuming it is a correctly connected or running service.
final class VoxelPlantProbe {
    private static final String TEXT="status.veilmatics.voxel_probe.";
    private VoxelPlantProbe(){}

    static Component inspect(ServerLevel level, BlockPos at, BlockState state, Direction selectedFace) {
        var s=VoxelPlant.read(level,at);
        var clicked=s.parts().get(at);
        if(clicked==null || !(state.getBlock() instanceof VoxelPlantBlock fixture))return s.message();
        var port=fixture.layoutPort(level,at,state);
        switch(s.phase()){
            case CONFLICT -> {
                var cores=s.parts().values().stream().filter(p->((VoxelPlantBlock)p.state().getBlock()).isPlantCore())
                        .sorted(closest(at)).limit(2).toList();
                if(cores.size()!=2)return s.message();
                return text("two_cores",pos(cores.get(0).pos()),pos(cores.get(1).pos()));
            }
            case WRONG_PART -> {
                var wrong=s.parts().values().stream().filter(p->{
                    var kind=(VoxelPlantBlock)p.state().getBlock();
                    return kind.family()!=null&&!Objects.equals(kind.family(),s.family());
                }).min(closest(at)).orElse(null);
                return wrong==null?s.message():text("wrong_cell",wrong.state().getBlock().getName(),pos(wrong.pos()));
            }
            case INCOMPLETE -> {
                var core=s.parts().get(s.core());
                if(port==null&&core!=null&&core.state().getBlock() instanceof VoxelPlantBlock controller){
                    // Inspect the exact requirement used by the family, not a
                    // guessed recipe assembled by names of materials.
                    var hint=controller.layoutHint(s);
                    if(hint!=null)return hint;
                }
            }
            case FORMED -> { /* Read this particular face below. */ }
            default -> { return s.message(); }
        }
        if(port!=null){
            var dir=port.face();
            if(!clicked.exposed(dir))return text("port_inward",port.label(),dir(dir));
            if(selectedFace!=dir)return text("port_side",port.label(),dir(dir));
            var other=PowerCableBlock.loaded(level,at.relative(dir));
            if(other==null)return text("port_unloaded",port.label(),dir(dir));
            return other.isAir()?text("port_empty",port.label(),dir(dir))
                    :text("port_neighbor",port.label(),dir(dir),other.getBlock().getName());
        }
        if(!s.formed())return s.message();
        int exterior=Integer.bitCount(clicked.exposedMask());
        return text(clicked.exposed(selectedFace)?"outer":"inner",state.getBlock().getName(),
                dir(selectedFace),exterior);
    }

    private static Comparator<VoxelPlant.Part> closest(BlockPos at){
        return Comparator.comparingLong((VoxelPlant.Part p)->p.pos().distManhattan(at))
                .thenComparingLong(p->p.pos().asLong());
    }
    private static Component pos(BlockPos p){return Component.literal(p.getX()+" "+p.getY()+" "+p.getZ());}
    private static Component dir(Direction face){return text("direction."+face.getSerializedName());}
    private static Component text(String key,Object... args){return Component.translatable(TEXT+key,args);}
}
