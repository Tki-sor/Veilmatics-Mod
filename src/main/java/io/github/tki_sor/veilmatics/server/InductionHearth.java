package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.HotBlast;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/// The furnace is the occupied volume of a player's structure, not a template
/// bounding box. Only a physically adjacent vessel and field winding share a melt.
public final class InductionHearth extends VoxelPlantBlock implements ProcessBuffer.Host, PowerInlet {
    static final String FAMILY="foundry", CORE="hearth", POT="crucible", WINDING="inductor", FEED="feed", TAP="tap";
    static final int WINDOW=PowerWindow.TICKS;
    private static final Map<ProcessBuffer,Layout> CACHE=new WeakHashMap<>();
    public InductionHearth(BlockBehaviour.Properties p) {super(p,FAMILY,CORE,true);}
    @Override public int tankCapacity(){return 8000;}
    @Override public boolean acceptsPower(BlockState s,Direction d){return true;}

    public static final class Winding extends VoxelPlantBlock implements ProcessBuffer.Host {
        @Override public int tankCapacity(){return 0;}
        public Winding(BlockBehaviour.Properties p){super(p,FAMILY,WINDING,false);}
    }
    /// A render receipt identifies only the real neighbouring bath and its metal.
    /// No client flood-fill and no list of all modules travels over the network.
    private static int receipt(Cell c,Heat heat){
        var d=Direction.getNearest(c.pot().getX()-c.coil().getX(),c.pot().getY()-c.coil().getY(),c.pot().getZ()-c.coil().getZ(),Direction.UP);
        return heat.bill().material()|((d.get3DDataValue()+1)<<20);
    }
    public static Direction coupledBath(int receipt) {
        int n=receipt>>>20;
        return n>0 && n<=6 ? Direction.from3DDataValue(n-1) : null;
    }
    public static final class Mouth extends VoxelPlantBlock implements ProcessBuffer.Host {
        private static final int DRAIN_INTERVAL = 4;
        public static final IntegerProperty METAL=IntegerProperty.create("metal",0,3);
        private static final int ALL=7;
        static int mask(BlockState state){if(!state.hasProperty(METAL))return 0;int m=state.getValue(METAL);return m==0?ALL:1<<(m-1);}
        private static int sample(Item i){
            if(i==Items.IRON_INGOT || RiffleBlock.ferrous(i))return 1;
            if(i==Items.COPPER_INGOT || RiffleBlock.cuprous(i))return 2;
            if(i==ContentRegistry.STEEL_PLATE.get() || i==ContentRegistry.IRON_PLATE.get())return 3;
            return 0;
        }
        private static int grade(Item i){
            if(i==Items.COAL || i==Items.CHARCOAL)return 4;
            int m=sample(i);return m==0?0:1<<(m-1);
        }
        static boolean allows(int modes,Item i){return (grade(i)&modes)!=0;}
        private static Component label(BlockState s){
            return switch(s.getValue(METAL)){
                case 1 -> Items.IRON_INGOT.getDefaultInstance().getHoverName();
                case 2 -> Items.COPPER_INGOT.getDefaultInstance().getHoverName();
                case 3 -> ContentRegistry.STEEL_PLATE.get().getDefaultInstance().getHoverName();
                default -> Component.translatable("status.veilmatics.foundry_mouth.any");
            };
        }
        private final boolean inlet;
        public Mouth(BlockBehaviour.Properties p,boolean inlet) {
            super(p,FAMILY,inlet?FEED:TAP,false);
            this.inlet=inlet;
            registerDefaultState(defaultBlockState().setValue(METAL,0));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
            super.createBlockStateDefinition(b);b.add(METAL);
        }
        // A routing label changes no occupied cell, mechanical coupling or shell.
        @Override protected boolean shapeChanged(BlockState old,BlockState next){return false;}
        @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level world,BlockPos pos,
                Player player,InteractionHand hand,BlockHitResult hit){
            int m=sample(stack.getItem());
            if(m==0 || player.isShiftKeyDown())return super.useItemOn(stack,state,world,pos,player,hand,hit);
            if(world instanceof ServerLevel level && player instanceof ServerPlayer actor && MachinePorts.permitted(actor,level,pos)){
                var next=state.setValue(METAL,state.getValue(METAL)==m?0:m);
                level.setBlock(pos,next,Block.UPDATE_CLIENTS);
                actor.sendOverlayMessage(Component.translatable(inlet?"status.veilmatics.foundry_mouth.feed":"status.veilmatics.foundry_mouth.tap",label(next)));
            }
            return InteractionResult.SUCCESS;
        }
        @Override public int tankCapacity(){return 0;}

        static VoxelPlant.Part exposed(ServerLevel level,BlockPos pos,Direction face,boolean inlet){
            if(!TransportBlockEntity.available(level,pos)||!(level.getBlockState(pos).getBlock() instanceof Mouth mouth)
                    ||mouth.inlet!=inlet)return null;
            var s=VoxelPlant.read(level,pos);
            var part=s.formed()?s.parts().get(pos):null;
            return part!=null&&part.exposed(face)?part:null;
        }

        WorkshopHatch.Admission admit(ServerLevel level,ProcessBuffer owner,Direction face,ItemStack stock,boolean commit){
            if(!inlet || exposed(level,owner.getBlockPos(),face,true)==null)return WorkshopHatch.Admission.WRONG_FACE;
            if(!allows(mask(owner.getBlockState()),stock.getItem()))return WorkshopHatch.Admission.WRONG_RECIPE;
            if(stock.is(Items.COAL)||stock.is(Items.CHARCOAL))
                return WorkshopHatch.collect(owner,Role.FUEL,stock,1,commit);
            var recipe=heat(stock.getItem());
            return recipe==null?WorkshopHatch.Admission.WRONG_RECIPE
                    :WorkshopHatch.collect(owner,Role.FEED,stock,recipe.bill().size(),commit);
        }

        @Override protected void plantChanged(ServerLevel level,BlockPos p,VoxelPlant.Snapshot shape){
            if(!inlet&&shape.formed()&&product(level,p)!=null)level.scheduleTick(p,this,1);
        }

        private static WorkshopHatch.Tray product(ServerLevel level,BlockPos p){
            var buffer=ProcessBuffer.get(level,p,false);
            return buffer==null||buffer.hatch==null?null:buffer.hatch.tray(Role.PRODUCT);
        }

        @Override protected void tick(BlockState state,ServerLevel level,BlockPos p,RandomSource src){
            super.tick(state,level,p,src);
            if(inlet||!level.getBlockState(p).is(this))return;
            var tray=product(level,p);
            if(tray==null||tray.isEmpty())return;
            var shape=VoxelPlant.read(level,p);
            var cell=shape.formed()?shape.parts().get(p):null;
            if(cell==null) return; // Resume on re-formation, never leak through an internal face.
            if(!SignalLanes.held(level,p)){
                var holder=ProcessBuffer.get(level,p,false);
                int pinned=holder==null?0:(int)holder.casting;
                if(pinned>=1&&pinned<=6){
                    var d=Direction.from3DDataValue(pinned-1);
                    var gate=cell.exposed(d)?FoundryCastingGate.at(level,p,d,null):null;
                    if(gate!=null)gate.deliverOne(level,tray);
                    if(!tray.isEmpty())level.scheduleTick(p,this,DRAIN_INTERVAL);
                    return;
                }
                var one=tray.getItem(0).copyWithCount(1);
                for(var d:Direction.values()){
                    if(!cell.exposed(d))continue;
                    var target=p.relative(d);
                    if(TransportBlockEntity.present(level,target) instanceof TransportBlockEntity line
                            && line.receiveMelt(level,p,d,one,false)){
                        var sent=tray.removeItem(0,1);
                        if(!line.receiveMelt(level,p,d,sent,true))
                            tray.setItem(0,one.copyWithCount(tray.getItem(0).getCount()+1));
                        break;
                    }
                }
            }
            if(!tray.isEmpty()&&level.getBlockState(p).is(this))level.scheduleTick(p,this,DRAIN_INTERVAL);
        }

        @Override protected InteractionResult useWithoutItem(BlockState state,Level world,BlockPos pos,
                                                                Player player,BlockHitResult hit){
            if(player.isShiftKeyDown()&&MachineHints.handsEmpty(player)){
                if(world instanceof ServerLevel level&&player instanceof ServerPlayer actor
                        && MachinePorts.permitted(actor,level,pos)){
                    var buffer=ProcessBuffer.get(level,pos,false);
                    if(buffer!=null&&buffer.hatch!=null)buffer.hatch.collect(player);
                }
                return InteractionResult.SUCCESS;
            }
            return super.useWithoutItem(state,world,pos,player,hit);
        }

        @Override public Component readStatus(ServerLevel level,BlockPos pos,BlockState state){
            var shape=VoxelPlant.read(level,pos);
            if(!shape.formed())return shape.message();
            var buffer=ProcessBuffer.get(level,pos,false);
            var h=buffer==null?null:buffer.hatch;
            var mode=Component.translatable(inlet?"status.veilmatics.foundry_mouth.feed":"status.veilmatics.foundry_mouth.tap",label(state));
            if(inlet)return mode.append(" ").append(Component.translatable("status.veilmatics.charge_hatch.staged",
                    h==null?0:h.tray(Role.FEED).getItem(0).getCount(),h==null?0:h.tray(Role.FUEL).getItem(0).getCount()));
            return mode.append(" ").append(Component.translatable("status.veilmatics.casting_tap.staged",h==null?0:h.tray(Role.PRODUCT).getItem(0).getCount()));
        }
    }

    record Cell(BlockPos pot,BlockPos coil,BlockPos burner){}
    record Layout(VoxelPlant.Snapshot shape,List<Cell> cells,List<BlockPos> intakes,List<BlockPos> outlets,
                  List<BlockPos> feeds,List<BlockPos> taps){}
    private record Job(Cell cell,Heat heat){}
    private record Stock(BlockPos pos,Container box,int mask){}
    private record Outlet(BlockPos pos,Container box,List<Direction> ribbons,FoundryLaunder hot,FoundryCastingGate cold,int mask){
        Outlet(BlockPos pos,Container box,List<Direction> ribbons,int mask){this(pos,box,ribbons,null,null,mask);}
    }
    private record Heat(Item input,Item output,HotBlast.Load bill){}
    private record Dispatch(ElectricWorkshopBlock.Batch batch,Heat heat,Outlet destination,FoundryRegenerator.Charge fire){}

    private enum Fit { READY, NEED_VESSEL, NEED_WINDING, NEED_TOUCH, NEED_FEED, COVERED_FEED, NEED_TAP, COVERED_TAP }
    private static Fit inspectShape(VoxelPlant.Snapshot s) {
        boolean vessel=false,winding=false,hot=false,feed=false,tap=false,feedOutside=false,tapOutside=false;
        for(var part:s.parts().values()) switch(part.role()){
            case POT -> {
                vessel=true;
                if(!hot) for(var d:Direction.values()){
                    var c=s.parts().get(part.pos().relative(d));
                    if(c!=null&&c.role().equals(WINDING)){hot=true;break;}
                }
            }
            case WINDING -> winding=true;
            case FEED -> {feed=true;feedOutside|=part.exposedMask()!=0;}
            case TAP -> {tap=true;tapOutside|=part.exposedMask()!=0;}
        }
        return !vessel?Fit.NEED_VESSEL:!winding?Fit.NEED_WINDING:!hot?Fit.NEED_TOUCH:
                !feed?Fit.NEED_FEED:!feedOutside?Fit.COVERED_FEED:!tap?Fit.NEED_TAP:!tapOutside?Fit.COVERED_TAP:Fit.READY;
    }
    @Override protected boolean accepts(VoxelPlant.Snapshot s){ return inspectShape(s)==Fit.READY; }
    @Override protected Component layoutHint(VoxelPlant.Snapshot s){
        var reason=inspectShape(s);
        return reason==Fit.READY?null:Component.translatable("status.veilmatics.induction_hearth."+reason.name().toLowerCase(Locale.ROOT));
    }

    /// Find a maximum matching, not the nearest free winding. A bend can have a
    /// vessel with two possible coils beside a vessel with only one. Both must
    /// work if there is a valid coupling. Iterative to avoid deep recursion.
    static Layout layout(VoxelPlant.Snapshot s) {
        var pots=new TreeSet<BlockPos>(); var coils=new HashSet<BlockPos>();var stoves=new HashSet<BlockPos>();
        var inputs=new TreeSet<BlockPos>();var outputs=new TreeSet<BlockPos>();
        var feeds=new TreeSet<BlockPos>();var taps=new TreeSet<BlockPos>();
        for(var p:s.parts().values()) switch(p.role()){
            case POT -> pots.add(p.pos());
            case WINDING -> coils.add(p.pos());
            case FoundryRegenerator.ROLE -> stoves.add(p.pos());
            case FEED,TAP -> {
                boolean inlet=p.role().equals(FEED);
                for(var d:Direction.values())if(p.exposed(d)){
                    (inlet?inputs:outputs).add(p.pos().relative(d));
                    (inlet?feeds:taps).add(p.pos());
                }
            }
        }
        var pair=match(pots,coils);
        var heaters=stoves.isEmpty()?Map.<BlockPos,BlockPos>of():match(new TreeSet<>(pair.keySet()),stoves);
        var cells=new ArrayList<Cell>(pair.size());
        for(var p:pots){var c=pair.get(p);if(c!=null)cells.add(new Cell(p,c,heaters.get(p)));}
        return new Layout(s,List.copyOf(cells),List.copyOf(inputs),List.copyOf(outputs),List.copyOf(feeds),List.copyOf(taps));
    }

    /// A stove services only one physically adjacent, already wound bath.
    /// Re-use the same matching for both attachments so elbows and folds work.
    private static Map<BlockPos,BlockPos> match(Set<BlockPos> work,Set<BlockPos> available){
        var owner=new HashMap<BlockPos,BlockPos>();
        var pair=new HashMap<BlockPos,BlockPos>();
        for(var start:work){
            var prior=new HashMap<BlockPos,BlockPos>();
            var seenPots=new HashSet<BlockPos>();
            var q=new ArrayDeque<BlockPos>(); q.add(start); seenPots.add(start);
            BlockPos free=null;
            while(!q.isEmpty()&&free==null){
                var p=q.remove();
                for(var d:Direction.values()){
                    var c=p.relative(d); if(!available.contains(c)||prior.putIfAbsent(c,p)!=null)continue;
                    var taken=owner.get(c);
                    if(taken==null){free=c;break;}
                    if(seenPots.add(taken))q.add(taken);
                }
            }
            while(free!=null){
                var p=prior.get(free);owner.put(free,p);free=pair.put(p,free);
            }
        }
        return pair;
    }

    @Override protected void plantChanged(ServerLevel level,BlockPos p,VoxelPlant.Snapshot shape) {
        var buf=ProcessBuffer.get(level,p,false); if(buf!=null)CACHE.remove(buf);
        if(shape.formed())level.scheduleTick(p,this,1);
    }

    @Override protected void tick(BlockState state,ServerLevel level,BlockPos p,RandomSource source) {
        super.tick(state,level,p,source);
        var s=VoxelPlant.read(level,p);
        if(!s.formed() || !p.equals(s.core()))return;
        var core=ProcessBuffer.get(level,p,true);
        if(core==null)return;
        var plan=CACHE.get(core);
        if(plan==null||plan.shape()!=s){plan=layout(s);CACHE.put(core,plan);}
        if(!SignalLanes.held(level,p) && !plan.cells().isEmpty()){
            var in=inputs(level,plan);var out=outputs(level,plan);
            if(!in.isEmpty() && !out.isEmpty()){
                // Do not let two coils prepay the same one batch of ore, carbon,
                // coolant or remaining output space. This is planning, not a debit.
                var queue=new ArrayList<>(plan.cells());
                Collections.rotate(queue,-Math.floorMod(level.getGameTime()/WINDOW,queue.size()));
                var paid=new HashMap<BlockPos,Integer>();
                for(var cell:queue){
                    if(TransportBlockEntity.present(level,cell.coil()) instanceof EnergyBuffer bank)
                        paid.put(cell.coil(),bank.joules());
                }
                queue.sort(Comparator.comparingInt((Cell c)->paid.getOrDefault(c.coil(),0)).reversed());
                var shadow=new ElectricWorkshopBlock.Batch(level);
                var jobs=new ArrayList<Job>();
                int water=core.waterMb();
                for(var cell:queue){
                    if(!paid.containsKey(cell.coil()))continue;
                    var staged=reserve(level,plan,cell,in,out,shadow,water,null);
                    if(staged==null)break;
                    jobs.add(new Job(cell,staged.heat()));
                    shadow=staged.batch();water-=staged.heat().bill().waterMb();
                }
                // A single power inlet is one network consumer. Request its
                // real combined workload once: requesting each coil separately
                // against the same socket's per-window ceiling starves a tier.
                int draw=0,rating=0;
                for(var job:jobs){
                    var bill=job.heat().bill();
                    int need=Math.max(0,bill.workJ()-paid.get(job.cell().coil()));
                    rating+=bill.pulseJ();draw+=Math.min(need,bill.pulseJ());
                }
                int credit=core.joules();
                if(draw>credit){
                    int received=PowerCableBlock.transfer(level,p,null,draw-credit,rating,true);
                    if(core.isRemoved())return;
                    core.store(credit+received);
                }
                for(var job:jobs){
                    if(!run(level,p,core,plan,job.cell(),job.heat()))break;
                }
            }
        }
        if(level.getBlockState(p).is(this))level.scheduleTick(p,this,WINDOW);
    }

    /// Four shares is the existing bulk hot-blast lot, not four new items or
    /// a multiplier applied to every block inside an enclosing cuboid.
    private static Heat heat(Item i){
        int metal;
        Item result;
        if(i==ContentRegistry.IRON_PLATE.get()){metal=HotBlast.STEEL;result=ContentRegistry.STEEL_PLATE.get();}
        else if(RiffleBlock.ferrous(i)||RiffleBlock.cuprous(i)){
            boolean copper=RiffleBlock.cuprous(i);
            result=copper?Items.COPPER_INGOT:Items.IRON_INGOT;
            metal=copper?HotBlast.COPPER:HotBlast.IRON;
            if(i!=Items.RAW_IRON&&i!=Items.RAW_COPPER)metal|=HotBlast.CRUSHED;
        }else return null;
        return new Heat(i,result,HotBlast.inductionHeat(metal));
    }
    /// An exterior bin can touch multiple hatches. Union only the live,
    /// unpaused openings, then reserve its inventory once across heats.
    private static List<Stock> stocks(ServerLevel level,Layout plan,List<BlockPos> mouths){
        var masks=new TreeMap<BlockPos,Integer>();
        for(var p:mouths){
            if(SignalLanes.held(level,p))continue;
            var state=level.getBlockState(p);
            if(!(state.getBlock() instanceof Mouth))continue;
            int mask=Mouth.mask(state);var part=plan.shape().parts().get(p);
            for(var d:Direction.values())if(part.exposed(d))masks.merge(p.relative(d),mask,(a,b)->a|b);
        }
        var r=new ArrayList<Stock>();
        for(var e:masks.entrySet()){
            var p=e.getKey();if(!PowerCableBlock.activePosition(level,p))continue;
            var c=MechanicalPressBlock.inventory(level,p);
            if(c!=null)r.add(new Stock(p,c,e.getValue()));
        }
        return r;
    }

    private static List<Stock> inputs(ServerLevel level,Layout plan){
        // Empty hatches don't become inventories just because a furnace polls.
        var in=new ArrayList<Stock>();
        for(var p:plan.feeds()){
            if(SignalLanes.held(level,p))continue;
            var b=ProcessBuffer.get(level,p,false);
            if(b==null || b.hatch==null)continue;
            for(var role:List.of(Role.FEED,Role.FUEL)){
                var tray=b.hatch.tray(role);
                if(!tray.isEmpty())in.add(new Stock(p,tray,Mouth.mask(b.getBlockState())));
            }
        }
        in.addAll(stocks(level,plan,plan.feeds()));
        return in;
    }

    private static List<Outlet> outputs(ServerLevel level,Layout plan){
        var out=new ArrayList<Outlet>();
        // The player can pour directly while the metal is hot. A second exposed
        // hatch or a crate remains a real fallback if the casting basin fills.
        for(var p:plan.taps()){
            if(SignalLanes.held(level,p))continue;
            int mask=Mouth.mask(level.getBlockState(p));var wall=plan.shape().parts().get(p);
            for(var side:Direction.Plane.HORIZONTAL)if(wall.exposed(side)){
                var hot=FoundryLaunder.connect(level,p,side);
                if(hot!=null)out.add(new Outlet(hot.receiver().getBlockPos(),hot.tray(),List.of(),hot,null,mask));
                var gate=FoundryCastingGate.at(level,p,side,hot);
                if(gate!=null){
                    var bin=MechanicalPressBlock.inventory(level,gate.output());
                    if(bin!=null)out.add(new Outlet(gate.output(),bin,List.of(),null,gate,mask));
                    else if(TransportBlockEntity.present(level,gate.output()) instanceof TransportBlockEntity){
                        var buffer=ProcessBuffer.get(level,p,false);
                        if(buffer!=null)out.add(new Outlet(p,buffer.workshop().tray(Role.PRODUCT),List.of(side),null,gate,mask));
                    }
                }
            }
        }
        for(var store:stocks(level,plan,plan.taps()))out.add(new Outlet(store.pos(),store.box(),List.of(),store.mask()));
        for(var p:plan.taps()){
            if(SignalLanes.held(level,p))continue;
            var part=plan.shape().parts().get(p);
            var ribbons=new ArrayList<Direction>();
            for(var d:Direction.values()){
                if(d!=Direction.UP && part.exposed(d)
                        && TransportBlockEntity.present(level,p.relative(d)) instanceof TransportBlockEntity)ribbons.add(d);
            }
            if(!ribbons.isEmpty()){
                var b=ProcessBuffer.get(level,p,true);
                if(b!=null)out.add(new Outlet(p,b.workshop().tray(Role.PRODUCT),ribbons,Mouth.mask(b.getBlockState())));
            }
        }
        return out;
    }

    private static boolean ready(ServerLevel level,Outlet dest,Item output,ElectricWorkshopBlock.Batch staged){
        if(dest.ribbons().isEmpty())return true; // Ordinary crates keep their former behavior.
        if(!dest.box().isEmpty() || staged.changes().stream().anyMatch(c->c.box()==dest.box()))return false;
        if(dest.cold()!=null)return dest.cold().beltOpen(level,output);
        var one=output.getDefaultInstance();
        for(var d:dest.ribbons()){
            if(TransportBlockEntity.present(level,dest.pos().relative(d)) instanceof TransportBlockEntity line
                    && line.receiveMelt(level,dest.pos(),d,one,false))return true;
        }
        return false;
    }

    private static Dispatch reserve(ServerLevel level,Layout layout,Cell cell,List<Stock> in,List<Outlet> out,
                                    ElectricWorkshopBlock.Batch staged,int water,Heat wanted) {
        // A shared chest may be seen through more than one mouth; sharedReserve
        // canonicalises the two halves of double chests and previous slot edits.
        var tried=new HashSet<Item>();
        for(var src:in) for(int j=0;j<src.box().getContainerSize();j++){
            var stack=src.box().getItem(j); if(stack.isEmpty() || !Mouth.allows(src.mask(),stack.getItem()) || !tried.add(stack.getItem()))continue;
            var heat=heat(stack.getItem());
            if(heat==null || heat.bill().waterMb()>water || wanted!=null && heat.input()!=wanted.input())continue;
            for(var dest:out){
                if(!Mouth.allows(dest.mask(),heat.output()) || !ready(level,dest,heat.output(),staged) || dest.cold()!=null
                        && !dest.cold().divert(level,heat.output(),heat.bill().output(),staged) || dest.hot()!=null
                        && !dest.hot().accepts(level,heat.output(),heat.bill().output(),staged))continue;
                var batch=new ElectricWorkshopBlock.Batch(level,new ArrayList<>(staged.changes()));
                if(!acquire(batch,in,heat.input(),heat.bill().size()))continue;
                int coal=heat.bill().coal(0);
                if(coal>0 && !acquireFuel(batch,in,coal))continue;
                if(!batch.sharedReserve(dest.box(),dest.pos(),heat.output(),heat.bill().output()))continue;
                var fire=FoundryRegenerator.reserve(level,layout.shape(),cell.burner(),heat.bill(),batch);
                var effective=fire==null?heat:new Heat(heat.input(),heat.output(),fire.effective(heat.bill()));
                if(wanted==null||effective.equals(wanted))return new Dispatch(batch,effective,dest,fire);
            }
        }
        return null;
    }

    private static boolean acquire(ElectricWorkshopBlock.Batch b,List<Stock> in,Item i,int need){
        for(var src:in){
            if(!Mouth.allows(src.mask(),i))continue;
            for(int n=need;n>0;n--){
                // sharedReserve may stage a partial move before returning false.
                // Try on a copy; leave the parent transaction unchanged on failure.
                var trial=new ElectricWorkshopBlock.Batch(b.level(),new ArrayList<>(b.changes()));
                if(!trial.sharedReserve(src.box(),src.pos(),i,-n))continue;
                b.changes().clear();b.changes().addAll(trial.changes());need-=n;break;
            }
            if(need==0)return true;
        }
        return false;
    }
    private static boolean acquireFuel(ElectricWorkshopBlock.Batch b,List<Stock> in,int n){
        // This heat uses one physical carbon charge. Never substitute energy
        // for the carbon in the actual steel recipe.
        for(var fuel:List.of(Items.COAL,Items.CHARCOAL)){
            var trial=new ElectricWorkshopBlock.Batch(b.level(),new ArrayList<>(b.changes()));
            if(!acquire(trial,in,fuel,n))continue;
            b.changes().clear();b.changes().addAll(trial.changes());return true;
        }
        return false;
    }

    private static boolean run(ServerLevel level,BlockPos pivot,ProcessBuffer core,Layout plan,Cell c,Heat heat){
        if(!(TransportBlockEntity.present(level,c.coil()) instanceof EnergyBuffer winding) ||
                !(winding.getBlockState().getBlock() instanceof Winding) || winding.isRemoved())return false;
        var bill=heat.bill(); int held=winding.joules();
        if(held<bill.workJ()){
            int draw=Math.min(core.joules(),Math.min(bill.workJ()-held,bill.pulseJ()));
            if(draw<=0)return true;
            if(winding.isRemoved()||core.isRemoved())return false;
            core.store(core.joules()-draw);
            winding.store(held+draw);
            ProcessBuffer.signal(level,c.coil(),ProcessBuffer.RUNNING,receipt(c,heat),false);
            WorkshopMeter.observe(core,level.getGameTime(),heat.output(),0,true);
            if(winding.joules()<bill.workJ())return true;
        }
        // A relay, inventory update or chunk boundary can change while drawing
        // real energy. Re-resolve the structure and live external inventories
        // before spending the current or reserving a single gram of product.
        if(core.isRemoved() || winding.isRemoved() || SignalLanes.held(level,pivot))return false;
        var now=VoxelPlant.read(level,pivot);
        if(!now.formed()||!pivot.equals(now.core()) || now!=plan.shape() && !now.parts().equals(plan.shape().parts()))return false;
        var live=reserve(level,plan,c,inputs(level,plan),outputs(level,plan),new ElectricWorkshopBlock.Batch(level),core.waterMb(),heat);
        if(live==null)return true;
        try(var water=ProcessBuffer.reserveWater(level,pivot,bill.waterMb())){
            if(water==null)return true;
            if(live.fire()!=null&&!live.fire().ready(level))return true;
            winding.store(winding.joules()-bill.workJ());
            if(live.fire()!=null)live.fire().seal();
            live.batch().release();
            water.commit();
            if(live.fire()!=null)live.fire().display(level);
            var destination=live.destination();
            if(destination.hot()!=null)destination.hot().poured(level,heat.output(),bill.output());
            else if(destination.cold()!=null)destination.cold().poured(level,destination.box(),heat.output(),bill.output());
            else if(destination.box() instanceof WorkshopHatch.Tray && level.getBlockState(destination.pos()).getBlock() instanceof Mouth){
                var mouth=ProcessBuffer.get(level,destination.pos(),false);
                if(mouth!=null&&mouth.casting!=0){mouth.casting=0;mouth.setChanged();}
            }
            for(var tap:plan.taps()){
                var tray=Mouth.product(level,tap);
                if(tray!=null&&!tray.isEmpty()&&level.getBlockState(tap).getBlock() instanceof Mouth mouth)
                    level.scheduleTick(tap,mouth,1);
            }
        }
        FoundryTuyere.recover(level,core,now,bill.waterMb());
        if(!core.isRemoved()) WorkshopMeter.observe(core,level.getGameTime(),live.heat().output(),bill.output(),true);
        return !core.isRemoved() && !winding.isRemoved();
    }
    @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,
            Player who,InteractionHand hand,BlockHitResult hit){
        return ProcessBuffer.bucket(stack)?ProcessBuffer.interact(stack,state,level,pos,who,hand,hit.getDirection())
                :super.useItemOn(stack,state,level,pos,who,hand,hit);
    }
    @Override public Component readStatus(ServerLevel level,BlockPos pos,BlockState state){
        var s=VoxelPlant.read(level,pos);
        if(!s.formed()){
            if(s.phase()==VoxelPlant.Phase.INCOMPLETE){var hint=layoutHint(s);if(hint!=null)return hint;}
            return s.message();
        }
        var core=ProcessBuffer.get(level,pos,false);
        var plan=core==null?null:CACHE.get(core);
        if(plan==null||plan.shape()!=s){plan=layout(s);if(core!=null)CACHE.put(core,plan);}
        int working=0;
        for(var cell:plan.cells()){
            var coil=ProcessBuffer.get(level,cell.coil(),false);
            if(coil==null || coil.mode()!=ProcessBuffer.RUNNING)continue;
            var face=coupledBath(coil.recipe());
            if(face!=null&&cell.coil().relative(face).equals(cell.pot()))working++;
        }
        int total=plan.cells().size(),spares=s.count(POT)-total;
        var msg=working==0?Component.translatable("status.veilmatics.induction_hearth.pools",total,ProcessBuffer.water(level,pos)):
                Component.translatable("status.veilmatics.induction_hearth.firing",working,total,ProcessBuffer.water(level,pos));
        if(spares>0)msg.append(" ").append(Component.translatable("status.veilmatics.induction_hearth.unpaired",spares));
        return msg;
    }
}
