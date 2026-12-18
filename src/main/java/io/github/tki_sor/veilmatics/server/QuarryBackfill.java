package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.WireQuarry.*;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.neoforge.common.util.*;
import net.neoforged.neoforge.event.EventHooks;
import org.jspecify.annotations.Nullable;

/// Default reclamation uses only receipts from this machine's actual cuts.
/// A player may separately stake and sign a specific, physically accessible
/// strip of virgin ground; neither mode implies permission for a bounding box.
final class QuarryBackfill {
    static final int PRICE=400, CAPACITY=512;
    private static final int PROBES=12;
    private static final GameProfile WORKER=new GameProfile(UUID.fromString("7e6867fd-fa7e-4330-9bc9-11810c20c3f9"),"[Veil Backfill]");
    private static final Set<Item> STONE=Set.of(Items.COBBLESTONE,Items.COBBLED_DEEPSLATE,Items.GRAVEL,Items.DIRT,Items.COARSE_DIRT,
            Items.STONE,Items.DEEPSLATE,Items.ANDESITE,Items.DIORITE,Items.GRANITE,Items.TUFF,Items.CALCITE,Items.BASALT);
    private final LinkedHashMap<BlockPos,QuarryLedger.Cut> holes=new LinkedHashMap<>();
    private final ArrayDeque<BlockPos> signed=new ArrayDeque<>();
    private @Nullable BlockPos hopper,markA,markB;
    private @Nullable Item pavement;
    private VoxelPlant.@Nullable Snapshot postShape;
    private Map<BlockPos,QuarryGradePost.Bay> pairs=Map.of();
    private Map<BlockPos,QuarryGradePost.Bay> pairs(VoxelPlant.Snapshot g){if(postShape!=g){postShape=g;pairs=QuarryGradePost.markers(g);}return pairs;}
    private String note="fill_ready";
    boolean active(){return hopper!=null&&!signed.isEmpty();}
    int surveyed(){return holes.size();}
    boolean full(BlockPos at){return holes.size()>=CAPACITY&&!holes.containsKey(at);}
    void record(QuarryLedger.Cut c){if(!full(c.at()))holes.put(c.at(),c);}
    private VoxelPlant.@Nullable Snapshot cached;
    private boolean hasChute;
    boolean retaining(VoxelPlant.Snapshot g){if(g!=cached){cached=g;hasChute=g.count(QuarrySpreader.ROLE)>0;}return hasChute;}
    static final Comparator<BlockPos> LOWEST=Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ).thenComparingInt(BlockPos::getX);
    private record Source(BlockPos pos,Container bin,int slot,Item kind){}
    private static @Nullable Container container(ServerLevel l,BlockPos p){
        if(!PowerCableBlock.activePosition(l,p)||!ComparatorOutput.canNotify(l,p))return null;
        var storage=MechanicalPressBlock.inventory(l,p);if(storage!=null)return storage;
        return TransportBlockEntity.present(l,p) instanceof net.minecraft.world.level.block.entity.HopperBlockEntity chute?chute:null;
    }
    private static List<BlockPos> feeds(VoxelPlant.Part part){
        var slots=new ArrayList<BlockPos>(2);var dir=part.state().getValue(FACE);
        if(part.exposed(dir))slots.add(part.pos().relative(dir));
        if(!part.role().equals(QuarryPaving.ROLE)&&part.exposed(Direction.UP))slots.add(part.pos().above());return slots;
    }
    private static @Nullable Source pick(ServerLevel l,VoxelPlant.Part part,@Nullable Item needed){
        boolean paving=part.role().equals(QuarryPaving.ROLE);
        for(var at:feeds(part)){var box=container(l,at);if(box==null)continue;
            for(int i=0;i<box.getContainerSize();i++){var v=box.getItem(i);
                if(!v.isEmpty()&&v.isComponentsPatchEmpty()&&(paving?QuarryPaving.accepts(v.getItem()):STONE.contains(v.getItem()))&&(needed==null||v.is(needed))&&mayTake(box,i,v,direction(at,part.pos())))
                    return new Source(at,box,i,v.getItem());}
        }return null;
    }
    private static Direction direction(BlockPos from,BlockPos to){return Direction.getNearest(to.subtract(from),Direction.UP);}
    private static boolean mayTake(Container box,int i,ItemStack s,Direction side){
        if(!(box instanceof WorldlyContainer w))return true;for(int slot:w.getSlotsForFace(side))if(slot==i)return w.canTakeItemThroughFace(i,s,side);return false;
    }
    private static int quantity(ServerLevel l,BlockPos p,BlockPos inlet){
        var c=container(l,p);if(c==null)return 0;int n=0;var side=direction(p,inlet);
        for(int i=0;i<c.getContainerSize();i++){var v=c.getItem(i);if(!v.isEmpty()&&v.isComponentsPatchEmpty()&&STONE.contains(v.getItem())&&mayTake(c,i,v,side))n+=v.getCount();}return n;
    }
    static boolean useful(Item item){return STONE.contains(item);}
    QuarryGradePost.@Nullable Bay pair(VoxelPlant.Snapshot g,BlockPos p){return pairs(g).get(p);}
    VoxelPlant.@Nullable Part chute(VoxelPlant.Snapshot g,QuarryGradePost.Bay field){
        return g.parts().values().stream().filter(x->x.role().equals(QuarrySpreader.ROLE))
            .filter(x->x.exposed(x.state().getValue(FACE))||x.exposed(Direction.UP))
            .min(Comparator.<VoxelPlant.Part>comparingDouble(x->x.pos().distSqr(field.first())).thenComparing(VoxelPlant.Part::pos)).orElse(null);
    }
    int stock(ServerLevel l,VoxelPlant.Part port,boolean reserve){
        var side=reserve?Direction.UP:port.state().getValue(FACE);return port.exposed(side)?quantity(l,port.pos().relative(side),port.pos()):0;
    }
    void follow(QuarryEarthwork.Bill result,VoxelPlant.Part port){
        if(result.bank().cells().isEmpty())return;pavement=null;markA=result.bay().first();markB=result.bay().second();hopper=port.pos();
        signed.clear();signed.addAll(result.bank().cells());note="fill_ready";
    }
    void followArea(QuarryTerraces.Plan plan){
        stopOrder();if(plan.bank().isEmpty())return;hopper=plan.port().pos();signed.addAll(plan.bank());note="fill_ready";
    }
    void stopOrder(){signed.clear();pavement=null;hopper=markA=markB=null;}
    private static boolean sameChests(ServerLevel l,BlockPos pos,Container before,@Nullable Container now){
        if(before==now)return true;
        // Vanilla constructs a new wrapper each lookup. Both physical halves
        // must still be present; matching item identity alone is not enough.
        if(!(before instanceof CompoundContainer a)||!(now instanceof CompoundContainer b))return false;
        var state=PowerCableBlock.loaded(l,pos);if(state==null||!TransportBlockEntity.paired(state))return false;
        if(!(TransportBlockEntity.present(l,pos) instanceof Container first)
                ||!(TransportBlockEntity.present(l,ChestBlock.getConnectedBlockPos(pos,state)) instanceof Container second))return false;
        return a.contains(first)&&a.contains(second)&&b.contains(first)&&b.contains(second);
    }
    private static boolean matches(ServerLevel l,Source s,BlockPos port){
        if(!sameChests(l,s.pos,s.bin,container(l,s.pos))||!ComparatorOutput.canSetItem(l,s.pos,s.bin,s.slot)
                ||!ComparatorOutput.canMarkChanged(l,s.pos,s.bin))return false;var item=s.bin.getItem(s.slot);
        return item.is(s.kind)&&!item.isEmpty()&&item.isComponentsPatchEmpty()&&mayTake(s.bin,s.slot,item,direction(s.pos,port));
    }
    private List<BlockPos> quote(ServerLevel l,QuarryLedger b,BlockPos h,@Nullable ServerPlayer actor){
        var q=new ArrayList<BlockPos>();
        for(var c:holes.values()){
            var at=c.at();if(at.getY()>=h.getY()||b.lineFor(c)==null||actor!=null&&!QuarryLedger.permitted(l,actor,at))continue;
            var s=PowerCableBlock.loaded(l,at);if(s!=null&&s.isAir()&&s.getFluidState().isEmpty())q.add(at);
        }q.sort(LOWEST);return q;
    }
    Component status(ServerLevel l,QuarryLedger b,BlockPos p){
        var plant=VoxelPlant.read(l,b.getBlockPos());var part=plant.parts().get(p);
        if(!plant.formed()||part==null||!part.role().equals(QuarrySpreader.ROLE))return text("shape");
        if(active())return text("fill_progress",signed.size(),text(note));
        var marked=quote(l,b,p,null);var dir=part.state().getValue(FACE);
        int local=part.exposed(dir)?quantity(l,p.relative(dir),p):0;
        int imported=part.exposed(Direction.UP)?quantity(l,p.above(),p):0;
        return text("fill_quote",p.getY()-1,marked.size(),local,imported,Math.max(0,marked.size()-local-imported),marked.size()*PRICE);
    }
    Component discard(QuarryLedger b){if(b.earthArea!=null)return text("area_in_progress");pavement=null;int count=holes.size();holes.clear();signed.clear();hopper=null;markA=markB=null;b.setChanged();return text("fill_forgotten",count);}
    Component toggle(ServerLevel l,QuarryLedger b,BlockPos p,ServerPlayer player){
        if(b.earthArea!=null)return text("area_in_progress");
        if(active()){pavement=null;hopper=markA=markB=null;signed.clear();b.setChanged();return text("fill_paused");}
        if(b.remaining()>0||b.carried()>0)return text("fill_finish_cut");
        var q=quote(l,b,p,player);if(q.isEmpty())return text("fill_none");
        pavement=null;markA=markB=null;hopper=p.immutable();signed.addAll(q);note="fill_ready";b.setChanged();l.scheduleTick(b.getBlockPos(),b.getBlockState().getBlock(),1);
        return text("fill_signed",q.size(),p.getY()-1);
    }
    Component post(ServerLevel l,QuarryLedger b,BlockPos at,@Nullable ServerPlayer player,boolean start){
        var g=VoxelPlant.read(l,b.getBlockPos());var field=pairs(g).get(at);
        if(start&&b.mixedAt(at))return b.cancelEarthwork(l);
        if(active()){
            if(start&&pavement==null&&field!=null&&markA!=null&&field.has(markA)&&markB!=null&&field.has(markB)){
                hopper=markA=markB=null;signed.clear();b.setChanged();return text("fill_paused");
            }
            return text("fill_progress",signed.size(),text(note));
        }
        if(field==null)return text("grade_unpaired");
        var port=chute(g,field);
        if(port==null)return text("grade_chute");
        if(player!=null&&(!QuarryLedger.permitted(l,player,field.first())||!QuarryLedger.permitted(l,player,field.second())
                ||!QuarryLedger.permitted(l,player,port.pos())))return text("protected");
        var quote=QuarryGradePost.measure(l,field,player);int needed=quote.cells().size();
        if(!start){
            if(player!=null)QuarryGradePost.show(l,player,quote);
            var d=port.state().getValue(FACE);int local=port.exposed(d)?quantity(l,port.pos().relative(d),port.pos()):0;
            int extra=port.exposed(Direction.UP)?quantity(l,port.pos().above(),port.pos()):0;
            return text("grade_quote",quote.level(),needed,quote.omitted(),local,extra,Math.max(0,needed-local-extra),needed*PRICE);
        }
        if(b.remaining()>0||b.carried()>0)return text("fill_finish_cut");if(needed==0)return text("grade_no_fill");
        pavement=null;markA=field.first();markB=field.second();hopper=port.pos();signed.addAll(quote.cells());note="fill_ready";b.setChanged();
        l.scheduleTick(b.getBlockPos(),b.getBlockState().getBlock(),1);return text("grade_signed",needed,quote.reach(),quote.level());
    }
    Component pave(ServerLevel l,QuarryLedger b,BlockPos p,@Nullable ServerPlayer player,boolean start){
        var g=VoxelPlant.read(l,b.getBlockPos());var rack=g.parts().get(p);var field=QuarryPaving.bay(p,pairs(g));
        if(rack==null||!rack.role().equals(QuarryPaving.ROLE)||field==null)return text("pave_no_pair");
        if(active()){
            if(start&&pavement!=null&&p.equals(hopper)){
                signed.clear();hopper=markA=markB=null;pavement=null;b.setChanged();return text("fill_paused");
            }
            return pavement==null?text("fill_progress",signed.size(),text(note)):text("pave_progress",new ItemStack(pavement).getHoverName(),signed.size(),text(note));
        }
        if(!rack.exposed(rack.state().getValue(FACE)))return text("pave_inlet");
        if(player!=null&&(!QuarryLedger.permitted(l,player,field.first())||!QuarryLedger.permitted(l,player,field.second())||!QuarryLedger.permitted(l,player,p)))return text("protected");
        var run=QuarryPaving.top(l,field,player);if(run.cells().isEmpty())return text("pave_no_ground",run.protectedColumns());
        var supply=pick(l,rack,null);if(supply==null)return text("pave_supply",run.cells().size());
        var material=supply.kind();int count=0;var side=direction(supply.pos(),p);var box=supply.bin();
        for(int i=0;i<box.getContainerSize();i++){var v=box.getItem(i);if(v.is(material)&&v.isComponentsPatchEmpty()&&mayTake(box,i,v,side))count+=v.getCount();}
        if(!start){if(player!=null)for(var q:run.cells())l.sendParticles(player,net.minecraft.core.particles.ParticleTypes.WAX_OFF,false,false,q.getX()+.5,q.getY()+.09,q.getZ()+.5,1,0,0,0,0);
            return text("pave_quote",new ItemStack(material).getHoverName(),run.cells().size(),count,run.protectedColumns(),run.cells().size()*QuarryPaving.PRICE);}
        if(b.remaining()>0||b.carried()>0)return text("fill_finish_cut");
        pavement=material;markA=field.first();markB=field.second();hopper=p.immutable();signed.addAll(run.cells());note="fill_ready";b.setChanged();
        l.scheduleTick(b.getBlockPos(),b.getBlockState().getBlock(),1);return text("pave_signed",new ItemStack(material).getHoverName(),signed.size());
    }
    private void rotate(){var p=signed.removeFirst();signed.addLast(p);}
    private void forget(QuarryLedger b,BlockPos q){holes.remove(q);signed.removeFirst();if(signed.isEmpty()){hopper=markA=markB=null;pavement=null;}b.setChanged();}
    private static boolean free(ServerLevel l,BlockPos q,WireQuarry.Span s,Item kind){
        for(int y=q.getY()+1;y<=s.start().getY();y++){var b=PowerCableBlock.loaded(l,new BlockPos(q.getX(),y,q.getZ()));if(b==null||!b.isAir()||!b.getFluidState().isEmpty())return false;}
        var below=PowerCableBlock.loaded(l,q.below());var now=PowerCableBlock.loaded(l,q);
        if(now==null||!now.isAir()||l.getBlockEntity(q)!=null||!now.getFluidState().isEmpty()||below==null
            ||below.hasBlockEntity()||!below.isFaceSturdy(l,q.below(),Direction.UP)||ConveyorGeometry.raisedEnd(below)!=null)return false;
        var placed=Block.byItem(kind).defaultBlockState();
        return l.isUnobstructed(placed,q,CollisionContext.empty())&&l.getEntitiesOfClass(LivingEntity.class,new AABB(q)).isEmpty();
    }
    int drive(ServerLevel l,QuarryLedger b,VoxelPlant.Snapshot plant){
        if(!active()||hopper==null)return 0;var port=plant.parts().get(hopper);
        if(port==null||!port.role().equals(pavement==null?QuarrySpreader.ROLE:QuarryPaving.ROLE)){note=pavement==null?"fill_no_chute":"pave_inlet";return 40;}
        if(SignalLanes.held(l,b.getBlockPos())){note="redstone";return 30;}
        var fixed=markA==null?null:pairs(plant).get(markA);
        if(markA!=null&&(fixed==null||markB==null||!fixed.has(markB)||pavement!=null&&!fixed.equals(QuarryPaving.bay(port.pos(),pairs(plant))))){note="grade_missing";return 35;}
        var source=pick(l,port,pavement);
        int limit=Math.min(PROBES,signed.size());
        for(int i=0;i<limit&&active();i++){
            var q=signed.element();var cut=holes.get(q);
            var field=b.earthArea==null?fixed:b.earthArea.at(plant,q);
            if(b.earthArea!=null&&field==null){note="area_missing";return 35;}
            if(field==null&&cut==null||field!=null&&!(pavement==null?field.contains(q):QuarryPaving.inside(field,q))){forget(b,q);continue;}
            var line=field==null?b.lineFor(cut):field.line();if(line==null){rotate();note="fill_no_rails";continue;}
            var old=PowerCableBlock.loaded(l,q);if(old==null){rotate();note="fill_no_rails";continue;}
            // A player or another machine has already used this cell. It is
            // no longer ours, even if their construction moves again later.
            if(!old.isAir()||!old.getFluidState().isEmpty()||l.getBlockEntity(q)!=null){forget(b,q);continue;}
            if(source==null){rotate();note=pavement==null?"fill_material":"pave_same_material";continue;}
            if(!free(l,q,line,source.kind)||field!=null&&!QuarryGradePost.safeBelow(l,q,line)){rotate();note="fill_occupied";continue;}
            var worker=FakePlayerFactory.get(l,WORKER);worker.setPos(Vec3.atCenterOf(q.above()));var held=new ItemStack(source.kind);
            worker.setItemInHand(InteractionHand.MAIN_HAND,held);
            if(!QuarryLedger.permitted(l,worker,q)||!worker.mayUseItemAt(q,Direction.UP,held)){rotate();note="protected";continue;}
            var guide=l.getBlockEntity(line.owner()) instanceof QuarrySheave w?w:null;
            if(guide==null){rotate();note="fill_no_rails";continue;}
            if(guide.travelling(l.getGameTime())){note="traversing";return 5;}
            if(guide.cross()!=line.offset()){int delay=b.moveTo(l,plant,line,guide);note=b.reason;return delay;}
            if(!place(l,b,plant,port,q,worker,source,line)){if(note.equals("protected")||note.equals("fill_occupied"))rotate();return 30;}
            // A successful compacting pass spends power and one real block,
            // and can be seen in-world in the finished grade.
            guide.tool(line,q,pavement==null?2:Block.byItem(source.kind) instanceof net.minecraft.world.level.block.SlabBlock?3:4,l.getGameTime());
            forget(b,q);note="fill_ready";l.levelEvent(2001,q,Block.getId(Block.byItem(source.kind).defaultBlockState()));return active()?10:0;
        }
        return active()?35:0;
    }
    private boolean place(ServerLevel l,QuarryLedger b,VoxelPlant.Snapshot plant,VoxelPlant.Part port,BlockPos q,ServerPlayer worker,Source source,WireQuarry.Span line){
        if(l.captureBlockSnapshots||l.restoringBlockSnapshots||!matches(l,source,port.pos())){note="fill_material";return false;}
        int cost=pavement==null?PRICE:QuarryPaving.PRICE;var machine=b.getBlockPos();var state=Block.byItem(source.kind).defaultBlockState();if(b.joules()<cost&&PowerCableBlock.transfer(l,machine,null,cost-b.joules(),cost,false)<=0){note="power";return false;}
        var snaps=new ArrayList<BlockSnapshot>(1);boolean paid=false;
        try{
            if(!ModuleStage.write(l,snaps,q,state)||EventHooks.onBlockPlace(worker,snaps.getFirst(),Direction.UP)){note="protected";return false;}
            if(l.getBlockState(q)!=state||b.isRemoved()||VoxelPlant.read(l,machine)!=plant||!QuarryLedger.permitted(l,worker,q)
                ||!matches(l,source,port.pos())||(markA!=null||b.earthArea!=null)&&!QuarryGradePost.safeBelow(l,q,line)||!l.getEntitiesOfClass(LivingEntity.class,new AABB(q)).isEmpty()){note="fill_occupied";return false;}
            if(b.joules()<cost){int amount=PowerCableBlock.transfer(l,machine,null,cost-b.joules(),cost,true);if(amount>0)b.store(b.joules()+amount);}
            if(b.joules()<cost){note="power";return false;}
            if(b.isRemoved()||!matches(l,source,port.pos())||l.getBlockState(q)!=state){note="fill_material";return false;}
            var used=source.bin.removeItem(source.slot,1);if(used.isEmpty()){note="fill_material";return false;}
            b.store(b.joules()-cost);paid=true;source.bin.setChanged();
        }finally{if(!paid&&!snaps.isEmpty()){l.restoringBlockSnapshots=true;try{for(var old:snaps.reversed())ModuleStage.restore(l,old);}finally{l.restoringBlockSnapshots=false;}}}
        state.onPlace(l,q,snaps.getFirst().getState(),false);
        l.markAndNotifyBlock(q,l.getChunkAt(q),snaps.getFirst().getState(),state,Block.UPDATE_ALL,Block.UPDATE_LIMIT);
        return true;
    }
    void save(ValueOutput o){
        if(!holes.isEmpty())o.store("marked_excavations",QuarryLedger.Cut.CODEC.listOf(),List.copyOf(holes.values()));
        if(active()&&pavement!=null)o.putString("paving_item",net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(pavement).toString());
        if(active()&&markA!=null&&markB!=null){o.store("grade_staff_a",BlockPos.CODEC,markA);o.store("grade_staff_b",BlockPos.CODEC,markB);}
        if(active()){o.store("spoil_receiver",BlockPos.CODEC,hopper);o.store("signed_grade",BlockPos.CODEC.listOf(),List.copyOf(signed));}
    }
    void load(ValueInput i,boolean terracePermit){
        holes.clear();signed.clear();hopper=null;pavement=null;
        var surface=i.getStringOr("paving_item","");
        if(!surface.isEmpty()){var id=net.minecraft.resources.Identifier.tryParse(surface);
            if(id!=null){var v=net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(id);if(v!=null&&QuarryPaving.accepts(v))pavement=v;}}
        markA=i.read("grade_staff_a",BlockPos.CODEC).orElse(null);markB=i.read("grade_staff_b",BlockPos.CODEC).orElse(null);
        if(markA==null||markB==null)markA=markB=null;
        i.read("marked_excavations",QuarryLedger.Cut.CODEC.listOf()).ifPresent(v->{if(v.size()<=CAPACITY)for(var c:v)holes.put(c.at(),c);});
        var jobs=i.read("signed_grade",BlockPos.CODEC.listOf()).orElse(List.of());
        if(jobs.size()<=CAPACITY&&(terracePermit||markA!=null||holes.keySet().containsAll(jobs))&&(surface.isEmpty()||pavement!=null&&markA!=null)){signed.addAll(new LinkedHashSet<>(jobs));hopper=i.read("spoil_receiver",BlockPos.CODEC).orElse(null);}
        if(hopper==null){signed.clear();pavement=null;}
    }
}
