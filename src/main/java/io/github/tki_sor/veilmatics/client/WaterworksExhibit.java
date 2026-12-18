package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.VesselLayouts;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import io.github.tki_sor.veilmatics.server.WaterworksBlock;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// A fixture on a display turntable only. Its changing fill is a cutaway study,
/// not a report of the player's tank. Both fixtures can be built and run as shown.
final class WaterworksExhibit {
    private record Cell(BlockPos p,BlockState state){}
    private final String selection;
    private final VesselLayouts.Example example;
    private final List<Cell> visible;
    WaterworksExhibit(String selection) {
        this.selection=selection;
        example=VesselLayouts.choose(BlockPos.ZERO,selection.equals("vessel_chamber")||selection.equals("vessel_port")?3:5);
        var draw=new ArrayList<Cell>();
        var cells=new java.util.LinkedHashMap<>(example.cells());
        if(selection.startsWith("dew_")){
            // Fit the condenser in the omitted front wing of the actual five-storey fixture.
            cells.put(new BlockPos(3,1,0),io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.DEW_CHILLER.get().defaultBlockState());
            for(int x=3;x<=4;x++)for(int z=0;z<=1;z++)if(x!=3||z!=0)
                cells.put(new BlockPos(x,1,z),io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.DEW_COIL.get().defaultBlockState());
        }
        for(var entry:cells.entrySet()){
            var p=entry.getKey();var state=entry.getValue().setValue(VoxelPlantBlock.FORMED,true);
            boolean skin=false;
            for(Direction side:Direction.values()){
                boolean inside=cells.containsKey(p.relative(side));
                state=state.setValue(switch(side){case DOWN->BlockStateProperties.DOWN;case UP->BlockStateProperties.UP;
                    case NORTH->BlockStateProperties.NORTH;case EAST->BlockStateProperties.EAST;
                    case SOUTH->BlockStateProperties.SOUTH;case WEST->BlockStateProperties.WEST;},inside);
                skin|=!inside;
            }
            if(skin)draw.add(new Cell(p,state));
        }
        visible=List.copyOf(draw);
    }
    ResearchScene.Layout layout(){
        int n=example.width();
        return new ResearchScene.Layout(selection.equals("vessel_port")?48:selection.equals("vessel_impeller")?-61:-56,
                selection.equals("vessel_impeller")?39:22,n,n,n,.08f);
    }
    BenchStand stand(){int n=example.width();return new BenchStand(n,n,-n*.5);}
    void draw(BenchRenderer.Canvas canvas,float tick){
        // A physical graduated glass, even across empty galleries. No rotor
        // is animated in this static filling study: no pump work is shown.
        double phase=WorkshopMotion.reduced()?0.65:(Math.cos(tick*(2*Math.PI/240)+Math.PI)*.5+.5);
        int water=(int)(example.courses().capacity()*(.18+.65*phase));
        double mid=(example.width()-1)/2.;
        for(var cell:visible){
            var p=cell.p();var s=cell.state();
            if(s.getBlock() instanceof io.github.tki_sor.veilmatics.server.DewParts.Coil)
                s=s.setValue(io.github.tki_sor.veilmatics.server.DewParts.Coil.WET,true);
            if(s.getBlock() instanceof WaterworksBlock.Glass)
                s=s.setValue(WaterworksBlock.Glass.LEVEL,Math.ceilDiv(example.courses().wet16(p.getY(),water),4));
            canvas.block(s,mid-p.getX(),p.getY()-mid,mid-p.getZ(),1);
        }
    }
}
