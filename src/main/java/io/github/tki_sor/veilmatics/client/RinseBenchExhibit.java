package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.PowerAccumulatorBlock;
import io.github.tki_sor.veilmatics.server.RinsePart;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import io.github.tki_sor.veilmatics.server.WaterworksBlock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;

/// One legal straight filter, or the legal two-stage dogleg. The preview
/// uses the same distinct real inlet, power terminal, and bottling chest.
final class RinseBenchExhibit {
    private record Fixture(BlockPos p,BlockState s){}
    private final List<Fixture> placements=new ArrayList<>();
    private final BlockPos shelf,charge,window;
    private final double centreZ;
    private final boolean extended;
    RinseBenchExhibit(boolean extended){
        this.extended=extended;
        var cells=new LinkedHashMap<BlockPos,BlockState>();
        var column=BlockPos.ZERO;
        var feed=column.west();
        var head=extended?column.south().east():column.east();
        var drive=extended?column.south():column;
        window=column.below().north();
        centreZ=extended?.76:.22;
        cells.put(feed,CARBON_FILTER.get().defaultBlockState().setValue(RinsePart.Mouth.FACING,Direction.WEST));
        cells.put(column,ION_COLUMN.get().defaultBlockState());
        if(extended)cells.put(drive,ION_COLUMN.get().defaultBlockState());
        cells.put(head,RINSE_HEAD.get().defaultBlockState().setValue(RinsePart.Mouth.FACING,Direction.EAST));
        cells.put(feed.below(),WATERWORKS_CORE.get().defaultBlockState());
        cells.put(column.below(),VESSEL_CHAMBER.get().defaultBlockState());
        cells.put(window,VESSEL_GLASS.get().defaultBlockState().setValue(WaterworksBlock.Glass.LEVEL,3));
        cells.put(feed.below().north(),VESSEL_PORT.get().defaultBlockState().setValue(WaterworksBlock.Port.FACING,Direction.NORTH));
        cells.forEach((p,s)->{
            var shell=s.setValue(VoxelPlantBlock.FORMED,true);
            for(var dir:Direction.values())shell=shell.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(dir),cells.containsKey(p.relative(dir)));
            placements.add(new Fixture(p,shell));
        });
        charge=feed.west();
        shelf=head.east();
        var chest=Blocks.BARREL.defaultBlockState();
        placements.add(new Fixture(charge,chest));
        placements.add(new Fixture(shelf,chest));
        var cable=POWER_CABLE.get().defaultBlockState().setValue(PipeBlock.NORTH,true).setValue(PipeBlock.SOUTH,true);
        placements.add(new Fixture(drive.south(),cable));
        placements.add(new Fixture(drive.south(2),POWER_ACCUMULATOR.get().defaultBlockState()
                .setValue(PowerAccumulatorBlock.FACING,Direction.NORTH)));
    }
    ResearchScene.Layout layout(){return new ResearchScene.Layout(-32,32,extended?5.5f:5f,2.7f,extended?5:4,.07f);}
    BenchStand stand(){return new BenchStand(5,extended?5:4,-1.51);}
    void draw(BenchRenderer.Canvas c,float ticks,DeckIcons icons){
        boolean still=WorkshopMotion.reduced();
        double phase=still?.86:ticks%145.0/145.0;
        for(var f:placements){
            var state=f.s;
            if(f.p.equals(window))state=state.setValue(WaterworksBlock.Glass.LEVEL,Math.min(4,3-(int)(phase*3)));
            c.block(state,-f.p.getX(),f.p.getY(),centreZ-f.p.getZ(),1);
        }
        var level=Minecraft.getInstance().level;
        display(c,icons.icon(Items.CHARCOAL,level),charge,.57f);
        // The same filling head accepts the actual empty canister and sends
        // a filled one to this crate only once the illustrated charge completes.
        var bottle=phase>=.83?RINSE_CANISTER.get():EMPTY_CANISTER.get();
        display(c,icons.icon(bottle,level),shelf,(float)(.57+.055*Math.sin(phase*Math.PI)));
    }
    private void display(BenchRenderer.Canvas c,net.minecraft.client.renderer.item.ItemStackRenderState item,BlockPos p,float y){
        if(item==null)return;
        var pose=c.pose();pose.pushPose();
        pose.translate(-p.getX(),y,centreZ-p.getZ());
        pose.rotateDegrees(Axis.YP,157);
        CarriedPart.hold(item,pose,c.out(),LightCoordsUtil.FULL_BRIGHT,.66f,.1f,99);
        pose.popPose();
    }
}
