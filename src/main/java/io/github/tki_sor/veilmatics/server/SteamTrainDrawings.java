package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/// Three workshop drawings use the same active stages; the boiler and both
/// nozzles appear wherever players put their real ports. None is a shape rule.
public final class SteamTrainDrawings {
    public enum Arrangement { FLOOR, TOWER, OFFSET, STARTER }
    public record Drawing(Map<BlockPos,BlockState> raw,Map<BlockPos,BlockState> fitted,SteamTrainLayout.Plan plan) {}
    private SteamTrainDrawings(){}

    public static Drawing build(Arrangement a) { return build(a,false); }
    public static Drawing build(Arrangement a,boolean sideVanes) {return build(a,sideVanes,false);}
    public static Drawing build(Arrangement a,boolean sideVanes,boolean castFeet) {
        var choices=new LinkedHashMap<BlockPos,BlockState>();
        var head=BlockPos.ZERO;
        var toward=a==Arrangement.TOWER?UP:EAST;
        face(choices,head,TRAIN_ALTERNATOR.get(),toward.getOpposite());
        int n=a==Arrangement.STARTER?1:3;
        for(int i=1;i<=n;i++)
            axial(choices,head.relative(toward,i), i==n?TRAIN_IMPULSE_WHEEL.get():TRAIN_EXPANSION_WHEEL.get(),toward);
        if(a==Arrangement.STARTER)face(choices,head.relative(toward,n+1),TRAIN_INLET.get(),toward);
        else axial(choices,head.relative(toward,n+1),TRAIN_THRUST_BEARING.get(),toward);
        if(sideVanes){
            var vane=toward.getAxis()==Direction.Axis.Y?WEST:UP;
            var middle=head.relative(toward,2);
            axial(choices,middle.relative(vane),TRAIN_DIFFUSER.get(),toward);
            axial(choices,middle.relative(vane.getOpposite()),TRAIN_DIFFUSER.get(),toward);
        }
        if(a==Arrangement.FLOOR&&castFeet){
            var middle=head.relative(toward,2);
            axial(choices,middle.north(),TRAIN_THRUST_BEARING.get(),NORTH);
            axial(choices,middle.south(),TRAIN_THRUST_BEARING.get(),SOUTH);
        }
        var first=head.relative(toward,n);
        var last=head.relative(toward);
        if(a==Arrangement.OFFSET) {
            var steam=first.north();
            choices.put(steam,TRAIN_STEAM_CHEST.get().defaultBlockState());
            choices.put(steam.north(),TRAIN_STEAM_CHEST.get().defaultBlockState());
            face(choices,steam.north().east(),TRAIN_INLET.get(),EAST);
            var wet=last.south();
            choices.put(wet,TRAIN_STEAM_CHEST.get().defaultBlockState());
            face(choices,wet.south(),TRAIN_EXHAUST.get(),SOUTH);
        } else if(a!=Arrangement.STARTER){
            var intake=a==Arrangement.TOWER?EAST:NORTH;
            face(choices,first.relative(intake),TRAIN_INLET.get(),intake);
            face(choices,last.south(),TRAIN_EXHAUST.get(),SOUTH);
        }
        var shape=VoxelPlant.preview(head,choices.get(head),p->choices.getOrDefault(p,Blocks.AIR.defaultBlockState()));
        var plan=SteamTrainLayout.read(shape);
        if(plan==null||!shape.formed())throw new IllegalStateException("Invalid steam-train drawing "+a);
        var model=new LinkedHashMap<BlockPos,BlockState>();
        for(var p:shape.parts().values()) model.put(p.pos(),VoxelPlant.projected(shape,p,choices.get(p.pos())));
        return new Drawing(Collections.unmodifiableMap(choices),Collections.unmodifiableMap(model),plan);
    }

    private static void face(Map<BlockPos,BlockState> cells,BlockPos pos,Block b,Direction side) {
        cells.put(pos,b.defaultBlockState().setValue(SteamTrainBlock.Port.FACE,side));
    }
    private static void axial(Map<BlockPos,BlockState> cells,BlockPos pos,Block b,Direction side) {
        cells.put(pos,b.defaultBlockState().setValue(SteamTrainBlock.Axial.AXIS,side.getAxis()));
    }
}
