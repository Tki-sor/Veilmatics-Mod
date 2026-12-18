package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.ReedTerrace.*;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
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

/// The waterways, plants and the reel's delivery tray are the inventories.
/// Only the rotation through a field and its last irrigation time live here.
public final class ReedField extends BlockEntity {
    private record Furrow(BlockPos gate,Direction intake,List<BlockPos> soil,Set<BlockPos> membership){}
    private record Header(BlockPos reel,Direction face,List<BlockPos> row){}
    private VoxelPlant.Snapshot shape;private List<Furrow> furrows=List.of();private List<Header> heads=List.of();
    private Map<BlockPos,NurseryRoof.Bay> bays=Map.of();
    private long lastBeat=Long.MIN_VALUE;private int offset;
    public ReedField(BlockPos p,BlockState s){super(ContentRegistry.REED_FIELD_ENTITY.get(),p,s);}
    private void survey(VoxelPlant.Snapshot crop){
        if(crop==shape)return;shape=crop;var parts=crop.parts();var gates=new ArrayList<Furrow>();var reels=new ArrayList<Header>();
        for(var part:parts.values()){
            var at=part.pos();var s=part.state();
            if(s.getBlock() instanceof ReedTerrace.Gate){
                var face=s.getValue(FACING);if(!part.exposed(face))continue;
                var reached=new LinkedHashSet<BlockPos>();var todo=new ArrayDeque<BlockPos>();todo.add(at);
                while(!todo.isEmpty()){
                    var here=todo.remove();
                    for(var d:Direction.Plane.HORIZONTAL)for(int drop=0;drop<=1;drop++){
                        var other=here.relative(d).below(drop);var next=parts.get(other);
                        if(next==null||!next.role().equals(BED)||Math.abs(other.getX()-at.getX())+Math.abs(other.getZ()-at.getZ())>12)continue;
                        if(drop!=0&&parts.containsKey(other.above()))continue;
                        if(reached.add(other))todo.add(other);
                    }
                }
                gates.add(new Furrow(at,face,List.copyOf(reached),Set.copyOf(reached)));
            }else if(s.getBlock() instanceof Reel){
                var front=s.getValue(FACING);if(!part.exposed(front.getOpposite()))continue;
                var row=new ArrayList<BlockPos>();for(int i=1;i<=ROW;i++){var b=at.relative(front,i);var next=parts.get(b);if(next==null||!next.role().equals(BED))break;row.add(b);}
                reels.add(new Header(at,front,List.copyOf(row)));
            }
        }
        gates.sort(Comparator.comparingLong(g->g.gate.asLong()));reels.sort(Comparator.comparingLong(g->g.reel.asLong()));
        furrows=List.copyOf(gates);heads=List.copyOf(reels);bays=NurseryRoof.bays(crop);
    }
    /// Dropping to the next bed requires an actually clear lip. A new wall
    /// outside the installation must stop that branch without reforming the farm.
    private static Set<BlockPos> openRows(ServerLevel l,Furrow f){
        var open=new HashSet<BlockPos>();var queue=new ArrayDeque<BlockPos>();queue.add(f.gate);
        while(!queue.isEmpty()){
            var at=queue.remove();for(var d:Direction.Plane.HORIZONTAL){
                var next=at.relative(d);if(f.membership.contains(next)){if(open.add(next))queue.add(next);continue;}
                var below=next.below();if(!f.membership.contains(below)||open.contains(below))continue;
                var lip=PowerCableBlock.loaded(l,next);if(lip!=null&&lip.isAir()){open.add(below);queue.add(below);}
            }
        }return open;
    }
    static boolean light(ServerLevel l,BlockPos p){
        var above=PowerCableBlock.loaded(l,p.above());
        return above!=null&&above.isAir()&&!l.isDarkOutside()&&l.dimensionType().hasSkyLight()&&!l.dimensionType().hasCeiling()&&SkyExposure.above(l,p);
    }
    static AqueductCell.@Nullable Mouth water(ServerLevel l,Furrow f){
        var source=f.gate.relative(f.intake);var h=AqueductCell.terminal(l,source,f.intake.getOpposite());return h!=null&&h.out()?h:null;
    }
    void step(ServerLevel l,VoxelPlant.Snapshot s){
        if(Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return;
        survey(s);
        if(!SignalLanes.held(l,worldPosition)&&(lastBeat==Long.MIN_VALUE||l.getGameTime()-lastBeat>=BEAT)){
            boolean any=false;var served=new HashSet<BlockPos>();
            for(var gate:furrows){
                if(SignalLanes.held(l,gate.gate)||gate.soil.isEmpty())continue;var source=water(l,gate);if(source==null||source.stock()<WATER)continue;
                var wet=openRows(l,gate);int n=0;for(int i=0;i<gate.soil.size()&&n<FLOW;i++){
                    var p=gate.soil.get((i+Math.floorMod(offset,gate.soil.size()))%gate.soil.size());if(served.contains(p)||!wet.contains(p))continue;
                    var bed=PowerCableBlock.loaded(l,p);if(bed==null||!(bed.getBlock() instanceof Bed)||bed.getValue(GROWTH)==0||bed.getValue(GROWTH)>=4)continue;
                    var bay=bays.get(p);if(bay!=null&&!NurseryRoof.clear(l,p,bay))continue;
                    boolean sun=NurseryRoof.sun(l,p,bay);if(!sun&&(bay==null||bay.lamps().isEmpty()))continue;
                    if(source.stock()<WATER)break;
                    BlockPos lamp=null;
                    if(!sun){
                        // Check a live, unlocked water delivery before winding the lamp.
                        // Generator fuel handlers then run outside the fluid transaction.
                        try(var probe=Transaction.openRoot()){if(source.extract(0,FluidResource.of(Fluids.WATER),WATER,probe)!=WATER)continue;}
                        lamp=NurseryRoof.lightSource(l,bay);if(lamp==null)continue;
                    }
                    boolean drained;
                    try(var tx=Transaction.openRoot()){
                        if(source.extract(0,FluidResource.of(Fluids.WATER),WATER,tx)!=WATER)break;
                        if(lamp!=null&&!NurseryRoof.Lamp.consume(l,lamp))continue;
                        if(!l.setBlock(p,bed.setValue(GROWTH,bed.getValue(GROWTH)+1),Block.UPDATE_CLIENTS))continue;
                        drained=bay!=null&&NurseryRoof.collect(l,bay,tx);
                        tx.commit();
                    }
                    if(lamp!=null)NurseryRoof.mark(l,lamp);if(drained)NurseryRoof.mark(l,bay.gutter());
                    served.add(p);n++;any=true;
                }
            }
            // A dry or shaded installation may recover when next serviced;
            // it never accrues missed irrigation beats for later.
            if(any){offset=offset==Integer.MAX_VALUE?0:offset+1;lastBeat=l.getGameTime();setChanged();}
        }
        if(!SignalLanes.held(l,worldPosition))for(var head:heads)cut(l,head);
    }
    private static @Nullable ResourceHandler<ItemResource> receiver(ServerLevel l,Header h){
        var at=h.reel.relative(h.face.getOpposite());if(!PowerCableBlock.activePosition(l,at))return null;
        var out=l.getCapability(Capabilities.Item.BLOCK,at,h.face);
        return out!=null?out:BeltPortTransfer.at(l,at,h.face,true);
    }
    static int pack(ResourceHandler<ItemResource> out,int wanted,Transaction tx){
        var cane=ItemResource.of(Items.SUGAR_CANE);int left=wanted;
        for(int i=0;i<out.size()&&left>0;i++)left-=out.insert(i,cane,left,tx);return wanted-left;
    }
    static boolean drive(ServerLevel l,BlockPos p,Direction from,boolean spend){
        if(MechanicalPressBlock.waterShaft(l,p,from)==MechanicalPressBlock.Drive.RUNNING)return true;
        return MechanicalPressBlock.gearFeed(l,p,from,1,spend?MechanicalPressBlock.DriveIntent.RUN:MechanicalPressBlock.DriveIntent.PREVIEW).running();
    }
    /// Prefer a live shaft. A starter can wind from a weak grid only after
    /// something is actually ready to move; the caller confirms material and
    /// receiving space before it commits that otherwise-incomplete stroke.
    static @Nullable Direction inputDrive(ServerLevel l,BlockPos reel,Direction front){
        Direction waiting=null;
        for(var d:new Direction[]{front.getClockWise(),front.getCounterClockWise(),Direction.DOWN}){
            if(MechanicalPressBlock.waterShaft(l,reel,d)==MechanicalPressBlock.Drive.RUNNING)return d;
            var drive=MechanicalPressBlock.workshopOffer(l,reel,d);
            if(drive.running())return d;
            if(waiting==null&&drive==MechanicalPressBlock.Drive.MOTOR_WINDING)waiting=d;
        }
        return waiting;
    }
    private static void cut(ServerLevel l,Header h){
        var state=PowerCableBlock.loaded(l,h.reel);if(state==null||!(state.getBlock() instanceof Reel)||SignalLanes.held(l,h.reel))return;
        int holding=state.getValue(STOCK);
        if(holding==0&&CanePlanter.stroke(l,h.reel,h.face,h.row))return;
        var out=receiver(l,h);if(out==null)return;
        if(holding>0){
            try(var tx=Transaction.openRoot()){int moved=pack(out,holding,tx);if(moved==0)return;
                if(!l.setBlock(h.reel,state.setValue(STOCK,holding-moved),Block.UPDATE_CLIENTS))return;tx.commit();}
            return;
        }
        for(var p:h.row){var bed=PowerCableBlock.loaded(l,p);if(bed==null||!(bed.getBlock() instanceof Bed)||bed.getValue(GROWTH)!=4)continue;
            Direction shaft=inputDrive(l,h.reel,h.face);
            if(shaft==null)return;
            try(var tx=Transaction.openRoot()){
                int moved=pack(out,YIELD,tx);if(moved==0||!drive(l,h.reel,shaft,true))return;
                l.setBlock(p,bed.setValue(GROWTH,1),Block.UPDATE_CLIENTS);
                l.setBlock(h.reel,state.setValue(STOCK,YIELD-moved).setValue(CUTTING,true),Block.UPDATE_CLIENTS);tx.commit();
            }
            l.scheduleTick(h.reel,state.getBlock(),12);return;
        }
    }
    Component read(ServerLevel l,VoxelPlant.Snapshot s,BlockPos p,BlockState state){
        survey(s);if(state.getBlock() instanceof Bed){if(state.getValue(GROWTH)==4)return Component.translatable(K+"ripe");
            if(furrows.stream().noneMatch(f->f.membership.contains(p)&&openRows(l,f).contains(p)))return Component.translatable(K+"uphill");
            var bay=bays.get(p);if(bay!=null&&!NurseryRoof.clear(l,p,bay))return Component.translatable(NurseryRoof.NK+"blocked");
            if(!NurseryRoof.sun(l,p,bay))return Component.translatable(bay!=null&&!bay.lamps().isEmpty()?NurseryRoof.NK+"night":K+"shade");return Component.translatable(K+"growing",state.getValue(GROWTH)-1,3);}
        if(state.getBlock() instanceof NurseryRoof roof){
            if(roof instanceof NurseryRoof.Lamp)return Component.translatable(NurseryRoof.NK+"rail",bays.entrySet().stream().filter(b->b.getValue().lamps().contains(p)&&NurseryRoof.clear(l,b.getKey(),b.getValue())).count(),NurseryRoof.LIGHT_J);
            if(roof instanceof NurseryRoof.Gutter)return Component.translatable(NurseryRoof.NK+"return",bays.values().stream().filter(b->p.equals(b.gutter())).count(),NurseryRoof.RETURN_MB);
            return Component.translatable(NurseryRoof.NK+"covered",bays.values().stream().filter(b->p.equals(b.pane())).count());
        }
        if(state.getBlock() instanceof Reel){for(var h:heads)if(h.reel.equals(p))return Component.translatable(K+"row",h.row.size(),state.getValue(STOCK));return Component.translatable(K+"out_blocked");}
        for(var f:furrows)if(f.gate.equals(p)){var a=water(l,f);return Component.translatable(K+"gate",f.soil.size(),a==null?0:a.stock());}
        return Component.translatable(K+"water");
    }
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);o.putLong("last_irrigation",lastBeat);o.putInt("next_furrow",offset);}
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);lastBeat=i.getLongOr("last_irrigation",Long.MIN_VALUE);offset=Math.max(0,i.getIntOr("next_furrow",0));shape=null;}
}
