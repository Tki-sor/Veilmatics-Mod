package io.github.tki_sor.veilmatics.server;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/// Selects the A+ art casting for a recognized short-stroke line.
/// Recognition, process capacity and payment stay on the ordinary press.
public final class PortalPressArtSample {
    private PortalPressArtSample() {}

    /// One selected casting and wheel for normal simulation on both sides.
    /// The design comparison can explicitly render the other reference variant.
    public static PortalPressArtProfile.Variant variant() {
        return PortalPressArtProfile.Variant.THICK_BODY;
    }

    public static PressFlywheelProfile wheel(PortalPressPlan.Bridge bridge) {
        return isArtLine(bridge)?wheel(variant()):PressFlywheelProfile.STANDARD;
    }

    public static PressFlywheelProfile wheel(PressPortalSketch.Shape shape) {
        return isArtLine(shape)?wheel(variant()):PressFlywheelProfile.STANDARD;
    }

    public static PressFlywheelProfile wheel(PortalPressArtProfile.Variant variant) {
        return variant==PortalPressArtProfile.Variant.LARGE_WHEEL?
            PressFlywheelProfile.LARGE_WHEEL:PressFlywheelProfile.THICK_CAST;
    }

    public static boolean isCompact(PortalPressPlan.Bridge bridge) {
        if(bridge.stations().size()!=1)return false;
        var station=bridge.stations().getFirst();
        return matches(bridge.link(),bridge.front(),bridge.crown(),bridge.bedLine(),bridge.rear(),
            station.die(),station.ram());
    }

    public static boolean isCompact(PressPortalSketch.Shape shape) {
        if(shape.seats().size()!=1)return false;
        var station=shape.seats().getFirst();
        return matches(shape.link(),shape.front(),shape.crown(),shape.bed(),shape.rear(),
            station.die(),station.ram());
    }

    /// The short tool stroke can use the approved casting along any accepted
    /// shaft. The surveyed list, not the first station or a preset spacing,
    /// decides where a local head exists. Tall tools retain their own frame.
    public static boolean isArtLine(PortalPressPlan.Bridge bridge) {
        if(bridge.stations().isEmpty()||bridge.rear().isEmpty()||bridge.crown().isEmpty()||bridge.bedLine().size()!=bridge.crown().size())return false;
        return bridge.front().getAxis().isHorizontal()&&bridge.link().getY()-bridge.bedY()==3
            &&bridge.stations().stream().allMatch(s->s.die().getY()==bridge.bedY()
                &&s.ram().equals(s.die().above(2))&&bridge.crown().contains(s.ram().above()));
    }

    public static boolean isArtLine(PressPortalSketch.Shape shape) {
        if(shape.seats().isEmpty()||shape.rear().isEmpty()||shape.crown().isEmpty()||shape.bed().size()!=shape.crown().size())return false;
        return shape.front().getAxis().isHorizontal()&&shape.link().getY()-shape.floorY()==3
            &&shape.seats().stream().allMatch(s->s.die().getY()==shape.floorY()
                &&s.ram().equals(s.die().above(2))&&shape.crown().contains(s.ram().above()));
    }

    /// Use the original real side foot, including after an extension. A
    /// position behind the middle cannot gain a phantom mount in empty air.
    public static int cabinetSide(PortalPressPlan.Bridge bridge,@Nullable BlockPos cabinet) {
        if(cabinet==null||!isArtLine(bridge))return 0;
        for(var s:bridge.stations())if(bridge.rear().contains(s.die().relative(bridge.front().getOpposite()))) {
            int side=cabinetSide(s.die(),bridge.front(),cabinet); if(side!=0)return side;
        }
        return 0;
    }

    public static @Nullable BlockPos cabinetBase(PressPortalSketch.Shape shape,@Nullable BlockPos cabinet) {
        if(cabinet==null||!isArtLine(shape))return null;
        for(var s:shape.seats())if(shape.rear().contains(s.die().relative(shape.front().getOpposite()))
            &&cabinetSide(s.die(),shape.front(),cabinet)!=0)return s.die();
        return null;
    }

    public static int cabinetSide(PressPortalSketch.Shape shape,@Nullable BlockPos cabinet) {
        var base=cabinetBase(shape,cabinet);
        return base==null?0:cabinetSide(base,shape.front(),cabinet);
    }

    private static int cabinetSide(BlockPos die,Direction front,BlockPos cabinet) {
        var rear=die.relative(front.getOpposite());
        var right=front.getClockWise();
        if(cabinet.equals(rear.relative(right)))return 1;
        if(cabinet.equals(rear.relative(right.getOpposite())))return -1;
        return 0;
    }

    private static boolean matches(BlockPos link,Direction front,List<BlockPos> crown,List<BlockPos> floor,
                                   List<BlockPos> rear,BlockPos die,BlockPos ram) {
        if(!front.getAxis().isHorizontal()||crown.size()!=1||floor.size()!=1||rear.size()!=5
                ||!crown.getFirst().equals(link)||!link.below().equals(ram)||!link.below(3).equals(die)
                ||!floor.getFirst().equals(die.below()))return false;
        var behind=link.relative(front.getOpposite());
        for(int drop=0;drop<=4;drop++)if(!rear.contains(behind.below(drop)))return false;
        return true;
    }
}
