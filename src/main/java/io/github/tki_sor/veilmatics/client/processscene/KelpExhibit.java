package io.github.tki_sor.veilmatics.client.processscene;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import io.github.tki_sor.veilmatics.client.WorkshopMotion;
import io.github.tki_sor.veilmatics.server.AqueductBlock;
import io.github.tki_sor.veilmatics.server.KelpFarm;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// The same physical turned raft and hanging columns used in the marine and
/// inland production examples. The blue plane cuts away the surrounding water,
/// leaving both submerged depths visible while the player rotates the model.
public final class KelpExhibit {
    private record View(BlockPos pos,BlockState state){}
    private final List<View> parts;
    public KelpExhibit(boolean inland){
        var p=BlockPos.ZERO;
        var roles=new LinkedHashMap<BlockPos,BlockState>();
        roles.put(p,KELP_CAPSTAN.get().defaultBlockState().setValue(KelpFarm.FACING,EAST));
        for(var q:List.of(p.east(),p.east(2),p.east(2).south(),p.east(2).south(2),p.east(3).south(2)))
            roles.put(q,CULTURE_FLOAT.get().defaultBlockState());
        for(var q:List.of(p.east().below(),p.east().below(2),p.east(3).south(2).below()))
            roles.put(q,KELP_DROPPER.get().defaultBlockState().setValue(KelpFarm.WET,true));
        var mouth=p.east(2).north();var views=new ArrayList<View>();
        if(inland){
            roles.put(mouth,MARICULTURE_INLET.get().defaultBlockState().setValue(KelpFarm.FACING,NORTH));
            views.add(new View(mouth.north(),AQUEDUCT.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,SOUTH)
                    .setValue(AqueductBlock.WATER,Math.ceilDiv(KelpFarm.WATER,250))));
            views.add(new View(mouth.north().below(),AQUEDUCT_PIER.get().defaultBlockState()));
        }
        roles.forEach((pos,role)->{
            var s=role.setValue(VoxelPlantBlock.FORMED,true);
            for(var d:Direction.values())
                s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),roles.containsKey(pos.relative(d)));
            views.add(new View(pos,s));
        });
        views.add(new View(p.south(),SHAFT.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS,Axis.Z)));
        views.add(new View(p.west(),BELT.get().defaultBlockState().setValue(TransportBlock.FACING,WEST)));
        views.add(new View(p.west(2),Blocks.BARREL.defaultBlockState()));
        parts=List.copyOf(views);
    }
    public BenchStand stand(){return new BenchStand(6,6,-3.05);}
    public void draw(BenchRenderer.Canvas c,float tick){
        draw(c,Math.floorMod((int)tick,180)/180f,true);
    }
    void draw(BenchRenderer.Canvas c,float preview,boolean water){
        float phase=WorkshopMotion.reduced()?.66f:preview;
        for(var p:parts){
            var s=p.state;
            if(s.is(KELP_DROPPER.get())){
                float offset=p.pos.getY()*-.035f+p.pos.getZ()*.035f;
                int age=phase<.28f+offset?1:phase<.57f+offset?2:phase<.8f+offset?3:1;
                s=s.setValue(KelpFarm.GROWTH,age);
            }
            if(s.is(KELP_CAPSTAN.get()))s=s.setValue(KelpFarm.TURNING,phase>=.8f&&phase<.91f);
            double x=.5-p.pos.getX(),z=.5-p.pos.getZ();
            if(s.is(BELT.get()))c.belt(s,WEST,EAST,x,p.pos.getY(),z);
            else c.block(s,x,p.pos.getY(),z,1);
        }
        if(water)c.glass(m->{
            double l=-3.0,r=.16,back=-2.1,front=1.12,surface=-.54;
            m.vertex(0x6b417f85,l,surface,back);m.vertex(0x6b417f85,l,surface,front);
            m.vertex(0x6b417f85,r,surface,front);m.vertex(0x6b417f85,r,surface,back);
            m.vertex(0x322a626f,l,surface,front);m.vertex(0x1a254a59,l,-2.82,front);
            m.vertex(0x1a254a59,r,-2.82,front);m.vertex(0x322a626f,r,surface,front);
        });
    }
}
