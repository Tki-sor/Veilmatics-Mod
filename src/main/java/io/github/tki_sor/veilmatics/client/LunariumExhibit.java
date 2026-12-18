package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.LunariumLayouts;
import io.github.tki_sor.veilmatics.server.LunariumPart;
import io.github.tki_sor.veilmatics.server.LunarTemperBlock;
import io.github.tki_sor.veilmatics.server.LunarGridTapBlock;
import io.github.tki_sor.veilmatics.server.LunarHeatReceiverBlock;
import io.github.tki_sor.veilmatics.server.ResonantEtchBlock;
import io.github.tki_sor.veilmatics.server.HeatBridgeBlock;
import io.github.tki_sor.veilmatics.server.AlloyFurnaceBlock;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/// A rotating view of two actual legal collector arrangements.
final class LunariumExhibit {
    private static final BooleanProperty[] SIDES={BlockStateProperties.DOWN,BlockStateProperties.UP,
            BlockStateProperties.NORTH,BlockStateProperties.SOUTH,BlockStateProperties.WEST,BlockStateProperties.EAST};
    private record Piece(BlockPos pos,BlockState block) {}
    private final List<Piece> shapes;
    private final boolean high, heating, engraving;

    LunariumExhibit(boolean high){this(high,false);}
    LunariumExhibit(boolean high,boolean forging) {this(high,forging,false);}
    LunariumExhibit(boolean high,boolean forging,boolean electrical) {this(high,forging,electrical,false);}
    LunariumExhibit(boolean high,boolean forging,boolean electrical,boolean heating) {
        this(high,forging,electrical,heating,false);
    }
    LunariumExhibit(boolean high,boolean forging,boolean electrical,boolean heating,boolean engraving) {
        this(high,forging,electrical,heating,engraving,false);
    }
    LunariumExhibit(boolean high,boolean forging,boolean electrical,boolean heating,boolean engraving,boolean folded) {
        this.high=high;
        this.heating=heating;
        this.engraving=engraving;
        var cells=folded?LunariumLayouts.foldedEngraving(high)
                :engraving?LunariumLayouts.engraving(high):LunariumLayouts.cells(high,high,forging,electrical,heating);
        var view=new ArrayList<Piece>();
        cells.forEach((p,state)-> {
            var body=state.setValue(VoxelPlantBlock.FORMED,true);
            for (var dir : Direction.values())
                body=body.setValue(SIDES[dir.get3DDataValue()],cells.containsKey(p.relative(dir)));
            view.add(new Piece(p,io.github.tki_sor.veilmatics.server.MillGantryFrame.dressed(body,"lunarium")));
        });
        shapes=List.copyOf(view);
    }

    ResearchScene.Layout layout() { return heating ? new ResearchScene.Layout(-35,30,7,5,5) : high ? new ResearchScene.Layout(-35,30,5,5,5)
            : new ResearchScene.Layout(-31,33,3,3,3); }

    BenchStand stand() { return new BenchStand(heating?7:high?5:3,high?5:3,high?-2.5:-1.5); }

    void draw(BenchRenderer.Canvas canvas,float tick) {
        float y=high?-2.5f:-1.5f;
        float x=engraving?(high?-2f:-1f):high?-1.5f:-.5f;
        for (var p : shapes) {
            var state=p.block;
            if (state.getBlock() instanceof LunariumPart.Aperture)
                state=state.setValue(LunariumPart.Aperture.EXPOSED,(tick%90)<60);
            if(state.getBlock() instanceof LunarTemperBlock)
                state=state.setValue(LunarTemperBlock.HEAT,Math.min(4,(int)(tick%100)/14));
            if(state.getBlock() instanceof LunarGridTapBlock)
                state=state.setValue(LunarGridTapBlock.LIT,tick%80<45);
            if(state.getBlock() instanceof LunarHeatReceiverBlock)
                state=state.setValue(LunarHeatReceiverBlock.LIT,tick%100>74);
            if(state.getBlock() instanceof ResonantEtchBlock)
                state=state.setValue(ResonantEtchBlock.ACTIVE,tick%100>=24&&tick%100<72);
            canvas.block(state,p.pos.getX()+x,p.pos.getY()+y+.5,p.pos.getZ()-(engraving?(high?2:1):(high?1.5:.5)),1);
        }
        if(heating){
            var bridge=ContentRegistry.HEAT_BRIDGE.get().defaultBlockState().setValue(HeatBridgeBlock.FACING,Direction.EAST)
                    .setValue(HeatBridgeBlock.HEAT,Math.min(4,(int)(tick%100)/20));
            canvas.block(bridge,x-2,y+.5,-1.5,1);
            canvas.block(ContentRegistry.ALLOY_FURNACE.get().defaultBlockState().setValue(AlloyFurnaceBlock.FACING,Direction.NORTH),
                    x-3,y+.5,-1.5,1);
        }
    }
}
