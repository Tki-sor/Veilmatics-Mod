package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;
import static io.github.tki_sor.veilmatics.server.RollStandBlock.*;

/** Section-local mesh of a single cast stand. No item, entity, ticking renderer or
 * independent inventory. Center cell beneath the master remains a functioning belt. */
public final class RollCastingBlock extends Block implements PowerInlet {
    public static final IntegerProperty PART=IntegerProperty.create("part",1,11);
    static final int MANDATORY=7;
    public static final int COUNT=11;
    public RollCastingBlock(Properties p){
        super(p);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(PART,1)
            .setValue(FINISH,false).setValue(LIFTED,false).setValue(DRIVE_LEFT,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
        b.add(FACING,PART,FINISH,LIFTED,DRIVE_LEFT);
    }
    public static BlockPos offset(Direction f,int slot){
        var v=RollCastingShapes.OFFSET[slot];
        return BlockPos.ZERO.relative(f.getClockWise(),v[0]).above(v[1]).relative(f.getOpposite(),v[2]);
    }
    public static BlockState part(BlockState h,int slot){
        return ContentRegistry.ROLL_STAND_CASTING.get().defaultBlockState().setValue(PART,slot)
           .setValue(FACING,h.getValue(FACING)).setValue(LIFTED,h.getValue(LIFTED))
           .setValue(FINISH,h.getValue(FINISH)).setValue(DRIVE_LEFT,h.getValue(DRIVE_LEFT));
    }
    private static BlockPos owner(BlockState s,BlockPos p){return p.subtract(offset(s.getValue(FACING),s.getValue(PART)));}
    private static boolean ours(BlockState s,Direction f,int slot){
        return s.getBlock() instanceof RollCastingBlock && s.getValue(PART)==slot && s.getValue(FACING)==f;
    }
    private static boolean toe(BlockState s){return s.getBlock() instanceof RollCastingBlock&&s.getValue(PART)>MANDATORY;}
    static @Nullable BlockPos obstruction(Level w,BlockPos p,BlockState h){
        var f=h.getValue(FACING);
        for(int i=1;i<=MANDATORY;i++){
            var q=p.offset(offset(f,i));var s=PowerCableBlock.loaded(w,q);
            if(s==null||w.isOutsideBuildHeight(q)||(!s.isAir()&&!ours(s,f,i)&&!toe(s)))return q;
        }return null;
    }
    static void form(ServerLevel w,BlockPos p,BlockState h){
        if(obstruction(w,p,h)!=null) return;
        var f=h.getValue(FACING);
        for(int n=1;n<=COUNT;n++){
            var q=p.offset(offset(f,n));var old=PowerCableBlock.loaded(w,q);
            if(old==null)continue;
            var fitted=part(h,n);
            if(old==fitted)continue;
            if(old.isAir()||ours(old,f,n)||(n<=MANDATORY&&toe(old)))
                w.setBlock(q,fitted,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
        }
        if(!h.getValue(FITTED)){
            h=h.setValue(FITTED,true);w.setBlock(p,h,Block.UPDATE_ALL);
        }
        // Copper cable joins depend on the newly available outside sockets.
        for(var side:new Direction[]{f.getClockWise(),f.getCounterClockWise()})
            w.updateNeighborsAt(p.relative(side),ContentRegistry.ROLL_STAND_CASTING.get());
        tune(w,p,h);
    }
    static void strip(ServerLevel world,BlockPos p,BlockState h){
        var f=h.getValue(FACING);
        for(int i=1;i<=COUNT;i++){
            var q=p.offset(offset(f,i));var s=PowerCableBlock.loaded(world,q);
            if(s!=null&&ours(s,f,i))world.removeBlock(q,false);
        }
    }
    static boolean poweredSide(Level w,BlockPos p,Direction side){
        var s=PowerCableBlock.loaded(w,p.relative(side,2));
        return s!=null&&(PowerCableBlock.isSource(s)||PowerCableBlock.isConductor(s)||Conduits.is(s));
    }
    static void tune(ServerLevel w,BlockPos p,BlockState h){
        if(!h.is(ContentRegistry.ROLL_STAND.get())||!h.getValue(FITTED))return;
        var side=h.getValue(FACING).getClockWise();
        boolean hasLeft=poweredSide(w,p,side.getOpposite()),hasRight=poweredSide(w,p,side);
        if(hasLeft==hasRight||hasLeft==h.getValue(DRIVE_LEFT))return;
        var next=h.setValue(DRIVE_LEFT,hasLeft);w.setBlock(p,next,Block.UPDATE_ALL);
        sync(w,p,next);
    }
    static void sync(ServerLevel w,BlockPos p,BlockState h){
        var f=h.getValue(FACING);
        for(int i=1;i<=COUNT;i++){
            var q=p.offset(offset(f,i));var old=PowerCableBlock.loaded(w,q);
            if(old!=null&&ours(old,f,i))w.setBlock(q,part(h,i),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
        }
    }
    static int draw(ServerLevel w,BlockPos p,BlockState h,int ask,int nominal){
        // Select *one* physically wired inlet. Dry/committed accounting and electrical
        // limits remain those of the existing network, never a credit per casting.
        var socket=MachinePorts.resolved(w,p,MachinePorts.Role.POWER,null);
        var f=h.getValue(FACING);
        if(socket==null||socket==Direction.UP){
            int paid=PowerCableBlock.transfer(w,p,Direction.UP,ask,nominal,true);
            if(paid>0||socket==Direction.UP)return paid;
        }
        var side=h.getValue(DRIVE_LEFT)?f.getCounterClockWise():f.getClockWise();
        for(int i=0;i<2;i++,side=side.getOpposite()){
            if(socket!=null&&socket!=side)continue;
            var edge=p.relative(side);var s=PowerCableBlock.loaded(w,edge);
            if(s==null||!(s.getBlock() instanceof RollCastingBlock)||!p.equals(owner(s,edge)))continue;
            int paid=PowerCableBlock.transfer(w,edge,side,ask,nominal,true);if(paid>0)return paid;
        }return 0;
    }
    @Override public boolean acceptsPower(BlockState s,Direction face){
        var v=RollCastingShapes.OFFSET[s.getValue(PART)];
        return v[1]==0&&v[2]==0&&face==(v[0]<0?s.getValue(FACING).getCounterClockWise():s.getValue(FACING).getClockWise());
    }
    @Override protected BlockState rotate(BlockState s,net.minecraft.world.level.block.Rotation r){
        return s.setValue(FACING,r.rotate(s.getValue(FACING)));
    }
    @Override protected BlockState mirror(BlockState s,net.minecraft.world.level.block.Mirror m){
        if(m==net.minecraft.world.level.block.Mirror.NONE)return s;
        var f=s.getValue(FACING);
        var before=RollCastingShapes.OFFSET[s.getValue(PART)];
        for(int n=1;n<=COUNT;n++){
            var a=RollCastingShapes.OFFSET[n];
            if(a[0]==-before[0]&&a[1]==before[1]&&a[2]==before[2])
                return s.setValue(PART,n).setValue(FACING,m.mirror(f)).cycle(DRIVE_LEFT);
        }
        return s;
    }
    @Override protected void neighborChanged(BlockState s,Level w,BlockPos p,Block b,@Nullable Orientation o,boolean moved){
        if(w instanceof ServerLevel sw&&!sw.getBlockTicks().hasScheduledTick(p,this))sw.scheduleTick(p,this,1);
    }
    @Override protected void tick(BlockState s,ServerLevel w,BlockPos p,RandomSource random){
        var q=owner(s,p);var h=PowerCableBlock.loaded(w,q);
        if(h==null)return;
        if(!h.is(ContentRegistry.ROLL_STAND.get())||h.getValue(FACING)!=s.getValue(FACING)){
            w.removeBlock(p,false);return;
        }
        if(s.getValue(PART)<=MANDATORY)tune(w,q,h);
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState s,ServerLevel w,BlockPos p,boolean moved){
        if(s.getValue(PART)>MANDATORY)return;
        var q=owner(s,p);var h=PowerCableBlock.loaded(w,q);
        if(h!=null&&h.is(ContentRegistry.ROLL_STAND.get())&&h.getValue(FITTED)&&h.getValue(FACING)==s.getValue(FACING))
            w.destroyBlock(q,true);
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){
        return RollCastingShapes.get(s.getValue(PART),s.getValue(FACING),s.getValue(LIFTED),s.getValue(DRIVE_LEFT),s.getValue(FINISH));
    }
    @Override public net.minecraft.world.item.ItemStack getCloneItemStack(net.minecraft.world.level.LevelReader w,BlockPos p,BlockState s,boolean data,Player actor){
        return ContentRegistry.ROLL_STAND_ITEM.get().getDefaultInstance();
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player player,BlockHitResult hit){
        var q=owner(s,p);var h=PowerCableBlock.loaded(w,q);
        return h!=null&&h.getBlock() instanceof RollStandBlock stand
            ?stand.useWithoutItem(h,w,q,player,hit):InteractionResult.PASS;
    }
}
