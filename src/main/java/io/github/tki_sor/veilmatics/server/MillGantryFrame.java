package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A shared frame becomes an open I-section only in a formed precision machine.
/// Its profile joins the occupied faces of this cell, not the machine's bounding box.
public final class MillGantryFrame extends VoxelPlantBlock {
    public static final BooleanProperty GIRDER = BooleanProperty.create("girder");
    public static final BooleanProperty OPTIC = BooleanProperty.create("optic");
    private static final Direction[] FACES=Direction.values();
    private static final VoxelShape[] SECTIONS=profiles();
    private static final VoxelShape[] OPTICAL=opticProfiles();

    public MillGantryFrame(Properties p) { super(p,null,"frame",false); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        super.createBlockStateDefinition(builder); builder.add(GIRDER,OPTIC);
    }
    public static BlockState dressed(BlockState state, @Nullable String family) {
        return state.getBlock() instanceof MillGantryFrame
                ? state.setValue(GIRDER,state.getValue(FORMED) && "precision".equals(family))
                       .setValue(OPTIC,state.getValue(FORMED) && "lunarium".equals(family)) : state;
    }

    private static VoxelShape[] profiles() {
        var sections=new VoxelShape[64];
        for(int mask=0;mask<64;mask++) {
            var shape=box(5.5,5.5,5.5,10.5,10.5,10.5);
            for(var face:FACES) if((mask & 1<<face.get3DDataValue())!=0) {
                double start=face.getAxisDirection()==Direction.AxisDirection.POSITIVE?8:0;
                double end=start+8;
                switch(face.getAxis()) {
                    case X -> shape=Shapes.or(shape,box(start,3.8,4.25,end,5,11.75),box(start,11,4.25,end,12.2,11.75),
                            box(start,5,7.25,end,11,8.75));
                    case Z -> shape=Shapes.or(shape,box(4.25,3.8,start,11.75,5,end),box(4.25,11,start,11.75,12.2,end),
                            box(7.25,5,start,8.75,11,end));
                    case Y -> shape=Shapes.or(shape,box(3.8,start,4.25,5,end,11.75),box(11,start,4.25,12.2,end,11.75),
                            box(5,start,7.25,11,end,8.75));
                }
            }
            sections[mask]=shape.optimize();
        }
        return sections;
    }

    /// Open silver-and-copper links connect actual neighbours only. A branch
    /// added later gains a solder collar; nothing is filled through empty air.
    private static VoxelShape[] opticProfiles(){
        var shapes=new VoxelShape[64];
        var hub=Shapes.or(box(4,4,4,12,12,12),box(3.6,6.6,3.6,12.4,9.4,12.4));
        var links=Shapes.rotateAll(Shapes.or(box(5,5,0,6.5,11,4.5),box(9.5,5,0,11,11,4.5),
                box(6.5,5,0,9.5,6.5,4.5),box(6.5,9.5,0,9.5,11,4.5),box(7.25,7.25,0,8.75,8.75,5),
                box(4.5,4.5,0,11.5,11.5,1)));
        for(int mask=0;mask<64;mask++){
            var shape=hub;
            for(var f:FACES)if((mask & 1<<f.get3DDataValue())!=0)shape=Shapes.or(shape,links.get(f));
            shapes[mask]=shape.optimize();
        }
        return shapes;
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        if(!state.getValue(GIRDER) && !state.getValue(OPTIC)) return super.getShape(state,level,pos,ctx);
        int mask=0;
        for(var f:FACES) if(joined(state,f)) mask|=1<<f.get3DDataValue();
        return state.getValue(OPTIC)?OPTICAL[mask]:SECTIONS[mask];
    }
}
