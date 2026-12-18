package io.github.tki_sor.veilmatics.server;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Real open etching castings. Each outline is backed by its own cut geometry.
final class EtchPortGeometry {
    private record Casting(Map<Direction,VoxelShape> open,Map<Direction,VoxelShape> masked){
        Casting(VoxelShape open,VoxelShape cap){this(Shapes.rotateAll(open),Shapes.rotateAll(Shapes.or(open,cap).optimize()));}
        VoxelShape shape(Direction direction,boolean faceJoined){return (faceJoined?masked:open).get(direction);}
    }
    private static VoxelShape part(double x1,double y1,double z1,double x2,double y2,double z2){
        return Shapes.box(x1/16,y1/16,z1/16,x2/16,y2/16,z2/16);
    }
    private static VoxelShape join(VoxelShape... parts){return Shapes.or(Shapes.empty(),parts).optimize();}
    private static final Casting STOCK=new Casting(
            join(part(1,1,9,15,2.1,15),
                    part(2,2,10,3.75,8,14),
                    part(12.25,2,10,14,8,14),
                    part(1.6,3.1,0.3,14.4,4.45,13.4),
                    part(1.6,4.2,0.3,3.7,7.8,12.8),
                    part(12.3,4.2,0.3,14.4,7.8,12.8),
                    part(1.5,7.65,0.45,4.05,8.65,12.9),
                    part(11.95,7.65,0.45,14.5,8.65,12.9),
                    part(4.4,4.5,2,5.45,5.4,11.75),
                    part(10.55,4.5,2,11.6,5.4,11.75),
                    part(4.9,3.85,13.15,11.1,8.95,15.75),
                    part(5.2,8.9,11.7,10.8,10,15.7)),
            join(part(3,4,0.18,13,5.2,0.8),
                    part(3,5,0.18,4.5,8.7,0.8),
                    part(11.5,5,0.18,13,8.7,0.8)));
    private static final Casting WATER=new Casting(
            join(part(4.25,4.05,0.25,11.75,11.95,1.6),
                    part(4.95,5.6,1.55,11.05,10.4,3.2),
                    part(5.6,6.25,3.15,10.4,9.75,11.8),
                    part(6.3,6.65,3.25,9.7,9.35,11.75),
                    part(4.9,5.7,11.55,11.1,10.3,15.7),
                    part(4.8,1,10.5,11.2,4,15.6),
                    part(5.5,3.9,12,10.5,6.4,14.4),
                    part(7.15,8.7,6,8.85,13.2,7.65),
                    part(4.85,12.4,5.55,11.15,13.65,8.1),
                    part(3.7,12.7,5.65,4.9,13.4,8.0),
                    part(11.1,12.7,5.65,12.3,13.4,8.0)),
            join(part(5.75,6.2,0.07,10.25,9.8,0.35),
                    part(7.45,6.5,0,8.55,9.5,0.3)));
    private static final Casting GRAINS=new Casting(
            join(part(1.1,1.1,0.4,14.9,2.7,6.5),
                    part(2.2,2.4,6.4,13.8,3.75,10.95),
                    part(3.2,3.5,10.85,12.8,4.85,15.7),
                    part(1.1,2.55,0.45,2.7,5.2,7.8),
                    part(13.3,2.55,0.45,14.9,5.2,7.8),
                    part(2.2,4.5,6.5,3.75,7.2,15.25),
                    part(12.25,4.5,6.5,13.8,7.2,15.25),
                    part(5.0,0.4,11.05,6.1,3.65,14.7),
                    part(9.9,0.4,11.05,11.0,3.65,14.7),
                    part(4.2,5.1,11.8,11.8,6.1,12.8),
                    part(4.2,5.1,13.8,11.8,6.1,14.8),
                    part(6.9,6,14.55,9.1,8.0,15.85)),
            join(part(1.25,2.65,0.1,14.75,5.45,0.55),
                    part(3.5,3.55,0,12.5,4.25,0.45)));
    private static final Casting CRYSTAL=new Casting(
            join(part(2,1.75,8.55,14,3.25,14.7),
                    part(3.7,3.1,10.4,5,5.05,13),
                    part(11,3.1,10.4,12.3,5.05,13),
                    part(4.9,4.75,0.4,11.1,5.85,14.6),
                    part(3.0,5,0.3,5.25,7.85,14.9),
                    part(10.75,5,0.3,13,7.85,14.9),
                    part(3.2,7.65,0.65,4.65,8.4,8.85),
                    part(11.35,7.65,0.65,12.8,8.4,8.85),
                    part(5.3,5.82,2.1,10.7,6.3,8.1),
                    part(3.35,8.2,9.55,4.65,10.25,14.8),
                    part(11.35,8.2,9.55,12.65,10.25,14.8),
                    part(5.2,6.35,14.4,10.8,8.4,15.85)),
            join(part(3.05,5.05,0.08,12.95,7.7,0.46),
                    part(5.6,5.8,0,10.4,7.05,0.24)));
    private static final Casting POWER=new Casting(
            join(part(1.25,11.3,3,14.75,13,15.65),
                    part(1.65,2.2,11.25,3.35,11.4,15.35),
                    part(12.65,2.2,11.25,14.35,11.4,15.35),
                    part(1,1.15,10.8,4,2.55,15.7),
                    part(12,1.15,10.8,15,2.55,15.7),
                    part(4.85,10.95,4.1,6.35,14.5,14.85),
                    part(9.65,10.95,4.1,11.15,14.5,14.85),
                    part(4.25,10.25,11.55,6.9,11.2,14.85),
                    part(9.1,10.25,11.55,11.75,11.2,14.85),
                    part(5.85,7.0,0.4,10.15,10.35,6.1),
                    part(6.3,7.25,0.12,9.7,10.1,1),
                    part(3.6,12.75,5,12.4,13.8,6.1)),
            join(part(5.75,7.0,0.05,10.25,10.4,0.55),
                    part(6.8,7.65,0,9.2,9.75,0.27)));
    static @Nullable VoxelShape at(String role,Direction face,boolean sealed){
        var casting=switch(role){
            case EtchingPart.STOCK -> STOCK;
            case EtchingPart.WATER -> WATER;
            case EtchingPart.GRAINS -> GRAINS;
            case EtchingPart.CRYSTAL -> CRYSTAL;
            case EtchingPart.POWER -> POWER;
            default -> null;
        };
        return casting==null?null:casting.shape(face,sealed);
    }
    private EtchPortGeometry(){}
}
