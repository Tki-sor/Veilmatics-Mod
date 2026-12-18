package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A research hall has one decision-making core and physical intake lanes.
/// Each sample reaches a powered bay only across the built sample rails.
public abstract class PavilionBlock extends VoxelPlantBlock {
    public static final String FAMILY = "research_pavilion";
    static final String KEY = "status.veilmatics.research_pavilion.";
    static final String HEAD = "pavilion_head", FEED = "pavilion_feed", BAY = "pavilion_bay", RAIL = "pavilion_rail";

    PavilionBlock(Properties p,String role,boolean core){super(p,FAMILY,role,core);}

    static boolean isSupply(String role){return role.equals(HEAD)||role.equals(FEED);}

    public static boolean isAnalyzer(BlockState state){
        return state.getBlock() instanceof IndustrialAnalyzerBlock || state.getBlock() instanceof Bay;
    }

    public static class Head extends PavilionBlock implements EntityBlock, PowerInlet {
        public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
        public static final BooleanProperty SECTIONED=BooleanProperty.create("sectioned");
        private static final VoxelShape BRIDGE = Shapes.or(
                box(2.05,0,2.05,4.4,8.9,4.4),box(11.6,0,2.05,13.95,8.9,4.4),
                box(2.05,0,11.6,4.4,8.9,13.95),box(11.6,0,11.6,13.95,8.9,13.95),
                box(2,8.9,2,14,11.4,14),box(2.5,11.4,3,7,15,7),box(9,11.4,9,13.5,13.4,13.5));
        public Head(Properties p){this(p,HEAD,true);}
        Head(Properties p,String role,boolean core){
            super(p,role,core);
            registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(SECTIONED,false));
        }
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return BRIDGE;}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){
            super.createBlockStateDefinition(builder);builder.add(FACING,SECTIONED);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context){
            return defaultBlockState().setValue(FACING,context.getNearestLookingDirection().getOpposite());
        }
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror r){return super.mirror(s,r).setValue(FACING,r.mirror(s.getValue(FACING)));}
        @Override protected boolean accepts(VoxelPlant.Snapshot s){
            return !PavilionDispatch.survey(s).owners().isEmpty();
        }
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){
            if(!PavilionDispatch.survey(s).owners().isEmpty())return null;
            boolean outward=s.parts().values().stream()
                    .anyMatch(p->isSupply(p.role())&&p.exposed(p.state().getValue(FACING)));
            return Component.translatable(KEY+(outward?"no_bay":"expose_input"));
        }
        @Override protected LayoutPort layoutPort(BlockState state){
            return new LayoutPort(state.getValue(FACING),Component.translatable(KEY+"intake"));
        }
        @Override public boolean acceptsPower(BlockState s,Direction side){
            return s.getValue(FORMED)&&!joined(s,side)&&side!=s.getValue(FACING);
        }
        @Override protected void shellChanged(ServerLevel level,BlockPos pos,BlockState shell){
            PowerCableBlock.refreshMachinePorts(level,pos,shell);LoomContact.refresh(level,pos);
        }
        @Override public PavilionSupply newBlockEntity(BlockPos p,BlockState s){return new PavilionSupply(p,s);}
        @Override protected boolean observesPlant(){return true;}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){PavilionSupply.wake(l,p,2);}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource ignored){
            if(TransportBlockEntity.present(l,p) instanceof PavilionSupply b)b.tick(l);
        }
        @Override protected InteractionResult useItemOn(ItemStack item,BlockState s,Level l,BlockPos p,Player player,
                                                         InteractionHand hand,BlockHitResult hit){
            if(hand!=InteractionHand.MAIN_HAND||hit.getDirection()!=Direction.UP
                    ||!item.is(io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_PROBE.get()))return InteractionResult.PASS;
            if(!(l instanceof ServerLevel server)||!(player instanceof ServerPlayer actor))return InteractionResult.SUCCESS;
            if(!MachinePorts.permitted(actor,server,p)||!PortReadout.allowedSight(actor,p))return InteractionResult.FAIL;
            var update=s.cycle(SECTIONED);
            if(!l.setBlock(p,update,UPDATE_ALL))return InteractionResult.FAIL;
            actor.sendOverlayMessage(Component.translatable(KEY+(update.getValue(SECTIONED)?"sections_enabled":"sections_disabled")));
            return InteractionResult.SUCCESS;
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player player,BlockHitResult h){
            if(!MachineHints.handsEmpty(player))return InteractionResult.PASS;
            if(l instanceof ServerLevel server&&player instanceof ServerPlayer actor&&MachinePorts.permitted(actor,server,p)){
                if(actor.isSecondaryUseActive()){
                    var block=server.getBlockEntity(p);
                    actor.sendOverlayMessage(block instanceof PavilionSupply carry?carry.recover(server,actor):readStatus(server,p,s));
                }
                else ResearchNetwork.open(actor,ResearchLedger.get(server));
            }
            return InteractionResult.SUCCESS;
        }
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
            var body=VoxelPlant.read(l,p);
            if(!body.formed())return body.message();
            return l.getBlockEntity(p) instanceof PavilionSupply stock?stock.status(l,body):body.message();
        }
    }

    /// An optional second intake, not a second controller. Its casing has a
    /// compact real supply tray and can face any separate delivery aisle.
    public static final class Feed extends Head {
        private static final VoxelShape DESK=Shapes.or(box(1.5,0,1.5,14.5,5,14.5),
                box(3,5,3,13,11,13),box(2,5,2,14,6.5,14));
        public Feed(Properties p){super(p,FEED,false);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return DESK;}
    }

    public static final class Rail extends PavilionBlock {
        private static final VoxelShape[] SHAPES = new VoxelShape[64];
        static {
            var center=box(4.5,4.5,4.5,11.5,11.5,11.5);
            var arms=new VoxelShape[]{box(6,0,6,10,4.5,10),box(6,11.5,6,10,16,10),
                    box(6,6,0,10,10,4.5),box(6,6,11.5,10,10,16),
                    box(0,6,6,4.5,10,10),box(11.5,6,6,16,10,10)};
            for(int mask=0;mask<SHAPES.length;++mask){
                var shape=center;
                for(int d=0;d<arms.length;++d)if((mask&(1<<d))!=0)shape=Shapes.or(shape,arms[d]);
                SHAPES[mask]=shape;
            }
        }
        public Rail(Properties p){super(p,RAIL,false);}
        @Override public BlockState formSurface(BlockState s,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> neighbors){
            if(!s.getValue(FORMED))return s;
            int joins=0;
            for(var face:Direction.values()){
                var other=neighbors.apply(p.relative(face));
                if(joined(s,face)&&other!=null&&other.getBlock() instanceof PavilionBlock)
                    joins|=1<<face.get3DDataValue();
            }
            return shell(s,true,joins);
        }
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){
            int mask=0;
            for(var face:Direction.values())if(joined(s,face))mask|=1<<face.get3DDataValue();
            return SHAPES[mask];
        }
    }

    public static final class Bay extends PavilionBlock implements EntityBlock, PowerInlet {
        private static final VoxelShape BAY_SHAPE=Shapes.or(box(1,0,1,15,4.2,15),
                box(2,4.2,10,5,15.5,14),box(11,4.2,10,14,15.5,14),
                box(2,13.2,4,14,16,14));
        public Bay(Properties p){super(p,BAY,false);}
        @Override public AnalyzerEntity newBlockEntity(BlockPos p,BlockState s){return new AnalyzerEntity(p,s);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return BAY_SHAPE;}
        @Override public boolean acceptsPower(BlockState state,Direction face){return state.getValue(FORMED)&&!joined(state,face);}
        @Override protected void shellChanged(ServerLevel level,BlockPos pos,BlockState shell){
            PowerCableBlock.refreshMachinePorts(level,pos,shell);LoomContact.refresh(level,pos);
        }
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){
            if(l.getBlockEntity(p) instanceof AnalyzerEntity bench)bench.step(l);
        }
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
            if(!PavilionRail.connected(l,p))return Component.translatable(KEY+"isolated_bay");
            return l.getBlockEntity(p) instanceof AnalyzerEntity bench?bench.status(l):super.readStatus(l,p,s);
        }
        @Override protected InteractionResult useItemOn(ItemStack item,BlockState s,Level l,BlockPos p,Player player,
                                                         InteractionHand hand,BlockHitResult hit){
            if(hand!=InteractionHand.MAIN_HAND||item.isEmpty()||player.isSecondaryUseActive())return InteractionResult.PASS;
            if(l instanceof ServerLevel server&&player instanceof ServerPlayer actor&&MachinePorts.permitted(actor,server,p)
                    &&l.getBlockEntity(p) instanceof AnalyzerEntity bench)return bench.use(server,actor,item);
            return InteractionResult.SUCCESS;
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player player,BlockHitResult hit){
            if(!MachineHints.handsEmpty(player))return InteractionResult.PASS;
            if(l instanceof ServerLevel server&&player instanceof ServerPlayer actor&&MachinePorts.permitted(actor,server,p)
                    &&l.getBlockEntity(p) instanceof AnalyzerEntity bench)return bench.use(server,actor,ItemStack.EMPTY);
            return InteractionResult.SUCCESS;
        }
    }
}
