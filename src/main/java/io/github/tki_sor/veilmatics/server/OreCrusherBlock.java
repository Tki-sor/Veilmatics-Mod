package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

public non-sealed class OreCrusherBlock extends MineralMillBlock {
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty TRAINED=net.minecraft.world.level.block.state.properties.BooleanProperty.create("racked");
    public static final int WORK_J = 2000, CYCLE = 20;
    private static final VoxelShape BED = Block.box(0, 0, 0, 16, 14, 16);

    /// The same rolls take quarry stone after the ore stock runs out.
    public enum Feed {
        IRON(1, Items.RAW_IRON), COPPER(2, Items.RAW_COPPER),
        STONE(3, Items.COBBLESTONE), GRAVEL(8, Items.GRAVEL);

        private final int program;
        public final Item input;

        Feed(int program, Item input) {
            this.program = program;
            this.input = input;
        }

        public Item product() {
            return switch (this) {
                case IRON -> ContentRegistry.CRUSHED_IRON.get();
                case COPPER -> ContentRegistry.CRUSHED_COPPER.get();
                case STONE -> Items.GRAVEL;
                case GRAVEL -> Items.SAND;
            };
        }

        public String page() {
            return "crush_" + name().toLowerCase(java.util.Locale.ROOT);
        }

        public boolean ore() { return this == IRON || this == COPPER; }

        public static @Nullable Feed read(int program) {
            return switch (program & ~PAID) {
                case 1 -> IRON;
                case 2 -> COPPER;
                case 3 -> STONE;
                case 8 -> GRAVEL;
                default -> null;
            };
        }

        public static @Nullable Feed of(Item item) {
            if (item == Items.RAW_IRON) return IRON;
            if (item == Items.RAW_COPPER) return COPPER;
            if (item == Items.COBBLESTONE) return STONE;
            return item == Items.GRAVEL ? GRAVEL : null;
        }
    }

    public OreCrusherBlock(BlockBehaviour.Properties properties) {
        super(properties, WORK_J, CYCLE, 0);
        registerDefaultState(defaultBlockState().setValue(TRAINED,false));
    }

    /// Formation changes the static housing as well as the drive connection.
    /// The shared train graph is read from its existing change-driven cache.
    @Override protected void tick(BlockState state,ServerLevel level,BlockPos pos,net.minecraft.util.RandomSource random){
        super.tick(state,level,pos,random);
        var current=level.getBlockState(pos);
        if(!current.is(this))return;
        boolean formed=CrusherRollBlock.TRAIN.read(level,pos).active();
        if(formed!=current.getValue(TRAINED))level.setBlock(pos,current.setValue(TRAINED,formed),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
    }
    private static boolean installed(ServerLevel l,BlockPos p){return CrusherRollBlock.TRAIN.read(l,p).active();}
    @Override void stroke(ServerLevel l,BlockPos p,BlockState state,ProcessBuffer tank,MachinePorts ports){
        if(installed(l,p)){
            for(var side:new MachinePorts.Role[]{MachinePorts.Role.FEED,MachinePorts.Role.PRODUCT}){
                var blocked=CrusherThroat.obstruction(l,p,ports,side);
                if(blocked!=null){report(l,p,ports,ProcessBuffer.PAUSED,tank.recipe(),progress(tank),side);return;}
            }
        }
        super.stroke(l,p,state,tank,ports);
    }
    @Override boolean connected(ServerLevel l,BlockPos p,MachinePorts ports,int program){
        var cut=Feed.read(program);
        return !installed(l,p)||cut==null||!cut.ore()||CrusherThroat.obstruction(l,p,ports,MachinePorts.Role.BYPRODUCT)==null;
    }
    @Override public int tankCapacity() { return 0; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING,TRAINED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return BED;
    }

    @Override boolean accepts(Item material) { return Feed.of(material) != null; }

    @Override Cuts cuts(BlockState state, Item material) {
        var feed = Feed.of(material);
        return new Cuts(feed.program, feed.product(), 1, feed.ore() ? Items.SAND : null, feed.ore() ? 1 : 0);
    }

    @Override protected void onPlace(BlockState s,Level l,BlockPos p,BlockState old,boolean moved){
        super.onPlace(s,l,p,old,moved);
        if (!(l instanceof ServerLevel server)) return;
        if (!old.is(this) || old.getValue(FACING)!=s.getValue(FACING) ||
                this instanceof CrusherRollBlock && old.getValue(CrusherRollBlock.PULLED)!=s.getValue(CrusherRollBlock.PULLED))
            CrusherRollBlock.TRAIN.changed(server,p);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState s,ServerLevel l,BlockPos p,boolean moved){
        CrusherRollBlock.TRAIN.changed(l,p);
        super.affectNeighborsAfterRemoval(s,l,p,moved);
    }

    @Override void delivered(ServerLevel level, int program) {
        if (Feed.read(program).ore()) PlantMilestone.CRUSHED.earn(level);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer actor) MachinePortsMenu.open(actor, pos);
        return InteractionResult.SUCCESS;
    }

    // A pulled cylinder is deliberately excluded from productive capacity. Locate it
    // from the attached drive, too, without adding an idle/every-tick area scan.
    static @Nullable BlockPos serviceAt(ServerLevel l,BlockPos head){
        var shape=CrusherRollBlock.TRAIN.read(l,head);
        var members=new java.util.ArrayList<>(shape.parts());members.add(head);
        for(var member:members){
            var mine=l.getBlockState(member);
            for(var dir:Direction.Plane.HORIZONTAL){
                var adjacent=member.relative(dir);
                var other=PowerCableBlock.loaded(l,adjacent);
                if(other!=null&&other.getBlock() instanceof CrusherRollBlock&&other.getValue(CrusherRollBlock.PULLED)
                        &&(other.getValue(FACING)==dir.getOpposite()
                        ||mine.getBlock() instanceof CrusherRollBlock&&mine.getValue(FACING)==dir))return adjacent;
            }
        }
        return null;
    }
    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if(!(this instanceof CrusherRollBlock)){
            var service=serviceAt(level,pos);
            if(service!=null)return Component.translatable("status.veilmatics.crusher_roll.pulled",service.getX(),service.getY(),service.getZ());
        }
        var drive = ProcessBuffer.get(level, pos, false);
        var feed = drive == null ? null : Feed.read(drive.recipe());
        if(installed(level,pos)){
            var ports=MachinePorts.resolve(level,pos,state);
            for(var side:new MachinePorts.Role[]{MachinePorts.Role.FEED,MachinePorts.Role.PRODUCT,MachinePorts.Role.BYPRODUCT}){
                if(side==MachinePorts.Role.BYPRODUCT&&(feed==null||!feed.ore()))continue;
                var stop=CrusherThroat.obstruction(level,pos,ports,side);
                if(stop!=null)return stop.message();
            }
        }
        if (feed == null) return Component.translatable("status.veilmatics.ore_crusher.empty");
        return Component.translatable("status.veilmatics.ore_crusher.read", feed.input.getDefaultInstance().getHoverName(),
                feed.product().getDefaultInstance().getHoverName(), progress(drive));
    }
}
