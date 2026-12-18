package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.server.ClayWorks.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// The layout is cached, process state is not: each wet charge is a real,
/// breakable bed. A drawing can copy a floor, never its mud or its stored heat.
final class ClayWashFloor {
    record Line(BlockPos bed,BlockPos drain,boolean split,boolean waste,boolean paper,boolean rolled){}
    record Survey(VoxelPlant.Snapshot snapshot,List<Line> lines,List<Direction> taps){}
    private static final Map<ProcessBuffer,Survey> SHAPES=new WeakHashMap<>();
    static Survey survey(ProcessBuffer core,VoxelPlant.Snapshot s){
        var old=SHAPES.get(core);if(old!=null&&old.snapshot==s)return old;
        var head=s.parts().get(core.getBlockPos());var f=head.state().getValue(FACING);
        var taps=new ArrayList<Direction>();for(var d:Direction.values())if(head.exposed(d))taps.add(d);
        var lines=new ArrayList<Line>();var seen=new HashSet<BlockPos>();var queue=new ArrayDeque<BlockPos>();queue.add(head.pos().relative(f));
        while(!queue.isEmpty()){
            var p=queue.remove();if(!seen.add(p))continue;var part=s.parts().get(p);if(part==null)continue;boolean paper=part.role().equals(PaperMill.WIRE_BED);if(!paper&&!part.role().equals(BED))continue;
            var drain=p.below();var plate=s.parts().get(drain);
            if(plate!=null&&plate.role().equals(PLATE)){var exit=plate.state().getValue(FACING);
                if(plate.exposed(exit)){boolean split=false;for(var side:new Direction[]{exit.getClockWise(),exit.getCounterClockWise()}){
                    var blade=s.parts().get(drain.relative(side));if(blade!=null&&blade.role().equals(WIRE)&&blade.state().getValue(FACING)==side.getOpposite()){split=true;break;}}
                    var roller=s.parts().get(p.above());boolean nip=paper&&roller!=null&&roller.role().equals(PaperMill.COUCH)&&roller.state().getValue(FACING).getAxis()==exit.getAxis();
                    lines.add(new Line(p,drain,!paper&&split,plate.exposed(Direction.DOWN),paper,nip));}
            }
            // Slurry follows an actually touching bed and can drop, but it
            // cannot jump an air slot or climb back uphill through the frame.
            for(var d:Direction.Plane.HORIZONTAL)queue.add(p.relative(d));
            queue.add(p.below());
        }
        lines.sort(Comparator.comparingLong(a->a.bed.asLong()));
        var result=new Survey(s,List.copyOf(lines),List.copyOf(taps));SHAPES.put(core,result);return result;
    }
    private static @Nullable ResourceHandler<FluidResource> tap(ServerLevel l,BlockPos p,Survey plan,FluidResource water,int amount,Transaction preview){
        for(var face:plan.taps){var q=p.relative(face);if(!PowerCableBlock.activePosition(l,q))continue;
            var handler=l.getCapability(Capabilities.Fluid.BLOCK,q,face.getOpposite());if(handler==null)continue;
            for(int i=0;i<handler.size();i++)if(handler.getResource(i).equals(water)&&handler.getAmountAsLong(i)>=amount){
                try(var trial=Transaction.open(preview)){if(handler.extract(i,water,amount,trial)==amount)return handler;}}
        }return null;
    }
    static boolean withdraw(ServerLevel l,BlockPos p,Survey plan,FluidResource water,int amount,Transaction tx){
        var source=tap(l,p,plan,water,amount,tx);if(source==null)return false;
        for(int i=0;i<source.size();i++)if(source.getResource(i).equals(water)&&source.getAmountAsLong(i)>=amount)
            try(var check=Transaction.open(tx)){if(source.extract(i,water,amount,check)==amount){check.commit();return true;}}
        return false;
    }
    private static boolean empty(ServerLevel l,BlockPos p){var s=PowerCableBlock.loaded(l,p);return s!=null&&s.getBlock() instanceof Bed&&s.getValue(STAGE)==0;}
    private static boolean fill(ServerLevel l,ProcessBuffer core,Survey plan,Line line,Direction front){
        var p=core.getBlockPos();var st=PowerCableBlock.loaded(l,line.bed);if(st==null||!(st.getBlock() instanceof Bed)||st.getValue(STAGE)!=0)return false;
        var stock=new ArrayList<Container>(3);
        if(core.hatch!=null)stock.add(core.hatch.tray(MachinePorts.Role.FEED));
        for(var side:new Direction[]{front.getOpposite(),Direction.UP}){
            var q=p.relative(side);if(!PowerCableBlock.activePosition(l,q)||!ComparatorOutput.canNotify(l,q))continue;
            var inv=MechanicalPressBlock.inventory(l,q);if(inv!=null)stock.add(inv);
        }
        // Mud is already wet. It can neither consume nor reclaim manufactured
        // process water. Dry dirt needs a separate paid 250 mB withdrawal.
        for(var inv:stock)for(int slot=0;slot<inv.getContainerSize();slot++){
            var item=inv.getItem(slot);if(item.isEmpty()||!item.isComponentsPatchEmpty()||(!item.is(Items.MUD)&&!item.is(Items.DIRT)))continue;
            boolean dry=item.is(Items.DIRT);var press=ReedField.inputDrive(l,p,front);
            if(press==null)return false;
            var bill=new ElectricWorkshopBlock.Batch(l);
            var target=inv instanceof net.minecraft.world.level.block.entity.BlockEntity e?e.getBlockPos():p;
            if(!bill.sharedReserve(inv,target,item.getItem(),-1))continue;
            var water=FluidResource.of(Fluids.WATER);
            try(var tx=Transaction.openRoot()){
                if(dry&&!withdraw(l,p,plan,water,WASH_MB,tx))continue;
                if(!ReedField.drive(l,p,press,true)||!empty(l,line.bed))return false;
                if(!l.setBlock(line.bed,st.setValue(STAGE,1).setValue(RINSED,dry),Block.UPDATE_CLIENTS))return false;
                bill.release();tx.commit();return true;
            }
        }return false;
    }
    private static boolean press(ServerLevel l,Line line,BlockState state){
        var outlet=ProcessBuffer.get(l,line.drain,false);
        if(outlet==null||outlet.isRemoved()||SignalLanes.held(l,line.drain))return false;
        var tray=outlet.workshop().tray(MachinePorts.Role.PRODUCT);if(!tray.isEmpty())return false;
        var result=line.paper?Items.PAPER:line.split?Items.CLAY_BALL:Items.CLAY;int amount=line.split?PIECES:1;
        var bill=new ElectricWorkshopBlock.Batch(l);if(!bill.sharedReserve(tray,line.drain,result,amount))return false;
        boolean rinse=line.paper||state.getValue(RINSED);
        if(!l.setBlock(line.bed,state.setValue(STAGE,0).setValue(line.paper?PaperMill.BAMBOO:RINSED,false),Block.UPDATE_CLIENTS))return false;
        bill.release();Platen.wake(l,line.drain,1);
        if(rinse&&line.waste)RefluxStillBlock.captureAt(l,line.paper?PaperMill.WATER_MB:WASH_MB,List.of(line.drain.below()));
        return true;
    }
    static boolean run(ServerLevel l,BlockPos p,VoxelPlant.Snapshot shape){
        var core=ProcessBuffer.get(l,p,false);if(core==null||core.isRemoved()||SignalLanes.held(l,p))return false;
        var plan=survey(core,shape);if(plan.lines.isEmpty())return false;
        var front=core.getBlockState().getValue(FACING);
        var arr=plan.lines;int size=arr.size(),start=(int)Math.floorMod(l.getGameTime()/STEP,(long)size);
        // At most one new charge per shaft stroke. Extra beds let the previous
        // charge settle and drain while the next one is worked. A high inlet
        // is not a pump: only surveyed downhill/level beds participate.
        Line clay=null,paper=null;boolean preferPaper=false,worked=false;
        for(int j=0;j<size;j++){var line=arr.get((start+j)%size);if(SignalLanes.held(l,line.bed))continue;
            var state=PowerCableBlock.loaded(l,line.bed);if(state==null||!(state.getBlock() instanceof Bed||state.getBlock() instanceof PaperMill.Wire))continue;
            int stage=state.getValue(STAGE);
            if(line.paper)worked|=PaperMill.advance(l,core,line,state,front);
            if(stage==0){
                if(clay==null&&paper==null)preferPaper=line.paper;
                if(line.paper&&paper==null)paper=line;else if(!line.paper&&clay==null)clay=line;
            }else if(stage==3)press(l,line,state);
            else if(!line.paper)l.setBlock(line.bed,state.setValue(STAGE,stage+1),Block.UPDATE_CLIENTS);
        }
        // Try at most one empty station of each kind. A hopper full of cane
        // must not stall a paper branch simply because a clay bed sorts first.
        if(preferPaper&&paper!=null&&PaperMill.fill(l,core,plan,paper,front))return true;
        if(clay!=null&&fill(l,core,plan,clay,front))return true;
        if(!preferPaper&&paper!=null&&PaperMill.fill(l,core,plan,paper,front))return true;
        return worked;
    }
    static boolean unload(ServerLevel l,BlockPos p,BlockState s){
        var b=ProcessBuffer.get(l,p,false);if(b==null||b.hatch==null||!s.getValue(FORMED))return false;
        var tray=b.hatch.tray(MachinePorts.Role.PRODUCT);var st=tray.getItem(0);
        if(st.isEmpty())return false;
        var face=s.getValue(FACING);var q=p.relative(face);if(!PowerCableBlock.activePosition(l,q)||SignalLanes.held(l,p))return true;
        var target=l.getCapability(Capabilities.Item.BLOCK,q,face.getOpposite());if(target==null)target=BeltPortTransfer.at(l,q,face.getOpposite(),true);
        if(target==null)return true;
        var item=ItemResource.of(st);
        try(var tx=Transaction.openRoot()){int n=0;
            for(int slot=0;slot<target.size()&&n<st.getCount();slot++)n+=target.insert(slot,item,st.getCount()-n,tx);
            if(n>0){var taken=tray.removeItem(0,n);if(taken.getCount()==n)tx.commit();}}
        return !tray.isEmpty();
    }
    private ClayWashFloor(){}
}
