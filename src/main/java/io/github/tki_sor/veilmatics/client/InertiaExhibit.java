package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.server.InertiaBlock;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import io.github.tki_sor.veilmatics.simulation.InertiaRotor;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

/// Both exhibits are buildable. The reserve preview uses the same spatial mass
/// map as the real flywheel renderer, not a fixed ready-made rotor mesh.
final class InertiaExhibit {
    private record Cell(BlockPos p,BlockState s){}
    private final List<Cell> fixed;
    private final InertiaRotor rotor;
    private final int center;
    InertiaExhibit(boolean tall){
        int h=tall?4:1;center=tall?2:1;
        var cells=new LinkedHashMap<BlockPos,BlockState>();var words=new ArrayList<Integer>();
        cells.put(BlockPos.ZERO,INERTIA_SPINDLE.get().defaultBlockState());cells.put(BlockPos.ZERO.east(),FLYWHEEL_CLUTCH.get().defaultBlockState().setValue(InertiaBlock.Clutch.FACING,Direction.EAST));
        for(int y=1;y<=h;y++)cells.put(BlockPos.ZERO.above(y),FLYWHEEL_AXLE.get().defaultBlockState());
        for(int deck=0;deck<(tall?2:1);deck++){
            int y=deck==0?1:4,r=tall?2:1;
            for(int sign:new int[]{-1,1})for(int j=1;j<=r;j++){
                int x=deck==0?sign*j:0,z=deck==1?sign*j:0,m=j==r?InertiaRotor.RIM:InertiaRotor.SPOKE;
                words.add(InertiaRotor.cell(x,y,z,m));cells.put(new BlockPos(x,y,z),(j==r?FLYWHEEL_RIM:FLYWHEEL_SPOKE).get().defaultBlockState());
            }
        }
        rotor=InertiaRotor.build(words.stream().mapToInt(Integer::intValue).toArray(),h,0);
        var generated=new ArrayList<Cell>();cells.forEach((p,raw)->{
            if(raw.getBlock()==FLYWHEEL_SPOKE.get()||raw.getBlock()==FLYWHEEL_RIM.get())return;
            var s=raw.setValue(VoxelPlantBlock.FORMED,true);
            for(var side:Direction.values())s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side),cells.containsKey(p.relative(side)));
            generated.add(new Cell(p,s));
        });fixed=List.copyOf(generated);
    }
    void draw(BenchRenderer.Canvas c,float time){
        for(var v:fixed)c.block(v.s,-v.p.getX(),v.p.getY()-center,-v.p.getZ(),1);
        var g=new HydroKinetics.State();g.show=g.flywheelPit=g.close=true;g.gear=12;g.inertia=rotor;
        g.turns=WorkshopMotion.reduced()?.1f:(time/100f)%1;g.lightCoords=LightCoordsUtil.FULL_BRIGHT;
        var e=ResearchScene.observer(c).pos;double a=g.turns*Math.TAU,co=Math.cos(a),si=Math.sin(a),x=(e.x-.5)*16,z=(e.z-.5)*16;
        g.eye=new SolidView(co*x-si*z,16*(e.y-.5+center),si*x+co*z);
        var p=c.pose();p.pushPose();p.rotateDegrees(Axis.YP,180);p.translate(-.5f,-center-.5f,-.5f);HydroKinetics.draw(g,p,c.out());p.popPose();
    }
}
