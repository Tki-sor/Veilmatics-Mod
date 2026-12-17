package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.CondenserLayouts;
import io.github.tki_sor.veilmatics.server.ExhaustTurbineBlock;
import io.github.tki_sor.veilmatics.server.ImpulseTurbineBlock;
import io.github.tki_sor.veilmatics.server.SteamCondenserBlock;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/// The same authored shell as the blocks in-world, assembled from the same
/// part positions as the paid wet-steam test. Move around either size.
final class CondenserExhibit {
    private static final BooleanProperty[] SIDES={BlockStateProperties.DOWN,BlockStateProperties.UP,
            BlockStateProperties.NORTH,BlockStateProperties.SOUTH,BlockStateProperties.WEST,BlockStateProperties.EAST};
    private record Piece(BlockPos pos,BlockState block) {}
    private final List<Piece> shapes;
    private final boolean high;

    CondenserExhibit(boolean high) {
        this.high=high;
        var cells=CondenserLayouts.cells(high);
        var view=new ArrayList<Piece>();
        cells.forEach((p,state)-> {
            var body=state.setValue(VoxelPlantBlock.FORMED,true);
            for (var dir : Direction.values())
                body=body.setValue(SIDES[dir.get3DDataValue()],cells.containsKey(p.relative(dir)));
            view.add(new Piece(p,body));
        });
        var turbine=Direction.NORTH;
        view.add(new Piece(new BlockPos(-3,0,0),IMPULSE_TURBINE.get().defaultBlockState().setValue(ImpulseTurbineBlock.FACING,turbine)));
        view.add(new Piece(new BlockPos(-2,0,0),EXHAUST_TURBINE.get().defaultBlockState().setValue(ExhaustTurbineBlock.FACING,turbine)));
        view.add(new Piece(new BlockPos(-2,1,0),DRAFT_STACK.get().defaultBlockState()));
        view.add(new Piece(new BlockPos(0,0,2),FLUID_PIPE.get().defaultBlockState()));
        view.add(new Piece(new BlockPos(0,0,3),SURGE_TANK.get().defaultBlockState()));
        shapes=List.copyOf(view);
    }

    ResearchScene.Layout layout() { return high ? new ResearchScene.Layout(-35,30,7,5,6)
            : new ResearchScene.Layout(-31,33,5,3,4); }

    BenchStand stand() { return new BenchStand(high?7:5,high?6:4,high?-2.5:-1.5); }

    void draw(BenchRenderer.Canvas canvas,float tick) {
        float y=high?-2.5f:-1.5f;
        float x=high?0:.97f;
        for (var p : shapes) {
            var state=p.block;
            if (state.getBlock() instanceof SteamCondenserBlock.Radiator)
                state=state.setValue(SteamCondenserBlock.Radiator.WARM,(tick%90)<60);
            canvas.block(state,p.pos.getX()+x,p.pos.getY()+y+.5,p.pos.getZ()-.5,1);
        }
    }
}
