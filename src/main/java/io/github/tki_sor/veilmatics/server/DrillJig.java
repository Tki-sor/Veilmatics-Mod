package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.*;

/// A low, open drill bushing. The contact shoe lowers only while this particular
/// position is being cut; decorative shell updates do not rebuild the machine.
public final class DrillJig extends VoxelPlantBlock{
    static final String ROLE="drill_jig";
    public static final BooleanProperty CONTACT=BooleanProperty.create("cutting");
    private static final VoxelShape BODY=Shapes.or(box(1.5,0,.75,4.5,3.5,15.25),box(11.5,0,.75,14.5,3.5,15.25),
        box(.5,3,.5,15.5,6.75,5.25),box(.5,3,10.75,15.5,6.75,15.5),
        box(.5,3,5.25,5.25,6.75,10.75),box(10.75,3,5.25,15.5,6.75,10.75),
        box(3.5,6.75,3.5,12.5,8.5,5.5),box(3.5,6.75,10.5,12.5,8.5,12.5),
        box(3.5,6.75,5.5,5.5,8.5,10.5),box(10.5,6.75,5.5,12.5,8.5,10.5));
    private static final class Contacts extends HashMap<BlockPos,Long>{long sweep;}
    private static final Map<ServerLevel,Contacts> ACTIVE=new WeakHashMap<>();
    public DrillJig(Properties p){super(p,"precision",ROLE,false);registerDefaultState(defaultBlockState().setValue(CONTACT,false));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(CONTACT);}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(CONTACT,false),b.setValue(CONTACT,false));}
    @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(CONTACT,false);}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return BODY;}
    static void contact(ServerLevel l,BlockPos p){
        var s=l.getBlockState(p);if(!(s.getBlock() instanceof DrillJig jig))return;
        long now=l.getGameTime();var map=ACTIVE.computeIfAbsent(l,q->new Contacts());
        if(now>=map.sweep){map.entrySet().removeIf(e->e.getValue()<now-40);map.sweep=now+200;}Long old=map.put(p,now+12);
        if(!s.getValue(CONTACT))l.setBlock(p,s.setValue(CONTACT,true),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
        if(old==null)l.scheduleTick(p,jig,12);
    }
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource rand){
        super.tick(s,l,p,rand);var map=ACTIVE.get(l);var expiry=map==null?null:map.get(p);
        if(expiry!=null&&expiry>l.getGameTime()){l.scheduleTick(p,this,(int)(expiry-l.getGameTime()));return;}
        if(map!=null)map.remove(p);
        var live=l.getBlockState(p);if(live.is(this)&&live.getValue(CONTACT))
            l.setBlock(p,live.setValue(CONTACT,false),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state,ServerLevel level,BlockPos pos,boolean moved){
        // clear every obsolete contact before this location next holds a jig
        var map=ACTIVE.get(level);if(map!=null)map.remove(pos);super.affectNeighborsAfterRemoval(state,level,pos,moved);
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        if(s.getValue(CONTACT))return Component.translatable("status.veilmatics.drill_jig.cutting");
        var grid=FormedBoring.templateAt(l,p,VoxelPlant.read(l,p));
        return grid==null?Component.translatable("tooltip.veilmatics.item.drill_jig.layout"):
            Component.translatable(grid.screen()!=null?"status.veilmatics.drill_jig.area":"status.veilmatics.drill_jig.line",grid.holes().size());
    }
}
