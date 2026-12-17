package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PressureBank;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/// A real pressure gallery: charge through blue inlets; release only
/// through the opposite, independent bronze outlets. No pressure is
/// stored in a frame or virtual block inside the occupied boundary.
public class SteamReservoirBlock extends VoxelPlantBlock {
    static final String STATUS = "status.veilmatics.steam_reservoir.";
    static final String BANK="steam_bank", IN="steam_in", OUT="steam_out";
    private SteamReservoirBlock(Properties p,String role,boolean core) {super(p,"steam_reservoir",role,core);}

    public static final class Core extends SteamReservoirBlock implements EntityBlock {
        static final BooleanProperty ENABLED=BooleanProperty.create("enabled");
        public Core(Properties p) {
            super(p,"steam_reservoir_core",true);
            registerDefaultState(defaultBlockState().setValue(ENABLED,true));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block,BlockState> b) {
            super.createBlockStateDefinition(b);
            b.add(ENABLED);
        }
        @Override protected boolean shapeChanged(BlockState old,BlockState next) {
            return super.shapeChanged(old.setValue(ENABLED,true),next.setValue(ENABLED,true));
        }
        @Override public SteamGallery newBlockEntity(BlockPos p,BlockState s) { return new SteamGallery(p,s); }
        @Override protected boolean accepts(VoxelPlant.Snapshot s) {
            boolean inlet=false,outlet=false;
            for (var part:s.parts().values()) if (part.state().getBlock() instanceof Port) {
                boolean active=part.exposed(part.state().getValue(Port.FACING));
                inlet|=active && part.role().equals(IN);
                outlet|=active && part.role().equals(OUT);
            }
            return inlet && outlet && s.count(BANK)>0;
        }
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s) {
            if (s.count(BANK)==0) return Component.translatable(STATUS+"need_pod");
            for (var role:new String[]{ IN,OUT }) {
                boolean external=s.parts().values().stream().anyMatch(part->part.role().equals(role)
                        && part.exposed(part.state().getValue(Port.FACING)));
                if (!external) return Component.translatable(STATUS+"need_"+role);
            }
            return null;
        }
        @Override protected void plantChanged(ServerLevel level,BlockPos pos,VoxelPlant.Snapshot snapshot) {
            if (snapshot.formed()) wake(level,pos,2);
        }
        @Override protected void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random) {
            if (state.getValue(ENABLED)) SteamGallery.charge(level,pos);
        }
        static void wake(ServerLevel level,BlockPos pos,int delay) {
            var state=PowerCableBlock.loaded(level,pos);
            if (state!=null && state.getBlock() instanceof Core && state.getValue(ENABLED)
                    && !level.getBlockTicks().hasScheduledTick(pos,state.getBlock())) level.scheduleTick(pos,state.getBlock(),delay);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
            if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer actor)) return InteractionResult.SUCCESS;
            if (actor.isSecondaryUseActive()) {
                if (!MachinePorts.permitted(actor,server,pos)) return InteractionResult.FAIL;
                state=state.cycle(ENABLED);
                server.setBlock(pos,state,UPDATE_CLIENTS);
                if(state.getValue(ENABLED)) wake(server,pos,1);
            }
            actor.sendOverlayMessage(readStatus(server,pos,state));
            return InteractionResult.SUCCESS;
        }
    }

    public static final class Pod extends SteamReservoirBlock implements EntityBlock {
        static final BooleanProperty PRESSURIZED=BooleanProperty.create("pressurized");
        public Pod(Properties p) {
            super(p,BANK,false);
            registerDefaultState(defaultBlockState().setValue(PRESSURIZED,false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block,BlockState> b) {
            super.createBlockStateDefinition(b);
            b.add(PRESSURIZED);
        }
        @Override protected BlockState planState(BlockState state) {
            return super.planState(state).setValue(PRESSURIZED,false);
        }
        @Override protected boolean shapeChanged(BlockState old,BlockState next) {
            return super.shapeChanged(old.setValue(PRESSURIZED,false),next.setValue(PRESSURIZED,false));
        }
        @Override public SteamGallery newBlockEntity(BlockPos p,BlockState s) { return new SteamGallery(p,s); }
    }

    public static final class Port extends SteamReservoirBlock {
        public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
        final boolean intake;
        public Port(Properties p,boolean intake) {
            super(p,intake?IN:OUT,false);
            this.intake=intake;
            registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block,BlockState> b) {
            super.createBlockStateDefinition(b); b.add(FACING);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            var face=ctx.getClickedFace();
            var support=ctx.getLevel().getBlockState(ctx.getClickedPos().relative(face.getOpposite()));
            return defaultBlockState().setValue(FACING,support.getBlock() instanceof SteamDuctBlock || Conduits.is(support)
                    ? face.getOpposite() : face);
        }
        @Override protected BlockState rotate(BlockState s,Rotation r) {
            return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));
        }
        @Override protected BlockState mirror(BlockState s,Mirror m) {
            return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));
        }
        @Override protected @Nullable LayoutPort layoutPort(BlockState s) {
            return new LayoutPort(s.getValue(FACING),Component.translatable(STATUS+role()));
        }
    }

    @Override public Component readStatus(ServerLevel level,BlockPos pos,BlockState state) {
        var shape=VoxelPlant.read(level,pos);
        var body=SteamGallery.core(level,shape);
        if (body==null) {
            var pod=SteamGallery.at(level,pos);
            if (state.getBlock() instanceof Pod && pod!=null && pod.bank.strokes()>0)
                return Component.translatable(STATUS+"sealed",EngineeringUnits.energy(pod.bank.energyJ()));
            return shape.message();
        }
        var stats=body.stats(level,shape);
        return Component.translatable(STATUS+"fill", stats.strokes(),stats.capacity(),
                EngineeringUnits.energy(stats.energy()),Component.translatable(STATUS+
                        (body.getBlockState().getValue(Core.ENABLED)?"fill_open":"fill_closed")));
    }
}
