package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.SteamReservoirLayouts;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

final class PressureHallExhibit {
    private static final BooleanProperty[] SIDES={BlockStateProperties.DOWN,BlockStateProperties.UP,
            BlockStateProperties.NORTH,BlockStateProperties.SOUTH,BlockStateProperties.WEST,BlockStateProperties.EAST};
    private record Piece(BlockPos at,BlockState body) {}
    private final List<Piece> parts;
    private final boolean raised;
    PressureHallExhibit(boolean raised) {
        this.raised=raised;
        var design=SteamReservoirLayouts.cells(raised);
        var view=new ArrayList<Piece>();
        design.forEach((p,s) -> {
            var body=s.setValue(VoxelPlantBlock.FORMED,true);
            for (var d:Direction.values()) body=body.setValue(SIDES[d.get3DDataValue()],design.containsKey(p.relative(d)));
            view.add(new Piece(p,body));
        });
        parts=List.copyOf(view);
    }
    ResearchScene.Layout layout() { return raised ? new ResearchScene.Layout(-32,36,5,5,5)
            : new ResearchScene.Layout(-34,34,3,3,3); }
    BenchStand stand() { return new BenchStand(raised?5:3,raised?5:3,raised?-2.5:-1.5); }
    void draw(BenchRenderer.Canvas canvas,float ticks) {
        float x=raised?-1.5f:-.5f;
        float y=raised?-2.5f:-1.5f;
        float z=raised?-1.5f:-.5f;
        for(var part:parts) canvas.block(part.body,part.at.getX()+x,part.at.getY()+y+.5f,part.at.getZ()+z,1);
    }
}
