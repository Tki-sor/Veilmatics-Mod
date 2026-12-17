package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/// A stacked, branching wash floor. A discharge can treat another charge only if
/// the water can actually fall from the first deck into a lower one. Each fresh
/// stream and each physical bed can be used once per pulse; a fork does not
/// duplicate water, a catch bin does not multiply solids.
public final class GravityWash extends VoxelPlantBlock implements ProcessBuffer.Host,PowerInlet {
    public static final String FAMILY="gravity_wash", PUMP="headworks", CHANNEL="flume", SCREEN="screen", MAGNET="drum";
    private static final int REUSE=3, RINSE_MB=50;
    private static final Direction[] FLOW={Direction.DOWN,Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};
    private static final Map<ProcessBuffer,Circuit> CACHE=new WeakHashMap<>();
    public GravityWash(Properties p){super(p,FAMILY,PUMP,true);}
    public static VoxelPlantBlock channel(Properties p){return new VoxelPlantBlock(p,FAMILY,CHANNEL,false);}
    @Override public boolean acceptsPower(BlockState s,Direction d){return true;}
    @Override public boolean waterFace(BlockState s,MachinePorts ports,Direction face){return face==null||!joined(s,face);}
    @Override public int tankCapacity(){return 8000;}
    @Override protected InteractionResult useItemOn(ItemStack held,BlockState s,Level l,BlockPos p,Player u,InteractionHand hand,BlockHitResult hit){
        return ProcessBuffer.bucket(held)?ProcessBuffer.interact(held,s,l,p,u,hand,hit.getDirection()):super.useItemOn(held,s,l,p,u,hand,hit);
    }

    public static class Deck extends VoxelPlantBlock implements ProcessBuffer.Host {
        public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
        public static final BooleanProperty MOVING=BooleanProperty.create("washing");
        public Deck(Properties p,boolean magnetic){
            super(p,FAMILY,magnetic?MAGNET:SCREEN,false);
            registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(MOVING,false));
        }
        @Override public int tankCapacity(){return 0;}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){
            super.tick(s,l,p,r);WashLanding.drain(l,p);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext ctx){return defaultBlockState().setValue(FACING,ctx.getHorizontalDirection().getOpposite());}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACING,MOVING);}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return a.getValue(FACING)!=b.getValue(FACING);}
        @Override protected BlockState planState(BlockState live){return super.planState(live).setValue(MOVING,false);}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){if(!s.formed())mark(l,p,false);else WashLanding.wake(l,p);}
        @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),Component.translatable("status.veilmatics.gravity_wash.discharge"));}
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
            var u=ProcessBuffer.get(l,p,false);return Component.translatable("status.veilmatics.gravity_wash.deck",u==null?0:u.joules(),
                    role().equals(MAGNET)?MagneticSeparatorBlock.WORK_J:RiffleBlock.WORK_J);
        }
    }
    /// Adjacent, parallel screen beds share a transverse feed trough. This is
    /// derived from physical neighbors, not copied when placing a blueprint.
    public static final class Screen extends Deck {
        public static final IntegerProperty BANK=IntegerProperty.create("bank",0,3);
        public Screen(Properties p){super(p,false);registerDefaultState(defaultBlockState().setValue(BANK,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(BANK);}
        private static boolean joins(@Nullable BlockState s,Direction facing){return s!=null&&s.getBlock() instanceof Screen&&s.getValue(FACING)==facing;}
        @Override public BlockState formSurface(BlockState s,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> near){
            if(!s.getValue(FORMED))return s.setValue(BANK,0);
            var f=s.getValue(FACING);
            return s.setValue(BANK,(joins(near.apply(p.relative(f.getCounterClockWise())),f)?1:0)
                    |(joins(near.apply(p.relative(f.getClockWise())),f)?2:0));
        }
        @Override protected BlockState planState(BlockState live){return super.planState(live).setValue(BANK,0);}
    }
    private static void mark(ServerLevel l,BlockPos p,boolean active){var s=l.getBlockState(p);
        if(s.getBlock() instanceof Deck&&s.getValue(Deck.MOVING)!=active)l.setBlock(p,s.setValue(Deck.MOVING,active),Block.UPDATE_CLIENTS);}
    static boolean bed(VoxelPlant.Part p){return p!=null&&(p.role().equals(SCREEN)||p.role().equals(MAGNET));}

    /// Only open channels carry the stream. Frames hold things together but
    /// can't serve as pipes. Never walk upward or tunnel through another deck.
    static List<BlockPos> reachable(VoxelPlant.Snapshot s,BlockPos from,boolean lower){
        var visited=new HashSet<BlockPos>();var q=new ArrayDeque<BlockPos>();var found=new TreeSet<BlockPos>();
        visited.add(from);q.add(from);
        while(!q.isEmpty()){
            var p=q.removeFirst();
            for(var d:FLOW){var n=p.relative(d);if(!visited.add(n))continue;var part=s.parts().get(n);
                if(part==null)continue;
                if(bed(part)){if(!lower||n.getY()<from.getY())found.add(n);}
                else if(part.role().equals(CHANNEL))q.addLast(n);
            }
        }
        // A bank only shares the head, never its dose: work() reserves another
        // full stream for each parallel lane. Cross-facing beds have an end wall.
        var fronts=new ArrayDeque<BlockPos>(found);
        while(!fronts.isEmpty()){
            var p=fronts.removeFirst();var origin=s.parts().get(p);
            if(!origin.role().equals(SCREEN))continue;
            var f=origin.state().getValue(Deck.FACING);
            for(var dir:List.of(f.getCounterClockWise(),f.getClockWise())){
                var n=p.relative(dir);var part=s.parts().get(n);
                if(part!=null&&part.role().equals(SCREEN)&&Screen.joins(part.state(),f)&&found.add(n))fronts.addLast(n);
            }
        }
        return List.copyOf(found);
    }
    /// The stream exits only the final wet deck of a paid pass. A branch may
    /// fall or run level, not climb another deck or go through a support post.
    /// Snapshot coordinates are cheap to reuse; the still itself is checked
    /// live each time, so replacing a gallery cannot conjure recovered water.
    static List<BlockPos> tailrace(VoxelPlant.Snapshot s,BlockPos bed){
        var seen=new HashSet<BlockPos>();var queue=new ArrayDeque<BlockPos>();var drains=new TreeSet<BlockPos>();
        seen.add(bed);queue.add(bed);
        while(!queue.isEmpty()){
            var p=queue.removeFirst();boolean lower=p.getY()<bed.getY();
            for(var d:FLOW){var next=p.relative(d);var part=s.parts().get(next);
                if(part==null){if(lower)drains.add(next);continue;}
                if(part.role().equals(CHANNEL)&&seen.add(next))queue.addLast(next);
            }
        }
        return List.copyOf(drains);
    }
    record Circuit(VoxelPlant.Snapshot shape,List<BlockPos> first,Map<BlockPos,List<BlockPos>> below,Set<BlockPos> running,Map<BlockPos,List<BlockPos>> outlets){}
    static Circuit map(VoxelPlant.Snapshot s){
        var graph=new HashMap<BlockPos,List<BlockPos>>();
        for(var part:s.parts().values())if(bed(part)){graph.put(part.pos(),reachable(s,part.pos(),true));}
        return new Circuit(s,reachable(s,s.core(),false),Map.copyOf(graph),new HashSet<>(),new HashMap<>());
    }
    @Override protected boolean accepts(VoxelPlant.Snapshot s){return s.core()!=null&&!reachable(s,s.core(),false).isEmpty();}
    @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return accepts(s)?null:Component.translatable("status.veilmatics.gravity_wash.no_head");}
    @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){if(s.formed())l.scheduleTick(p,this,1);}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState b){
        var s=VoxelPlant.read(l,p);if(!s.formed())return s.message();
        var u=ProcessBuffer.get(l,p,false);return Component.translatable("status.veilmatics.gravity_wash.head",s.count(SCREEN),s.count(MAGNET),u==null?0:u.waterMb());
    }
    private record Cut(Item feed,int quantity,Item main,int amount,Item tail,int residue,int work,int pulse,int water){}
    static int feedLimit(BlockState s,Item item){var c=cut(s.getBlock() instanceof Deck d&&d.role().equals(MAGNET),item);return c==null?0:c.quantity();}
    private static @Nullable Cut cut(boolean magnet,Item item){
        if(magnet)return item!=Items.SAND?null:new Cut(item,MagneticSeparatorBlock.GRAINS,Items.REDSTONE,1,Items.CALCITE,1,
                MagneticSeparatorBlock.WORK_J,MagneticSeparatorBlock.WORK_J/(MagneticSeparatorBlock.CYCLE/PowerWindow.TICKS),MagneticSeparatorBlock.WASH_MB);
        boolean iron=RiffleBlock.ferrous(item);
        if(!iron&&!RiffleBlock.cuprous(item))return null;
        boolean crushed=item!=Items.RAW_IRON&&item!=Items.RAW_COPPER;
        return new Cut(item,1,iron?Items.IRON_NUGGET:Items.COPPER_NUGGET,RiffleBlock.yieldOf(true,crushed),iron?Items.COPPER_NUGGET:Items.IRON_NUGGET,
                RiffleBlock.yieldOf(false,crushed),RiffleBlock.WORK_J,RiffleBlock.WORK_J/(RiffleBlock.CYCLE/PowerWindow.TICKS),RiffleBlock.WASH_MB);
    }
    private record Step(BlockPos p,ProcessBuffer bed,Cut cut){}
    private record Trial(Step step,ElectricWorkshopBlock.Batch changes){}
    private record Stream(List<Step> steps,int water){}
    private static @Nullable Container box(ServerLevel l,BlockPos p){return ComparatorOutput.canNotify(l,p)?MechanicalPressBlock.inventory(l,p):null;}
    private static @Nullable Trial plan(ServerLevel l,VoxelPlant.Part part,ElectricWorkshopBlock.Batch old,@Nullable Item required){
        var p=part.pos();var b=ProcessBuffer.get(l,p,false);if(b==null||SignalLanes.held(l,p))return null;
        var face=part.state().getValue(Deck.FACING);if(!part.exposed(face))return null;
        var drop=p.relative(face);var out=box(l,drop);
        var seen=new HashSet<Item>();
        record Feed(BlockPos at, Container box){}
        var bins=new ArrayList<Feed>();
        if(b.hatch!=null){var staged=b.hatch.tray(MachinePorts.Role.FEED);if(!staged.isEmpty())bins.add(new Feed(p,staged));}
        for(var d:Direction.values()){
            if(d==face||!part.exposed(d))continue;var at=p.relative(d);var in=box(l,at);if(in!=null)bins.add(new Feed(at,in));
        }
        for(var bin:bins){var at=bin.at();var in=bin.box();
            seen.clear();
            for(int i=0;i<in.getContainerSize();i++){
                var stack=in.getItem(i);if(stack.isEmpty()||required!=null&&!stack.is(required)||!seen.add(stack.getItem()))continue;
                var c=cut(part.role().equals(MAGNET),stack.getItem());if(c==null)continue;
                var tx=new ElectricWorkshopBlock.Batch(l,new ArrayList<>(old.changes()));
                if(tx.sharedReserve(in,at,c.feed(),-c.quantity())&&WashLanding.reserve(l,part,b,out,tx,c.main(),c.amount(),c.tail(),c.residue()))return new Trial(new Step(p,b,c),tx);
            }
        }
        return null;
    }
    public static int streamVolume(int head,int passes){return head+(passes-1)*RINSE_MB;}
    private static <T> List<T> rotate(List<T> l,long t){if(l.size()<2)return l;var r=new ArrayList<>(l);Collections.rotate(r,-Math.floorMod(t,l.size()));return r;}
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource rand){
        super.tick(s,l,p,rand);var shape=VoxelPlant.read(l,p);
        if(!shape.formed()||!p.equals(shape.core()))return;
        l.scheduleTick(p,this,PowerWindow.TICKS);
        var core=ProcessBuffer.get(l,p,false);if(core==null)return;
        var graph=CACHE.get(core);if(graph==null||graph.shape()!=shape){
            graph=map(shape);CACHE.put(core,graph);
            // A loaded chunk may still contain a saved running state. Take one
            // snapshot now; idle structures then never rewrite or poll every deck.
            for(var deck:graph.below().keySet())if(l.getBlockState(deck).getValue(Deck.MOVING))graph.running().add(deck);
        }
        var active=new HashSet<BlockPos>();if(!SignalLanes.held(l,p))work(l,p,core,graph,active);
        for(var old:graph.running())if(!active.contains(old))mark(l,old,false);
        for(var live:active)if(!graph.running().contains(live))mark(l,live,true);
        graph.running().clear();graph.running().addAll(active);
    }
    private static void work(ServerLevel l,BlockPos p,ProcessBuffer core,Circuit graph,Set<BlockPos> active){
        var shape=graph.shape();long seq=l.getGameTime()/PowerWindow.TICKS;
        int remaining=core.waterMb(),ask=0;var streams=new ArrayList<Stream>();var used=new HashSet<BlockPos>();
        var ledger=new ElectricWorkshopBlock.Batch(l);
        for(var root:rotate(graph.first(),seq)){
            if(used.contains(root))continue;
            var first=plan(l,shape.parts().get(root),ledger,null);
            if(first==null||first.step().cut().water()>remaining)continue;
            var steps=new ArrayList<Step>();steps.add(first.step());used.add(root);ledger=first.changes();
            int head=first.step().cut().water();var here=root;
            while(steps.size()<REUSE){
                Trial next=null;
                for(var candidate:rotate(graph.below().getOrDefault(here,List.of()),seq)){
                    if(used.contains(candidate))continue;
                    var trial=plan(l,shape.parts().get(candidate),ledger,null);
                    if(trial!=null&&streamVolume(Math.max(head,trial.step().cut().water()),steps.size()+1)<=remaining){next=trial;break;}
                }
                if(next==null)break;var step=next.step();steps.add(step);used.add(step.p());ledger=next.changes();head=Math.max(head,step.cut().water());here=step.p();
            }
            int dose=streamVolume(head,steps.size());remaining-=dose;streams.add(new Stream(List.copyOf(steps),dose));
            for(var a:steps)ask+=Math.min(a.cut().pulse(),Math.max(0,a.cut().work()-a.bed().joules()));
        }
        if(streams.isEmpty())return;
        int credit=core.joules();if(ask>credit)core.store(credit+PowerCableBlock.transfer(l,p,null,ask-credit,ask,true));
        if(core.isRemoved()||VoxelPlant.read(l,p)!=shape||SignalLanes.held(l,p))return;
        for(var run:streams){
            boolean ready=true;for(var a:run.steps()){
                if(a.bed().isRemoved())return;
                int due=Math.max(0,a.cut().work()-a.bed().joules());int draw=Math.min(core.joules(),Math.min(due,a.cut().pulse()));
                if(draw>0){core.store(core.joules()-draw);a.bed().store(a.bed().joules()+draw);active.add(a.p());}
                if(a.bed().joules()<a.cut().work())ready=false;
            }
            if(!ready)continue;
            var fresh=new ElectricWorkshopBlock.Batch(l);
            for(var a:run.steps()){var check=plan(l,shape.parts().get(a.p()),fresh,a.cut().feed());if(check==null){ready=false;break;}fresh=check.changes();}
            if(!ready||core.isRemoved()||VoxelPlant.read(l,p)!=shape||SignalLanes.held(l,p))continue;
            try(var coolant=ProcessBuffer.reserveWater(l,p,run.water())){
                if(coolant==null)continue;
                for(var a:run.steps()){a.bed().store(a.bed().joules()-a.cut().work());active.add(a.p());}
                fresh.release();coolant.commit();
            }
            var last=run.steps().getLast().p();
            RefluxStillBlock.captureAt(l,run.water(),graph.outlets().computeIfAbsent(last,at->tailrace(shape,at)));
            for(var a:run.steps())WorkshopMeter.observe(core,l.getGameTime(),a.cut().main(),a.cut().amount(),true);
        }
    }
}
