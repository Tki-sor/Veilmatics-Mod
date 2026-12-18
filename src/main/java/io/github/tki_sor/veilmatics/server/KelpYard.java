package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.KelpFarm.*;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// Buoys may turn and fork. Threads never turn underground or borrow roots
/// from another bay. All mature crops stay on the rope until physically accepted.
public final class KelpYard extends BlockEntity {
    private record Bed(BlockPos line,BlockPos top,int depth){}
    private record Feed(BlockPos port,Direction face){}
    private VoxelPlant.Snapshot previous;private List<Bed> beds=List.of();private List<Feed> ports=List.of();
    private int next,lastWild,lastTank;private long lastWater,lastBeat=Long.MIN_VALUE;
    public KelpYard(BlockPos p,BlockState s){super(ContentRegistry.KELP_YARD_ENTITY.get(),p,s);}
    private void map(VoxelPlant.Snapshot s){
        if(previous==s)return;previous=s;var parts=s.parts();var core=parts.get(s.core());
        var found=new ArrayList<Bed>();var feeds=new ArrayList<Feed>();var buoys=new HashSet<BlockPos>();
        var todo=new ArrayDeque<BlockPos>();todo.add(s.core().relative(core.state().getValue(FACING)));
        while(!todo.isEmpty()){
            var p=todo.remove();var f=parts.get(p);if(f==null||!f.role().equals(FLOAT)||!buoys.add(p))continue;
            for(int n=1;n<=DEPTH;n++){var line=p.below(n);var part=parts.get(line);if(part==null||!part.role().equals(LINE))break;found.add(new Bed(line,p,n));}
            for(var d:Direction.Plane.HORIZONTAL){var q=p.relative(d);var part=parts.get(q);
                if(part==null)continue;
                if(part.role().equals(FLOAT)&&!buoys.contains(q))todo.add(q);
                else if(part.role().equals(IN)){var facing=part.state().getValue(FACING);if(part.exposed(facing)){var port=new Feed(q,facing);if(!feeds.contains(port))feeds.add(port);}}}
        }
        found.sort(Comparator.comparingLong(b->b.line.asLong()));feeds.sort(Comparator.comparingLong(f->f.port.asLong()));beds=List.copyOf(found);ports=List.copyOf(feeds);
    }
    private static boolean wetColumn(ServerLevel l,Bed b){
        // Waterlogging is read live. A drained or broken upper rope blocks its
        // lower strings while its adjacent intact column can continue growing.
        for(int n=1;n<=b.depth;n++){var s=PowerCableBlock.loaded(l,b.top.below(n));if(s==null||!(s.getBlock() instanceof Line)||!s.getValue(WET))return false;}
        return true;
    }
    private static boolean ocean(ServerLevel l,BlockPos p){
        for(var side:Direction.Plane.HORIZONTAL)if(DistillationBody.marine(l,p.relative(side)))return true;return false;}
    private static boolean openWater(ServerLevel l,BlockPos p){
        for(var side:Direction.Plane.HORIZONTAL){var s=PowerCableBlock.loaded(l,p.relative(side));if(s!=null&&s.getFluidState().is(FluidTags.WATER)&&!(s.getBlock() instanceof Line))return true;}return false;}
    private AqueductCell.@Nullable Mouth intake(ServerLevel l){for(var f:ports){
        if(SignalLanes.held(l,f.port))continue;var m=AqueductCell.terminal(l,f.port.relative(f.face),f.face.getOpposite());
        if(m!=null&&m.out()&&m.stock()>=WATER)return m;}return null;}
    private boolean draw(ServerLevel l,AqueductCell.Mouth m,Direction face){
        var water=FluidResource.of(Fluids.WATER);try(var test=Transaction.openRoot()){if(m.extract(0,water,WATER,test)!=WATER)return false;}
        var axis=ReedField.inputDrive(l,worldPosition,face);if(axis==null||!ReedField.drive(l,worldPosition,axis,true))return false;
        try(var tx=Transaction.openRoot()){if(m.extract(0,water,WATER,tx)!=WATER)return false;tx.commit();}return true;}
    boolean advance(ServerLevel l,VoxelPlant.Snapshot shape){
        map(shape);if(beds.isEmpty()||SignalLanes.held(l,worldPosition))return false;
        var face=getBlockState().getValue(FACING);long now=l.getGameTime();
        if((lastBeat==Long.MIN_VALUE||now-lastBeat>=CYCLE)&&!l.isDarkOutside()&&l.dimensionType().hasSkyLight()&&!l.dimensionType().hasCeiling()){
            int natural=0,recirc=0;
            // If an inland supply runs low, finish the half-grown fronds first.
            // The lower pass sees only actual rooted stock: no rope grows twice per beat.
            for(int stage=2;stage>=1;stage--)for(int j=0;j<beds.size()&&natural+recirc<8;j++){
                var b=beds.get((int)Math.floorMod((long)next+j,beds.size()));var s=PowerCableBlock.loaded(l,b.line);
                if(s==null||!(s.getBlock() instanceof Line)||s.getValue(GROWTH)!=stage||!wetColumn(l,b)||!SkyExposure.above(l,b.top))continue;
                boolean wild=ocean(l,b.line);
                if(!wild){if(!openWater(l,b.line))continue;var m=intake(l);if(m==null||!draw(l,m,face))continue;}
                if(l.setBlock(b.line,s.setValue(GROWTH,s.getValue(GROWTH)+1),Block.UPDATE_CLIENTS)){if(wild)natural++;else recirc++;}
            }
            if(natural+recirc>0){lastBeat=now;lastWild=natural;lastTank=recirc;lastWater+=recirc*(long)WATER;next=(int)Math.floorMod((long)next+natural+recirc,beds.size());setChanged();}
        }
        return wind(l,face);
    }
    private boolean wind(ServerLevel l,Direction f){
        var exit=worldPosition.relative(f.getOpposite());if(!PowerCableBlock.activePosition(l,exit))return false;
        var out=l.getCapability(Capabilities.Item.BLOCK,exit,f);if(out==null)out=BeltPortTransfer.at(l,exit,f,true);if(out==null)return false;
        var source=ItemResource.of(Items.KELP);
        if(waiting>0){int sent;try(var tx=Transaction.openRoot()){sent=put(out,source,waiting,tx);if(sent==0)return false;tx.commit();}waiting-=sent;setChanged();return false;}
        for(var bed:beds){var s=PowerCableBlock.loaded(l,bed.line);
            if(s==null||!(s.getBlock() instanceof Line)||s.getValue(GROWTH)!=3||!wetColumn(l,bed))continue;
            try(var tx=Transaction.openRoot()){if(put(out,source,YIELD,tx)<=0)return false;}
            var shaft=ReedField.inputDrive(l,worldPosition,f);if(shaft==null||!ReedField.drive(l,worldPosition,shaft,true))return false;
            // Only commit the harvest when its first real item has somewhere to go.
            try(var tx=Transaction.openRoot()){int moved=put(out,source,YIELD,tx);
                if(moved==0||!l.setBlock(bed.line,s.setValue(GROWTH,1),Block.UPDATE_CLIENTS))return false;
                waiting=YIELD-moved;tx.commit();setChanged();return true;}
        }return false;
    }
    @Override public void preRemoveSideEffects(BlockPos p,BlockState s){
        if(level instanceof ServerLevel l&&waiting>0){int n=waiting;waiting=0;Block.popResource(l,p,new net.minecraft.world.item.ItemStack(Items.KELP,n));}
        super.preRemoveSideEffects(p,s);
    }
    private int waiting;
    private static int put(ResourceHandler<ItemResource> to,ItemResource item,int n,Transaction tx){
        int left=n;for(int i=0;i<to.size()&&left>0;i++)left-=to.insert(i,item,left,tx);return n-left;}
    long water(){return lastWater;}int spool(){return waiting;}
    Component status(ServerLevel l,VoxelPlant.Snapshot s,BlockPos p){
        map(s);for(var b:beds)if(b.line.equals(p)){var state=PowerCableBlock.loaded(l,p);int stage=state==null?0:state.getValue(GROWTH);
            String status=!wetColumn(l,b)?"dry":stage==0?"bare":stage==3?"ripe":!SkyExposure.above(l,b.top)?"shade":ocean(l,b.line)?"sea":"yard";
            return Component.translatable(K+status,b.depth,stage);}
        return Component.translatable(K+"read",beds.size(),lastWild,lastTank,lastWater,waiting);}
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);o.putInt("outbox",waiting);o.putInt("next_rope",next);o.putLong("last_growth",lastBeat);o.putLong("drawn_water",lastWater);}
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);waiting=Math.clamp(i.getIntOr("outbox",0),0,YIELD);next=Math.max(0,i.getIntOr("next_rope",0));lastBeat=i.getLongOr("last_growth",Long.MIN_VALUE);lastWater=Math.max(0,i.getLongOr("drawn_water",0));previous=null;}
}
