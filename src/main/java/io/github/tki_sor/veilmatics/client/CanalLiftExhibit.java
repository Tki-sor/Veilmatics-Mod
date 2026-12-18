package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.CanalLift;
import io.github.tki_sor.veilmatics.server.VoxelPlant;
import io.github.tki_sor.veilmatics.server.WaterworksBlock;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// Commissioning examples use the actual two landings and surveyed guide
/// polygon. Only the ordinary foreground wall is sectioned away for viewing.
final class CanalLiftExhibit {
    private record Tile(BlockPos pos,BlockState state){}
    private final boolean corner;
    private final int rise;
    private final int[] polygon;
    private final double cx,cy,cz;
    private final List<Tile> shell;
    private final BenchStand stand;
    private final BlockPos bottom,top;
    private final DeckIcons icons=new DeckIcons(Minecraft.getInstance().getItemModelResolver());
    private final ItemStack demonstration;

    CanalLiftExhibit(boolean corner){
        this.corner=corner;rise=corner?3:2;
        demonstration=new ItemStack(Items.COPPER_INGOT,corner?12:4);
        cx=-1.55;cy=corner?2.05:1.60;cz=corner?.36:0;
        stand=new BenchStand(8,corner?5.7:4.7,-cy-.65);
        var p=BlockPos.ZERO;
        var floor=corner?List.of(p,p.east(),p.south()):List.of(p);
        polygon=coords(floor);int end=corner?1:0;
        var all=new LinkedHashMap<BlockPos,BlockState>();
        for(int x=-1;x<=end+1;x++)for(int z=-1;z<=end+1;z++){
            var foot=p.offset(x,0,z);
            if(!floor.contains(foot))
                for(int y=0;y<=rise;y++)all.put(foot.above(y),PLANT_FRAME.get().defaultBlockState());
        }
        var core=p.north().west();all.put(core,CANAL_LIFT.get().defaultBlockState());
        for(int y=0;y<=rise;y++){
            all.put(p.north().above(y),facing(LOCK_GUIDE.get(),SOUTH));
            if(corner){
                all.put(p.east(2).above(y),facing(LOCK_GUIDE.get(),WEST));
                all.put(p.south(2).above(y),facing(LOCK_GUIDE.get(),NORTH));
            }
        }
        bottom=corner?p.west():p.south();var belowSide=corner?WEST:SOUTH;
        top=corner?p.east().north().above(rise):p.south().above(rise);var aboveSide=corner?NORTH:SOUTH;
        all.put(bottom,facing(LOCK_LANDING.get(),belowSide));
        all.put(top,facing(LOCK_LANDING.get(),aboveSide));
        var drain=(corner?p.south():p).west();var inlet=drain.above(rise);
        all.put(drain,facing(LOCK_SLUICE.get(),WEST));
        all.put(inlet,facing(LOCK_SLUICE.get(),WEST));
        var empty=Blocks.AIR.defaultBlockState();
        var fit=VoxelPlant.preview(core,at->all.getOrDefault(at,empty));
        var parts=new ArrayList<Tile>();
        fit.parts().values().forEach(part->{
            var at=part.pos();var s=all.get(at);
            boolean wall=s.is(PLANT_FRAME.get());
            if(wall&&at.getY()>0&&(at.getX()==end+1||at.getZ()==end+1))return;
            parts.add(new Tile(at,VoxelPlant.projected(fit,part,s)));
        });

        var neck=inlet.west();var source=neck.west().above();
        var waterTank=new LinkedHashMap<BlockPos,BlockState>();
        waterTank.put(source,WATERWORKS_CORE.get().defaultBlockState());
        waterTank.put(source.above(),VESSEL_CHAMBER.get().defaultBlockState());
        waterTank.put(source.above(2),VESSEL_CHAMBER.get().defaultBlockState());
        waterTank.put(source.below(),PLANT_FRAME.get().defaultBlockState());
        waterTank.put(neck,VESSEL_PORT.get().defaultBlockState().setValue(WaterworksBlock.Port.FACING,EAST)
                .setValue(WaterworksBlock.Port.OUTLET,true));
        var tank=VoxelPlant.preview(source,at->waterTank.getOrDefault(at,empty));
        tank.parts().values().forEach(v->parts.add(new Tile(v.pos(),VoxelPlant.projected(tank,v,waterTank.get(v.pos())))));
        var gutter=drain.west();
        parts.add(new Tile(gutter,AQUEDUCT.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,WEST)));
        parts.add(new Tile(gutter.below(),MILL_FLOOR.get().defaultBlockState()));
        parts.add(new Tile(bottom.relative(belowSide),Blocks.BARREL.defaultBlockState()));
        parts.add(new Tile(top.relative(aboveSide),Blocks.BARREL.defaultBlockState()));
        for(var foot:floor)parts.add(new Tile(foot.below(),MILL_FLOOR.get().defaultBlockState()));
        shell=List.copyOf(parts);
    }
    private static int[] coords(List<BlockPos> floor){
        var out=new int[floor.size()*2];for(int i=0;i<floor.size();i++){out[i*2]=floor.get(i).getX();out[i*2+1]=floor.get(i).getZ();}return out;
    }
    private static BlockState facing(Block block,Direction d){return block.defaultBlockState().setValue(CanalLift.FACING,d);}
    ResearchScene.Layout layout(){return new ResearchScene.Layout(-128,28,8.4f,corner?7.8f:6.5f,corner?5.7f:4.7f,.05f);}
    BenchStand stand(){return stand;}
    void draw(BenchRenderer.Canvas c,float ticks){
        float phase=WorkshopMotion.reduced()?.55f:Math.floorMod((int)ticks,150)/150f;
        float y=rise*Math.min(Math.clamp((phase-.16f)/.34f,0,1),Math.clamp((.96f-phase)/.28f,0,1));
        var v=new CanalLiftRenderer.View();
        v.xy=polygon;v.masks=CanalLiftRenderer.edges(polygon);v.base=0;v.water=y;v.cap=Float.MAX_VALUE;v.lightCoords=LightCoordsUtil.FULL_BRIGHT;
        var level=Minecraft.getInstance().level;
        if(level!=null&&phase>=.08f&&phase<.62f)v.cargo=icons.parcel(demonstration,level);
        for(var t:shell){
            var s=t.state;var p=t.pos;
            if(p.equals(bottom))s=s.setValue(CanalLift.BERTH,y<=.02f?(phase<.16f?2:1):0);
            if(p.equals(top))s=s.setValue(CanalLift.BERTH,y>=rise-.02f?(phase<.62f?2:1):0);
            if(s.is(AQUEDUCT.get())&&phase>.68f&&phase<.96f)
                s=s.setValue(io.github.tki_sor.veilmatics.server.AqueductBlock.WATER,1);
            c.block(s,cx-p.getX(),p.getY()-cy,cz-p.getZ(),1);
        }
        var pose=c.pose();pose.pushPose();
        pose.translate(cx+.5,-cy,cz+.5);
        pose.rotateDegrees(Axis.YP,180);
        CanalLiftRenderer.submitLift(v,pose,c.out());
        pose.popPose();
    }
}
