package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class PressSideClearanceTest {
    public static void main(String[] args){
        var root=new BlockPos(-8_500_002,42,10_200_002);
        var turn=root.east();var out=turn.south();
        var fromDie=new PressSideClearance.Hop(root,turn);
        var sideArm=new PressSideClearance.Hop(turn,out);
        double deck=root.getY()+PressSideClearance.DECK;
        var seam=new Vec3(turn.getX(),deck+.08,turn.getZ()+.5);
        var genuinelyEmptyNotch=new Vec3(root.getX()+.5,deck+.08,out.getZ()+.5);
        check(fromDie.sweep().contains(seam),"genuinely occupied material crosses the block seam");
        check(!fromDie.sweep().contains(genuinelyEmptyNotch)&&!sideArm.sweep().contains(genuinelyEmptyNotch),
            "neither half of the L reserves the unused inside corner");
        check(!sideArm.sweep().intersects(new AABB(root.south()).move(0,-.8,0)),
            "the player-sized passage under the adjacent open corner is not claimed");
        var share=new PressSideClearance.Hop(turn.north(),turn);
        check(fromDie.sweep().intersects(PressSideClearance.Load.sweeping(share.from(),share).box()),
            "two physical incoming seats actually contend for their shared transfer location");
        var parked=PressSideClearance.Load.at(out,out,.5);
        check(parked.box().minY>deck&&sideArm.sweep().intersects(parked.box()),
            "the second real piece at the receiver blocks the incoming parcel, even on a slightly taller bed");
        check(!PressSideClearance.headClear(.80,.5)&&PressSideClearance.headClear(.90,.5),
            "a press head lower than real cargo cannot authorize the side stroke");
        check(fromDie.sweep().equals(new PressSideClearance.Hop(turn,root).sweep()),
            "local geometry is identical for the two legal traversal directions");
        var follower=PressSideClearance.Load.at(root,root,PressSideClearance.DECK);
        var front=java.util.List.of(follower);
        check(PressSideClearance.occupied(fromDie.sweep(),turn,front)==follower,
            "full first acquisition must reject a second blank at the source");
        check(PressSideClearance.occupied(fromDie.slice(.5,.625),turn,front)==follower,
            "half a block of headway is still too short for two physical blanks");
        check(PressSideClearance.occupied(fromDie.slice(.625,.75),turn,front)==null,
            "already-cleared source may refill while the leading blank advances");
        check(PressSideClearance.occupied(fromDie.slice(0,.125),root,front)==null,
            "the real owner does not block itself");
        var eastCargo=PressSideClearance.Load.at(turn,fromDie,.75);
        check(PressSideClearance.occupied(share.slice(.75,.875),share.from(),java.util.List.of(eastCargo))==eastCargo,
            "lateral feeds still interlock their actual overlapping arrival at the common roller");
        invalid(root,root.east(2));
        invalid(root,root.above());
        invalid(root,out);
        System.out.println("PRESS_SIDE_CLEARANCE: seam=true notch_open=true competing_junction=true die_gate=true no_unsupported_jump=true paid_slice_frees_rear=true real_follower_gap=true");
    }
    private static void invalid(BlockPos from,BlockPos to){
        try{new PressSideClearance.Hop(from,to);}
        catch(IllegalArgumentException ex){return;}
        throw new AssertionError("No lateral reach over an absent physical step");
    }
    private static void check(boolean pass,String why){if(!pass)throw new AssertionError(why);}
}
