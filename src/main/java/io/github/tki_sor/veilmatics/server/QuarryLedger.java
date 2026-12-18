package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.WireQuarry.*;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import org.jspecify.annotations.Nullable;

/// Only rock included in the player's signed physical cut may be extracted.
/// Never searches for ore, generates terrain, or stores an invisible mineral reserve.
public final class QuarryLedger extends EnergyBuffer{
    static final int CUT_BUDGET=1000;private static final int BUDGET=CUT_BUDGET, LIMIT=512;
    public static final int TRAVEL_J=200;
    private static final GameProfile OPERATOR=new GameProfile(UUID.fromString("7cbebf1a-5743-48d4-aa1e-f81db01eb425"),"[Veil Stone Saw]");
    enum Stone{
        STONE(Blocks.STONE,Items.COBBLESTONE,1,1200),DEEPSLATE(Blocks.DEEPSLATE,Items.COBBLED_DEEPSLATE,1,2000),
        ANDESITE(Blocks.ANDESITE,Items.ANDESITE,1,1400),DIORITE(Blocks.DIORITE,Items.DIORITE,1,1400),
        GRANITE(Blocks.GRANITE,Items.GRANITE,1,1600),TUFF(Blocks.TUFF,Items.TUFF,1,1000),
        CALCITE(Blocks.CALCITE,Items.CALCITE,1,1000),BASALT(Blocks.BASALT,Items.BASALT,1,1800),
        CLAY(Blocks.CLAY,Items.CLAY_BALL,4,800),
        DIRT(Blocks.DIRT,Items.DIRT,1,400,true),TURF(Blocks.GRASS_BLOCK,Items.DIRT,1,400,true),
        COARSE(Blocks.COARSE_DIRT,Items.COARSE_DIRT,1,500,true),MUD(Blocks.MUD,Items.MUD,1,600,true);
        final Block block;final Item output;final int count,joules;final boolean soil;
        Stone(Block b,Item i,int n,int j){this(b,i,n,j,false);}
        Stone(Block b,Item i,int n,int j,boolean overburden){block=b;output=i;count=n;joules=j;soil=overburden;}
        boolean intactable(){return block.asItem()!=output||count!=1;}
        static @Nullable Stone of(BlockState s){for(var k:values())if(!k.soil&&s.is(k.block))return k;return null;}
        static @Nullable Stone soilOf(BlockState s){for(var k:values())if(k.soil&&s.is(k.block))return k;return null;}
    }
    public record Material(String id,Block block,Item item,int count,int energy,int ticks,boolean wet){}
    public static List<Material> materials(){var r=new ArrayList<Material>();for(var m:Stone.values()){if(m.soil)continue;var id=m.name().toLowerCase(Locale.ROOT);int t=10*Math.ceilDiv(m.joules,BUDGET);r.add(new Material(id,m.block,m.output,m.count,m.joules,t,false));if(m.intactable())r.add(new Material(id+"_wet",m.block,m.block.asItem(),1,m.joules,t,true));}return List.copyOf(r);}
    record Cut(BlockPos near,BlockPos far,BlockPos at,Stone stone,boolean wet,Optional<BlockPos> dock){
        Cut(BlockPos near,BlockPos far,BlockPos at,Stone stone,boolean wet){this(near,far,at,stone,wet,Optional.empty());}
        static final Codec<Cut> CODEC=RecordCodecBuilder.create(i->i.group(
            BlockPos.CODEC.fieldOf("near").forGetter(Cut::near),BlockPos.CODEC.fieldOf("far").forGetter(Cut::far),
            BlockPos.CODEC.fieldOf("at").forGetter(Cut::at),Codec.STRING.comapFlatMap(k->{try{return com.mojang.serialization.DataResult.success(Stone.valueOf(k));}catch(IllegalArgumentException e){return com.mojang.serialization.DataResult.error(()->"Unknown cut material");}},Stone::name).fieldOf("material").forGetter(Cut::stone),Codec.BOOL.optionalFieldOf("wet",false).forGetter(Cut::wet),BlockPos.CODEC.optionalFieldOf("strip_dock").forGetter(Cut::dock)).apply(i,Cut::new));
    }
    private List<Cut> list=List.of();private int next;private ItemStack cargo=ItemStack.EMPTY;private @Nullable BlockPos cargoDock;
    final QuarryBackfill fill=new QuarryBackfill();
    private @Nullable BlockPos signedA,signedB;
    QuarryTerraces.@Nullable Permit earthArea;
    boolean mixedAt(BlockPos p){return p.equals(signedA)||p.equals(signedB)||earthArea!=null&&earthArea.has(p);}
    Component startArea(ServerLevel l,QuarryTerraces.Plan plan){
        if(remaining()>0||!cargo.isEmpty()||fill.active()||earthArea!=null)return text("bill_busy");
        if(plan.cuts().isEmpty()&&plan.bank().isEmpty())return text("grade_no_fill");
        if(fill.surveyed()+plan.cuts().size()>QuarryBackfill.CAPACITY)return text("fill_book_full");
        // These coordinates came from a fresh server survey of the physical machine, never the printed sheet.
        earthArea=plan.permit();list=plan.cuts();next=0;signedA=signedB=null;fill.followArea(plan);
        reason="surveyed";setChanged();l.scheduleTick(worldPosition,getBlockState().getBlock(),1);
        return text("area_go",plan.bills().size(),plan.cuts().size(),plan.bank().size());
    }
    private int finishExchange(ServerLevel l,VoxelPlant.Snapshot g){
        if(signedA!=null){signedA=signedB=null;setChanged();}
        if(earthArea!=null&&fill.active()&&earthArea.rows(g).isEmpty()){reason="area_missing";return 35;}
        int delay=fill.active()?fill.drive(l,this,g):0;
        if(earthArea!=null&&!fill.active()){earthArea=null;setChanged();}
        return delay;
    }
    Component cancelEarthwork(ServerLevel l){
        list=List.of();next=0;signedA=signedB=null;earthArea=null;fill.stopOrder();stopLines(l);reason="stopped";setChanged();return text("bill_stopped");
    }
    Component strip(ServerLevel l,BlockPos dock,List<Cut> given){
        if(earthArea!=null||signedA!=null||fill.active()||!cargo.isEmpty())return text("bill_busy");
        if(remaining()>0){
            if(!list.get(next).dock().filter(dock::equals).isPresent())return text("bill_busy");
            list=List.of();next=0;stopLines(l);setChanged();return text("stopped");
        }
        if(given.isEmpty())return text("soil_clean");list=List.copyOf(given);next=0;reason="surveyed";setChanged();
        l.scheduleTick(worldPosition,getBlockState().getBlock(),1);return text("soil_signed",given.size());
    }
    Component startEarthwork(ServerLevel l,QuarryEarthwork.Bill bill,VoxelPlant.Part chute){
        if(remaining()>0||!cargo.isEmpty()||fill.active())return text("bill_busy");
        if(bill.cuts().isEmpty()&&bill.bank().cells().isEmpty())return text("grade_no_fill");
        if(bill.cuts().size()+fill.surveyed()>QuarryBackfill.CAPACITY)return text("fill_book_full");
        list=bill.cuts();next=0;signedA=bill.cuts().isEmpty()?null:bill.bay().first();signedB=bill.cuts().isEmpty()?null:bill.bay().second();
        fill.follow(bill,chute);reason="surveyed";setChanged();l.scheduleTick(worldPosition,getBlockState().getBlock(),1);
        return text("bill_go",bill.cuts().size(),bill.bank().cells().size());
    }
    String reason="idle";private VoxelPlant.@Nullable Snapshot shape;private Map<BlockPos,Span> lines=Map.of();
    public QuarryLedger(BlockPos p,BlockState s){super(ContentRegistry.QUARRY_DRIVE_ENTITY.get(),p,s);}
    int remaining(){return list.size()-next;}int carried(){return cargo.getCount();}
    private void syncShape(ServerLevel l,VoxelPlant.Snapshot g){
        if(shape==g)return;reshape(l,g);
    }
    void reshape(ServerLevel l,VoxelPlant.Snapshot g){
        var map=new LinkedHashMap<BlockPos,Span>();
        if(g.formed())for(var v:WireQuarry.spans(g))map.put(v.start(),v);
        // A deleted terminal may belong to a different plant now. Only alter
        // a still-connected member or a wheel we previously owned.
        for(var old:lines.values())if(old.offset()==0&&!map.containsKey(old.start())&&l.hasChunkAt(old.start())
                &&l.getBlockEntity(old.start()) instanceof QuarrySheave w){
            var owner=VoxelPlant.read(l,old.start()).core();if(owner==null||owner.equals(worldPosition))w.show(0,0,0);
        }
        for(var v:map.values())if(v.offset()==0&&l.getBlockEntity(v.owner()) instanceof QuarrySheave w){
            var current=map.get(v.owner().relative(v.travelAxis(),w.cross()));
            if(current==null||!current.owner().equals(v.owner()))w.home();
            if(w.span()!=v.reach())w.show(v.reach(),0,0);
        }
        lines=map;shape=g;
    }
    static boolean permitted(ServerLevel l,ServerPlayer actor,BlockPos p){return l.isInWorldBounds(p)&&l.getWorldBorder().isWithinBounds(p)&&l.hasChunkAt(p)&&l.mayInteract(actor,p);}
    private static boolean clearTop(ServerLevel l,Span v){
        for(int x=1;x<=v.reach();x++){var b=PowerCableBlock.loaded(l,v.stone(x,0));if(b==null||!b.isAir())return false;}return true;
    }
    Component toggle(ServerLevel l,ServerPlayer actor,@Nullable BlockPos pick){
        if(signedA!=null||earthArea!=null)return cancelEarthwork(l);
        if(fill.active())return text("fill_in_progress");
        if(remaining()>0){list=List.of();next=0;reason="stopped";stopLines(l);setChanged();return text("stopped");}
        var g=VoxelPlant.read(l,worldPosition);syncShape(l,g);if(!g.formed()||!permitted(l,actor,worldPosition))return text("shape");
        var cuts=new ArrayList<Cut>();var used=new HashSet<BlockPos>();
        for(var v:lines.values()){
            if(pick!=null&&!pick.equals(v.owner())&&!pick.equals(v.homeEnd())&&!pick.equals(v.start())&&!pick.equals(v.end()))continue;
            boolean wet=QuarryCoolant.of(g,v)!=null;
            if(!clearTop(l,v)||!permitted(l,actor,v.start())||!permitted(l,actor,v.end()))continue;
            for(int down=1;down<=v.depth();down++){
                var row=new ArrayList<Cut>();boolean blocked=false;
                for(int x=1;x<=v.reach();x++){
                    var q=v.stone(x,down);var b=PowerCableBlock.loaded(l,q);
                    if(b==null||!permitted(l,actor,q)||!b.getFluidState().isEmpty()||b.hasBlockEntity()){blocked=true;break;}
                    if(b.isAir())continue;
                    var rock=Stone.of(b);if(rock==null){blocked=true;break;}
                    row.add(new Cut(v.owner(),v.homeEnd(),q,rock,wet&&rock.intactable()));
                }
                // A chest, ore seam, building material, sealed cave or liquid
                // stops the entire next horizontal cut; never tunnel beneath it.
                if(blocked)break;
                for(var c:row)if(used.add(c.at()))cuts.add(c);
                if(cuts.size()>LIMIT)return text("limit",LIMIT);
            }
        }
        if(cuts.isEmpty())return text("empty");list=List.copyOf(cuts);next=0;reason="surveyed";setChanged();
        l.scheduleTick(worldPosition,getBlockState().getBlock(),1);return text("surveyed",cuts.size());
    }
    private void stopLines(ServerLevel l){for(var s:lines.values())if(s.offset()==0&&l.hasChunkAt(s.owner())&&l.getBlockEntity(s.owner()) instanceof QuarrySheave w)w.show(s.reach(),0,0);}
    private boolean chamber(ServerLevel l,Cut c,Span s){
        if(!s.homeEnd().equals(c.far)||!clearTop(l,s))return false;
        int depth=s.start().getY()-c.at.getY();int along=(c.at.getX()-s.start().getX())*s.along().getStepX()+(c.at.getZ()-s.start().getZ())*s.along().getStepZ();
        if(depth<1||depth>s.depth()||along<1||along>s.reach()||!s.stone(along,depth).equals(c.at))return false;
        for(int x=1;x<=s.reach();x++)for(int y=1;y<=depth;y++){
            var q=s.stone(x,y);var st=PowerCableBlock.loaded(l,q);
            if(st==null||!(st.isAir()||y==depth&&Stone.of(st)!=null&&!st.hasBlockEntity()&&st.getFluidState().isEmpty()))return false;
        }
        return true;
    }
    /// Only a bounded, explicitly marked strip is ever visited; idle machines have no tick loop.
    int drive(ServerLevel l){
        var g=VoxelPlant.read(l,worldPosition);syncShape(l,g);if(!g.formed())return 0;
        if(remaining()==0&&cargo.isEmpty())return finishExchange(l,g);
        if(SignalLanes.held(l,worldPosition)){reason="redstone";return 30;}
        if(!cargo.isEmpty()){
            if(!out(l,cargo,true,cargoDock)){reason="blocked";return 30;}
            if(!cargo.isEmpty())return 4;cargoDock=null;
        }
        if(remaining()==0)return finishExchange(l,g);
        if(signedA!=null){var bay=fill.pair(g,signedA);if(bay==null||signedB==null||!bay.has(signedB)){reason="grade_missing";return 35;}}
        var cut=list.get(next);var s=lineFor(cut);
        if(earthArea!=null){
            var approval=earthArea.at(g,cut.at());
            if(approval==null||s==null||!s.equals(approval.line())||cut.at().getY()<=approval.grade()){reason="area_missing";return 35;}
        }
        if(fill.retaining(g)&&fill.full(cut.at())){reason="fill_book_full";return 40;}
        var st=PowerCableBlock.loaded(l,cut.at());
        if(cut.stone.soil&&(s==null||cut.dock().isEmpty()||!QuarryScraper.serves(g,cut.dock().orElseThrow(),s))){reason="soil_fit";return 40;}
        if(s==null||!s.owner().equals(cut.near())||st==null||!(cut.stone.soil?QuarryScraper.open(l,cut,s):chamber(l,cut,s))){reason="obstacle";return 40;}
        if(!st.is(cut.stone.block)){reason="changed";return 40;}
        var coolant=cut.wet()?QuarryCoolant.of(g,s):null;
        if(cut.wet()&&(coolant==null||!coolant.ready(l))){reason="dry";return 20;}
        var result=cut.wet()?new ItemStack(cut.stone.block):new ItemStack(cut.stone.output,cut.stone.count);
        if(!out(l,result,false,cut.dock().orElse(null))){reason="blocked";return 30;}
        var player=FakePlayerFactory.get(l,OPERATOR);player.setPos(Vec3.atCenterOf(cut.at()));player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(cut.stone.soil?Items.IRON_SHOVEL:Items.IRON_PICKAXE));
        if(!permitted(l,player,cut.at())){reason="protected";return 80;}
        var carrier=l.getBlockEntity(s.owner()) instanceof QuarrySheave guide?guide:null;
        if(carrier==null){reason="obstacle";return 30;}
        if(carrier.travelling(l.getGameTime())){reason="traversing";return 2;}
        if(carrier.cross()!=s.offset())return moveTo(l,g,s,carrier);
        // Check claims before billing the first cut and again immediately before
        // editing. A canceled event cannot remove the rock or create a drop.
        int depth=s.start().getY()-cut.at().getY();int price=cut.stone.joules+100*(depth-1);
        boolean queried=false;
        if(joules()==0){
            if(PowerCableBlock.transfer(l,worldPosition,null,Math.min(BUDGET,price),BUDGET,false)<=0){reason="power";return 10;}
            if(CommonHooks.fireBlockBreak(l,GameType.SURVIVAL,player,cut.at(),st).isCanceled()){reason="protected";return 80;}
            if(isRemoved()||st!=PowerCableBlock.loaded(l,cut.at())||VoxelPlant.read(l,worldPosition)!=g)return 20;
            queried=true;
        }
        if(joules()<price){int want=Math.min(BUDGET,price-joules());int pay=PowerCableBlock.transfer(l,worldPosition,null,want,BUDGET,true);
            if(pay<=0){reason="power";return 10;}store(joules()+pay);
            if(!cut.stone.soil)carrier.show(s.reach(),depth,l.getGameTime()+12);
        }
        if(joules()<price){reason="cutting";return 10;}
        if(st!=PowerCableBlock.loaded(l,cut.at())||isRemoved()||VoxelPlant.read(l,worldPosition)!=g||!out(l,result,false,cut.dock().orElse(null)))return 20;
        if(!queried&&CommonHooks.fireBlockBreak(l,GameType.SURVIVAL,player,cut.at(),st).isCanceled()){reason="protected";return 80;}
        if(st!=PowerCableBlock.loaded(l,cut.at())||isRemoved()||VoxelPlant.read(l,worldPosition)!=g)return 20;
        // Keep both reserves until the exact approved stone is really mined.
        // A blocked or cancelled operation never spends one side on its own.
        try(var a=coolant==null?null:ProcessBuffer.reserveWater(l,coolant.a(),QuarryCoolant.DOSE)){
            if(coolant!=null&&a==null){reason="dry";return 20;}
            try(var b=coolant==null?null:ProcessBuffer.reserveWater(l,coolant.b(),QuarryCoolant.DOSE)){
                if(coolant!=null&&b==null){reason="dry";return 20;}
                if(!l.setBlock(cut.at(),Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL))return 20;
                if(a!=null&&b!=null){a.commit();b.commit();}
            }
        }
        // No vanilla drops were spawned. Commit one real geological cell to a persistent paid cradle.
        if(isRemoved()){Block.popResource(l,worldPosition,result);return 0;}
        if(fill.retaining(g))fill.record(cut);
        if(cut.stone.soil)carrier.tool(s,cut.at(),1,l.getGameTime());
        store(joules()-price);cargo=result;cargoDock=cut.dock().orElse(null);next++;if(next==list.size()){list=List.of();next=0;}
        reason="done";setChanged();l.levelEvent(2001,cut.at(),Block.getId(st));
        out(l,cargo,true,cargoDock);if(cargo.isEmpty())cargoDock=null;return 10;
    }
    @Nullable Span lineFor(Cut c){
        var home=lines.get(c.near());if(home==null)return null;
        var row=lines.get(home.owner().relative(home.travelAxis(),home.offsetOf(c.at())));
        if(row==null||!row.owner().equals(c.near())||!row.homeEnd().equals(c.far()))return null;
        int depth=row.start().getY()-c.at().getY();
        int x=(c.at().getX()-row.start().getX())*row.along().getStepX()+(c.at().getZ()-row.start().getZ())*row.along().getStepZ();
        return depth>=1&&depth<=row.depth()&&x>=1&&x<=row.reach()&&row.stone(x,depth).equals(c.at())?row:null;
    }
    int moveTo(ServerLevel l,VoxelPlant.Snapshot g,Span s,QuarrySheave carrier){
            int dest=carrier.cross()+Integer.signum(s.offset()-carrier.cross());var row=lines.get(s.owner().relative(s.travelAxis(),dest));
            if(row==null||!row.owner().equals(s.owner())||!clearTop(l,row)){reason="obstacle";return 30;}
            if(joules()<TRAVEL_J){int j=PowerCableBlock.transfer(l,worldPosition,null,TRAVEL_J-joules(),BUDGET,true);
                if(j<=0){reason="power";return 10;}store(joules()+j);}
            if(joules()<TRAVEL_J)return 10;
            // Real work shifts both wheels one block, independently of cut
            // pricing. Stop on the last surviving pair, never skip a track.
            if(carrier.isRemoved()||isRemoved()||VoxelPlant.read(l,worldPosition)!=g||!clearTop(l,row))return 20;
            store(joules()-TRAVEL_J);carrier.travel(dest,l.getGameTime());reason="traversing";return 10;
    }
    private boolean out(ServerLevel l,ItemStack stack,boolean commit,@Nullable BlockPos wanted){
        if(stack.isEmpty()||shape==null||!shape.formed())return false;
        var source=wanted==null?worldPosition:wanted;var port=shape.parts().get(source);
        if(port==null||wanted!=null&&!port.role().equals(QuarryScraper.ROLE))return false;var d=port.state().getValue(FACE);if(!port.exposed(d))return false;
        var p=source.relative(d);if(!ComparatorOutput.canNotify(l,p))return false;
        if(TransportBlockEntity.present(l,p) instanceof TransportBlockEntity b){
            var one=stack.copyWithCount(1);if(!b.receivePick(l,source,d,one,false))return false;
            if(commit){
                var reserved=cargo;cargo=reserved.copyWithCount(reserved.getCount()-1);setChanged();
                if(!b.receivePick(l,source,d,one,true)){if(isRemoved())Block.popResource(l,worldPosition,one);else{cargo=reserved;setChanged();}return false;}
            }return true;
        }
        var box=MechanicalPressBlock.inventory(l,p);if(box==null)return false;
        var bill=new ElectricWorkshopBlock.Batch(l);if(!bill.reserve(box,stack.getItem(),stack.getCount()))return false;
        if(commit){cargo=ItemStack.EMPTY;setChanged();bill.release();}return true;
    }
    Component status(ServerLevel l){syncShape(l,VoxelPlant.read(l,worldPosition));
        if(shape==null||!shape.formed())return text("shape");if(!cargo.isEmpty())return text("cargo",cargo.getHoverName(),cargo.getCount());
        if(fill.active()&&remaining()==0)return text("fill_in_progress");
        if(remaining()>0)return text("progress",remaining(),text(reason.equals("surveyed")?"cutting":reason),joules());
        return text("view",lines.values().stream().filter(v->v.offset()==0).count(),lines.values().stream().mapToInt(Span::depth).max().orElse(0));}
    @Override public void preRemoveSideEffects(BlockPos p,BlockState s){
        if(level instanceof ServerLevel l&&!cargo.isEmpty()){var item=cargo;cargo=ItemStack.EMPTY;Block.popResource(l,p,item);}super.preRemoveSideEffects(p,s);
    }
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);fill.save(o);if(earthArea!=null)o.store("terrace_corners",BlockPos.CODEC.listOf(),earthArea.corners);if(signedA!=null&&signedB!=null){o.store("earth_survey_a",BlockPos.CODEC,signedA);o.store("earth_survey_b",BlockPos.CODEC,signedB);}if(remaining()>0)o.store("approved_cuts",Cut.CODEC.listOf(),list.subList(next,list.size()));
        if(!cargo.isEmpty()){o.store("cut_stone",ItemStack.CODEC,cargo);if(cargoDock!=null)o.store("soil_cradle_target",BlockPos.CODEC,cargoDock);}}
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);earthArea=i.read("terrace_corners",BlockPos.CODEC.listOf()).map(QuarryTerraces.Permit::new).orElse(null);fill.load(i,earthArea!=null&&earthArea.corners.size()==4&&new HashSet<>(earthArea.corners).size()==4);signedA=i.read("earth_survey_a",BlockPos.CODEC).orElse(null);signedB=i.read("earth_survey_b",BlockPos.CODEC).orElse(null);list=i.read("approved_cuts",Cut.CODEC.listOf()).filter(v->v.size()<=LIMIT).orElse(List.of());next=0;
        cargo=i.read("cut_stone",ItemStack.CODEC).orElse(ItemStack.EMPTY);cargoDock=cargo.isEmpty()?null:i.read("soil_cradle_target",BlockPos.CODEC).orElse(null);}
}
