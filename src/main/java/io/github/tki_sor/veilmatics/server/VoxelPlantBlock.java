package io.github.tki_sor.veilmatics.server;

import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// One genuine cell in a player-built machine. The six JOINED flags only
/// describe faces shared with that machine, not touching terrain or other blocks.
public class VoxelPlantBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final BooleanProperty FORMED = BooleanProperty.create("formed");
    private static final BooleanProperty[] JOINED = {BlockStateProperties.DOWN,BlockStateProperties.UP,
            BlockStateProperties.NORTH,BlockStateProperties.SOUTH,BlockStateProperties.WEST,BlockStateProperties.EAST};
    private static final VoxelShape FRAME = Shapes.or(box(.75,0,.75,2.5,16,2.5),box(13.5,0,.75,15.25,16,2.5),
            box(.75,0,13.5,2.5,16,15.25),box(13.5,0,13.5,15.25,16,15.25),box(2.5,0,.75,13.5,2,2.5),
            box(2.5,0,13.5,13.5,2,15.25),box(.75,0,2.5,2.5,2,13.5),box(13.5,0,2.5,15.25,2,13.5));

    private final @Nullable String family;
    private final String role;
    private final boolean core;

    public VoxelPlantBlock(Properties properties, @Nullable String family, String role, boolean core) {
        super(properties);
        if (core && family == null) throw new IllegalArgumentException("A plant core needs a family");
        if (role.isEmpty()) throw new IllegalArgumentException("A plant part needs a role");
        this.family = family;
        this.role = role;
        this.core = core;
        registerDefaultState(shell(defaultBlockState(),false,0));
    }

    public static VoxelPlantBlock frame(Properties properties) {
        return new MillGantryFrame(properties);
    }

    /// Membership, highlights and drawing previews all use this two-sided contract.
    /// If either occupied face is sealed, neighbouring bodies never share that edge.
    protected boolean admitsJoint(BlockState state, Direction face) { return true; }

    /// A pair can share an occupied face without sharing a shaft or enclosure.
    /// Most assemblies have no mate-specific restriction.
    protected boolean acceptsMate(BlockState state,Direction face,BlockState mate){return true;}

    public static boolean structuralJoint(BlockState a, Direction face, @Nullable BlockState b) {
        return a.getBlock() instanceof VoxelPlantBlock near && near.admitsJoint(a,face)
                && b != null && b.getBlock() instanceof VoxelPlantBlock far && far.admitsJoint(b,face.getOpposite())
                && near.acceptsMate(a,face,b)&&far.acceptsMate(b,face.getOpposite(),a);
    }

    public final @Nullable String family() { return family; }
    public final String role() { return role; }
    public final boolean isPlantCore() { return core; }

    /// Opt-in for a face with a real configured valve, hatch or shaft.
    public record LayoutPort(Direction face, Component label) {}

    protected @Nullable LayoutPort layoutPort(BlockState state) { return null; }

    /// Some service sockets can be reassigned independently of the cabinet facing.
    protected @Nullable LayoutPort layoutPort(ServerLevel level, BlockPos pos, BlockState state) { return layoutPort(state); }

    /// Explain a missing functional detail from the same structural snapshot.
    /// Read it once when probing, never in a tick or model extraction.
    protected @Nullable Component layoutHint(VoxelPlant.Snapshot snapshot) { return null; }

    /// Core-specific structural prerequisites. Do not read the world or recurse
    /// into VoxelPlant.read here; the whole structure is already in the snapshot.
    protected boolean accepts(VoxelPlant.Snapshot snapshot) { return true; }

    /// Check only the real installation and movement space for this layout.
    /// Return the physical obstruction, or null if the mechanism can clear it.
    protected VoxelPlant.@Nullable Obstruction clearance(VoxelPlant.Snapshot shape,VoxelPlant.Space space){return null;}

    /// Called after the common structural snapshot and baked shell are applied.
    /// An intact but offline/incomplete core retains its own paid work and storage.
    protected boolean observesPlant() {return isPlantCore();}
    protected void plantChanged(ServerLevel level, BlockPos pos, VoxelPlant.Snapshot snapshot) {}

    /// The local exterior or formation flag changed. Blocks with real ports can
    /// invalidate their adjacent networks without polling every machine tick.
    protected void shellChanged(ServerLevel level, BlockPos pos, BlockState shell) {}

    public static boolean joined(BlockState state, Direction face) {
        return state.hasProperty(FORMED) && state.getValue(JOINED[face.get3DDataValue()]);
    }

    /// Bake neighbouring *roles*, not merely occupied faces, into a static
    /// surface. The default needs no neighbour lookups; callers can supply a
    /// survey, a blueprint, or a real specimen without touching live chunks.
    public BlockState formSurface(BlockState state, BlockPos pos, java.util.function.Function<BlockPos,@Nullable BlockState> neighbors) { return state; }

    /// A family may replace only the parts actually included in its assembled mesh.
    /// Both gameplay and previews supply the same immutable structural snapshot.
    protected BlockState projectAssembly(BlockState state,VoxelPlant.Snapshot shape,BlockPos pos) { return state; }

    static BlockState shell(BlockState state, boolean formed, int joined) {
        state = state.setValue(FORMED,formed);
        if (!formed) state = MillGantryFrame.dressed(state,null);
        for (var face : Direction.values()) {
            var index = face.get3DDataValue();
            state = state.setValue(JOINED[index],formed && (joined & (1 << index)) != 0);
        }
        return state;
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(FORMED);
        builder.add(JOINED);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state,level,pos,old,moved);
        if (!(level instanceof ServerLevel server)) return;
        if (!old.is(this) || shapeChanged(old,state)) VoxelPlant.changed(server,pos);
    }

    /// Subclasses may exclude purely cosmetic state such as lamp brightness
    /// or a quantized window fill level; changing any inlet must keep invalidation.
    protected boolean shapeChanged(BlockState old, BlockState next) {
        return shell(old,false,0) != shell(next,false,0);
    }

    /// A rotated blueprint keeps controls but never a running lamp, a filled
    /// window, or a charged part. The ordinary family only needs the bare shell.
    protected BlockState planState(BlockState live) { return shell(live,false,0); }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        super.affectNeighborsAfterRemoval(state,level,pos,moved);
        VoxelPlant.changed(level,pos);
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) { return transform(state,rotation::rotate); }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) { return transform(state,mirror::mirror); }

    private static BlockState transform(BlockState state, UnaryOperator<Direction> turn) {
        int mask = 0;
        for (var face : Direction.values())
            if (joined(state,face)) mask |= 1 << turn.apply(face).get3DDataValue();
        return shell(state,state.getValue(FORMED),mask);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(FORMED) || !role.equals("frame") ? Shapes.block() : FRAME;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos,
                                                          Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && world instanceof ServerLevel level
                && MachinePorts.permitted(actor,level,pos)) actor.sendOverlayMessage(readStatus(level,pos,state));
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return VoxelPlant.read(level,pos).message();
    }
}
