package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// An open aggregate yard. The pile is actual removable material in world cells;
/// no core inventory or cached capacity is authoritative for its contents.
public final class Stockyard {
    private Stockyard(){}
    static final String FAMILY="bulk_yard", HEAD="stacker", FLOOR="apron", WALL="revetment", TOE="toe";
    static final EnumProperty<Direction> FACE=BlockStateProperties.HORIZONTAL_FACING;
    static final Direction[] SIDES={Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};
    static final int COURSE=16,LAYERS=4,ANGLE=8,BARE_EDGE=4,FEED_J=40,TAKE_J=20;
    static Component text(String k,Object...a){return Component.translatable("status.veilmatics.stockyard."+k,a);}
    public static class Port extends VoxelPlantBlock {
        protected Port(Properties p,String role,boolean core){super(p,FAMILY,role,core);registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH));}
        public static Port toe(Properties p){return new Port(p,TOE,false);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACE);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getHorizontalDirection().getOpposite());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
        @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACE),text(isPlantCore()?"in":"out"));}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter g,BlockPos p,CollisionContext c){return isPlantCore()?box(1,0,1,15,14,15):box(.5,0,.5,15.5,8,15.5);}
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState st){var g=VoxelPlant.read(l,p);return g.formed()&&g.core()!=null&&l.getBlockEntity(g.core()) instanceof Ledger a?a.read(l,g):g.message();}
    }
    public static final class Stacker extends Port implements EntityBlock,PowerInlet {
        public Stacker(Properties p){super(p,HEAD,true);}
        @Override public Ledger newBlockEntity(BlockPos p,BlockState s){return new Ledger(p,s);}
        @Override public boolean acceptsPower(BlockState s,Direction d){return d==null||(!joined(s,d)&&d!=s.getValue(FACE));}
        @Override protected boolean accepts(VoxelPlant.Snapshot s){return s.count(FLOOR)>0&&s.count(TOE)>0;}
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return text("shape");}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot g){if(g.formed())l.scheduleTick(p,this,1);}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){
            var g=VoxelPlant.read(l,p);if(!g.formed()||!(l.getBlockEntity(p) instanceof Ledger a))return;
            var sh=a.shape(g);boolean settling=a.slump.step(l,sh);
            if(YardCascade.step(l,a,sh,a.spillCursor)){settling=true;a.spillCursor=(a.spillCursor+1)&0x7fffffff;}
            boolean work=!SignalLanes.held(l,p)&&a.drive(l,g);
            if(!a.isRemoved())l.scheduleTick(p,this,work||settling?YardCascade.STEP_TICKS:20);
        }
    }
    public static class Apron extends VoxelPlantBlock {
        public Apron(Properties p){super(p,FAMILY,FLOOR,false);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter g,BlockPos p,CollisionContext c){return Shapes.block();}
    }
    public static final class Revetment extends VoxelPlantBlock {
        public Revetment(Properties p){super(p,FAMILY,WALL,false);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter g,BlockPos p,CollisionContext c){return Shapes.block();}
    }
    public enum Grain implements StringRepresentable{
        GRAVEL(()->Items.GRAVEL),SAND(()->Items.SAND),DIRT(()->Items.DIRT),COBBLE(()->Items.COBBLESTONE),
        CRUSHED_IRON(()->ContentRegistry.CRUSHED_IRON.get()),CRUSHED_COPPER(()->ContentRegistry.CRUSHED_COPPER.get());
        final Supplier<Item> material;Grain(Supplier<Item> f){material=f;}
        @Override public String getSerializedName(){return name().toLowerCase(Locale.ROOT);}
        ItemResource item(){return ItemResource.of(material.get());}
        static @Nullable Grain find(ItemResource r){if(!r.isEmpty())for(var grain:values())if(grain.item().equals(r))return grain;return null;}
    }
    public static final class Heap extends Block {
        public static final EnumProperty<Grain> GRAIN=EnumProperty.create("grain",Grain.class);
        public static final IntegerProperty LAY= IntegerProperty.create("layers",1,16);
        private static final VoxelShape[] SHAPES=new VoxelShape[17];
        static{for(int i=1;i<=16;i++)SHAPES[i]=i==16?Shapes.block():i<4?box(2,0,2,14,i,14):Shapes.or(box(.3,0,.3,15.7,i-2,15.7),box(2,i-2,2,14,i,14));}
        public Heap(Properties p){super(p);registerDefaultState(defaultBlockState().setValue(GRAIN,Grain.GRAVEL).setValue(LAY,1));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(GRAIN,LAY);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter g,BlockPos p,CollisionContext c){return SHAPES[s.getValue(LAY)];}
        private boolean supports(BlockState below,BlockState s){return below.getBlock() instanceof Apron||below.is(this)&&below.getValue(GRAIN)==s.getValue(GRAIN)&&below.getValue(LAY)==COURSE;}
        @Override protected BlockState updateShape(BlockState s,LevelReader l,ScheduledTickAccess ticks,BlockPos p,Direction d,BlockPos n,BlockState v,RandomSource r){if(d==Direction.DOWN&&!supports(v,s))ticks.scheduleTick(p,this,1);return s;}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){if(!supports(l.getBlockState(p.below()),s))l.destroyBlock(p,true);}
    }
    record Mouth(BlockPos pos,Direction face,BlockPos bed,int distance){ Mouth(BlockPos pos,Direction face,BlockPos bed){this(pos,face,bed,0);} }
    record Shape(@Nullable Mouth feed,List<Mouth> toes,Map<BlockPos,Integer> cap,List<YardStackway.Outlet> tips,boolean overhead,int reserved,List<YardCascade.Run> spills){Shape(@Nullable Mouth feed,List<Mouth> toes,Map<BlockPos,Integer> cap){this(feed,toes,cap,List.of(),false,0,List.of());}}
    private static @Nullable Mouth seat(VoxelPlant.Snapshot s,VoxelPlant.Part part,int max){
        var facing=part.state().getValue(FACE);if(!part.exposed(facing))return null;
        var chute=part.pos().relative(facing.getOpposite());
        for(int h=1;h<=max;h++){var p=chute.below(h);var b=s.parts().get(p);if(b!=null&&b.role().equals(FLOOR))return new Mouth(part.pos(),facing,p);}
        return null;
    }
    static Shape layout(VoxelPlant.Snapshot s){
        if(s.core()==null)return new Shape(null,List.of(),Map.of());var core=s.parts().get(s.core());
        var spills=YardCascade.survey(s);var direct=seat(s,core,LAYERS);var tips=YardStackway.outlets(s,core);var face=core.state().getValue(FACE);
        // A gallery shear or a closed drop must stop the feed instead of silently
        // mixing the target stock with material under the hopper.
        boolean overhead=false;for(var d:SIDES)if(d!=face){var v=s.parts().get(core.pos().relative(d));
            if(v!=null&&(v.state().getBlock() instanceof YardStackway||v.state().getBlock() instanceof YardStackway.Spout))overhead=true;}
        var feed=direct!=null?direct:tips.isEmpty()?null:new Mouth(core.pos(),face,tips.getFirst().bed());
        // Independent outfeed: breaking the feed gallery must not strand a
        // finished pile if its reclaim route still exists.
        var mouths=new ArrayList<Mouth>();for(var part:s.parts().values())if(part.role().equals(TOE)){
            var near=seat(s,part,1);if(near!=null)mouths.add(near);
            mouths.addAll(YardReclaimGallery.outlets(s,part));
        }
        var heights=new LinkedHashMap<BlockPos,Integer>();var q=new ArrayDeque<BlockPos>();
        if(!overhead&&direct!=null){heights.put(direct.bed,direct.pos.getY()-direct.bed.getY());q.add(direct.bed);}
        for(var tip:tips){heights.merge(tip.bed(),tip.pos().getY()-tip.bed().getY()-1,Math::max);q.add(tip.bed());}
        for(var row:spills){int drop=Math.min(LAYERS,row.lip().getY()-row.lower().getY());if(heights.getOrDefault(row.lower(),0)<drop){heights.put(row.lower(),drop);q.add(row.lower());}}
        // The low reclaim deck is still part of the reachable yard even when
        // it currently has no feed. Its stored blocks are not inferred from capacity.
        for(var m:mouths)if(!heights.containsKey(m.bed)){heights.put(m.bed,1);q.add(m.bed);}
        while(!q.isEmpty()){var p=q.remove();int height=heights.get(p);for(var d:SIDES){var t=p.relative(d);var b=s.parts().get(t);
            if(b!=null&&b.role().equals(FLOOR)&&heights.getOrDefault(t,0)<height){heights.put(t,height);q.add(t);}}}
        var beds=heights.keySet();
        // A bare perimeter can carry only a toe, higher retaining courses keep
        // more. The slope propagates IN from each edge over actual joined aprons.
        var cap=new LinkedHashMap<BlockPos,Integer>();
        for(var b:beds){int n=COURSE*Math.min(LAYERS,heights.get(b));for(var d:SIDES){var adj=b.relative(d);if(beds.contains(adj))continue;
            int w=0;for(int j=1;j<=LAYERS;j++){var v=s.parts().get(adj.above(j));if(v==null||!v.role().equals(WALL))break;w++;}
            int wallHeight=w==0?BARE_EDGE:w*COURSE;
            // A high-level spillway is itself a retaining lip. Allow one grain
            // above the crest so the real quantity (rather than an implicit
            // overflow count) can drop into the lower bench.
            var lip=s.parts().get(adj.above(w+1));if(lip!=null&&lip.state().getBlock() instanceof YardCascade&&lip.state().getValue(FACE)==d)
                wallHeight=(w*COURSE)+ANGLE+1;
            n=Math.min(n,wallHeight);
        }cap.put(b,n);q.add(b);}
        while(!q.isEmpty()){var p=q.remove();int h=cap.get(p)+ANGLE;for(var d:SIDES){var n=p.relative(d);if(cap.getOrDefault(n,0)>h){cap.put(n,h);q.add(n);}}}
        int reserved=0;for(var part:s.parts().values())if(part.state().getBlock() instanceof YardStackway.Spout){int v=part.state().getValue(YardStackway.Spout.SAMPLE);if(v!=0)reserved|=1<<v;}
        var toes=new ArrayList<Mouth>(mouths);
        toes.sort(Comparator.comparingLong(x->x.pos.asLong()));return new Shape(feed,List.copyOf(toes),Map.copyOf(cap),tips,overhead,reserved,spills);
    }
    record Column(int units,@Nullable Grain grain,boolean surveyed){}
    static Column column(ServerLevel l,BlockPos bed){
        if(!l.hasChunkAt(bed)||!(l.getBlockState(bed).getBlock() instanceof Apron))return new Column(0,null,false);
        int n=0;Grain a=null;
        for(int i=1;i<=LAYERS;i++){
            var s=l.getBlockState(bed.above(i));if(!(s.getBlock() instanceof Heap))return new Column(n,a,s.isAir());
            var g=s.getValue(Heap.GRAIN);if(a!=null&&g!=a)return new Column(n,a,false);
            a=g;int k=s.getValue(Heap.LAY);n+=k;if(k<COURSE)return new Column(n,a,true);
        }return new Column(n,a,true);
    }
    static boolean add(ServerLevel l,BlockPos bed,Column c,Grain grain){
        if(c.units>=COURSE*LAYERS||c.grain!=null&&c.grain!=grain)return false;
        var p=bed.above(1+c.units/COURSE);var s=l.getBlockState(p);int q=c.units%COURSE;
        if(q==0&&!s.isAir()||q>0&&(!(s.getBlock() instanceof Heap)||s.getValue(Heap.GRAIN)!=grain||s.getValue(Heap.LAY)!=q))return false;
        return l.setBlockAndUpdate(p,ContentRegistry.AGGREGATE_HEAP.get().defaultBlockState().setValue(Heap.GRAIN,grain).setValue(Heap.LAY,q+1));
    }
    static boolean take(ServerLevel l,BlockPos bed,Column c,Grain grain){
        if(c.units==0||c.grain!=grain)return false;var p=bed.above(1+(c.units-1)/COURSE);var s=l.getBlockState(p);
        int n=(c.units-1)%COURSE+1;if(!(s.getBlock() instanceof Heap)||s.getValue(Heap.GRAIN)!=grain||s.getValue(Heap.LAY)!=n)return false;
        return l.setBlockAndUpdate(p,n==1?Blocks.AIR.defaultBlockState():s.setValue(Heap.LAY,n-1));
    }
    static @Nullable ResourceHandler<ItemResource> port(ServerLevel l,Mouth m,boolean insert){
        var p=m.pos.relative(m.face);if(!PowerCableBlock.activePosition(l,p))return null;
        var box=l.getCapability(Capabilities.Item.BLOCK,p,m.face.getOpposite());return box!=null?box:BeltPortTransfer.at(l,p,m.face.getOpposite(),insert);
    }
    public static final class Ledger extends EnergyBuffer {
        private VoxelPlant.@Nullable Snapshot cached;
        private Shape shape=new Shape(null,List.of(),Map.of());
        private int cursor,spillCursor;
        final StockyardSlump slump=new StockyardSlump();
        public Ledger(BlockPos p,BlockState s){super(ContentRegistry.STOCKYARD_LEDGER.get(),p,s);}
        Shape shape(VoxelPlant.Snapshot g){if(cached!=g){shape=layout(g);cached=g;slump.rescan(shape);}return shape;}
        boolean supplied(ServerLevel l,int price){
            if(joules()<price){int pay=PowerCableBlock.transfer(l,worldPosition,null,price-joules(),FEED_J+TAKE_J,true);if(pay>0)store(joules()+pay);}
            return !isRemoved()&&joules()>=price;
        }
        /// The chute is open to the air. A low roof or a rock left in its
        /// vertical drop stops stacking without overwriting the obstruction.
        private boolean openDrop(ServerLevel l,Mouth m){
            int height=m.pos.getY()-m.bed.getY();
            for(int j=height;j>0;j--){var s=l.getBlockState(m.bed.above(j));if(!s.isAir()&&!(s.getBlock() instanceof Heap))return false;}
            return true;
        }
        record Site(BlockPos p,Column c){}
        private @Nullable Site landing(ServerLevel l,Shape sh,Grain grain,Mouth start){
            if(start==null||!openDrop(l,start))return null;
            // A grain may spread over a full crest, but never climb another
            // crest, cross a different material, or float over a missing deck.
            var q=new ArrayDeque<BlockPos>();var seen=new HashSet<BlockPos>();var surveyed=new HashMap<BlockPos,Column>();q.add(start.bed);seen.add(start.bed);Site best=null;
            while(!q.isEmpty()){
                var p=q.remove();var c=surveyed.computeIfAbsent(p,k->column(l,k));if(!c.surveyed||c.grain!=null&&c.grain!=grain)continue;
                int cap=sh.cap.getOrDefault(p,0);
                if(c.units<cap&&(best==null||c.units+ANGLE<best.c.units)){best=new Site(p,c);}
                for(int k=0;k<4;k++){var next=p.relative(SIDES[(k+cursor)&3]);if(!sh.cap.containsKey(next)||seen.contains(next))continue;
                    var v=surveyed.computeIfAbsent(next,k0->column(l,k0));if(!v.surveyed||v.grain!=null&&v.grain!=grain)continue;
                    if(c.units>=cap&&c.units>=v.units||c.units>=v.units+ANGLE){seen.add(next);q.add(next);}
                }
            }return best;
        }
        @Nullable Site lowerSite(ServerLevel l,Shape sh,YardCascade.Run r,Grain grain){
            return landing(l,sh,grain,new Mouth(r.lip().relative(r.dir()),r.dir(),r.lower()));}
        /// Reclaim at the toe. A remote island of material does not teleport
        /// through a bare apron: only a connected descending slope can slip.
        private @Nullable Site drawSite(ServerLevel l,Shape sh,Mouth mouth){
            var bed=mouth.bed;if(mouth.distance>0&&YardReclaimGallery.blocked(l,bed))return null;var actual=column(l,bed);
            if(actual.units>0)return new Site(bed,actual);
            if(!actual.surveyed)return null;
            Site from=null;for(var d:SIDES){var n=bed.relative(d);if(!sh.cap.containsKey(n)||YardReclaimGallery.blocked(l,n))continue;var c=column(l,n);
                if(c.units>=ANGLE&&(from==null||c.units>from.c.units))from=new Site(n,c);
            }return from;
        }
        private boolean reclaim(ServerLevel l,VoxelPlant.Snapshot g,Shape sh,Mouth m){
            if(SignalLanes.held(l,m.pos)||(m.distance==0?!openDrop(l,m):!(l.getBlockState(m.bed).getBlock() instanceof YardReclaimGallery)))return false;
            var site=drawSite(l,sh,m);if(site==null||site.c.grain==null)return false;var box=port(l,m,true);if(box==null)return false;
            var grain=site.c.grain;var item=grain.item();int fee=TAKE_J+m.distance*YardStackway.HAUL_J;
            // Don't nest an external grid transaction inside an item lock.
            // Failed acceptance leaves the physical pile, and any already
            // drawn charge, at the yard instead of silently losing either.
            try(var trial=Transaction.openRoot()){
                boolean room=false;for(int i=0;i<box.size()&&!room;i++)room=box.insert(i,item,1,trial)==1;
                if(!room)return false;
            }
            if(!supplied(l,fee)||VoxelPlant.read(l,worldPosition)!=g||SignalLanes.held(l,m.pos))return false;
            try(var tx=Transaction.openRoot()){
                boolean ok=false;for(int i=0;i<box.size()&&!ok;i++)ok=box.insert(i,item,1,tx)==1;
                if(!ok||!take(l,site.p,site.c,grain))return false;store(joules()-fee);tx.commit();return true;
            }
        }
        record Loading(Site site,int toll,@Nullable BlockPos tip){}
        private @Nullable Loading loadSite(ServerLevel l,Shape sh,Grain grain){
            if(!sh.overhead){var spot=landing(l,sh,grain,sh.feed);return spot==null?null:new Loading(spot,FEED_J,null);}
            boolean named=(sh.reserved & (1 << (grain.ordinal()+1)))!=0;
            for(var gate:sh.tips){if(gate.sample()!=(named?grain.ordinal()+1:0)||SignalLanes.held(l,gate.pos()))continue;
                var model=PowerCableBlock.loaded(l,gate.pos());if(model==null||!(model.getBlock() instanceof YardStackway.Spout)||model.getValue(YardStackway.Spout.SAMPLE)!=gate.sample())continue;
                var spot=landing(l,sh,grain,new Mouth(gate.pos().below(),Direction.DOWN,gate.bed()));
                if(spot!=null)return new Loading(spot,FEED_J+gate.steps()*YardStackway.HAUL_J,gate.pos());}
            return null;
        }
        private boolean stack(ServerLevel l,VoxelPlant.Snapshot g,Shape sh){
            var m=sh.feed;if(m==null)return false;var box=port(l,m,false);if(box==null)return false;var attempted=EnumSet.noneOf(Grain.class);
            for(int slot=0;slot<box.size();slot++){
                var item=box.getResource(slot);var grain=Grain.find(item);if(grain==null||!attempted.add(grain))continue;
                var load=loadSite(l,sh,grain);if(load==null)continue;
                // Check for actual material before an external power transfer;
                // do not run a nested third-party capability transaction while the item is reserved.
                try(var preview=Transaction.openRoot()){if(box.extract(slot,item,1,preview)!=1)continue;}
                if(!supplied(l,load.toll)||VoxelPlant.read(l,worldPosition)!=g)return false;
                try(var tx=Transaction.openRoot()){
                    if(box.extract(slot,item,1,tx)!=1||!add(l,load.site.p,load.site.c,grain))return false;
                    store(joules()-load.toll);tx.commit();
                }
                if(load.tip!=null)YardStackway.Spout.delivered(l,load.tip);return true;
            }return false;
        }
        boolean drive(ServerLevel l,VoxelPlant.Snapshot g){var sh=shape(g);if(sh.toes.isEmpty()&&sh.feed==null)return false;
            boolean worked=false;int n=sh.toes.size();for(int k=0;k<n&&!worked;k++)worked=reclaim(l,g,sh,sh.toes.get(Math.floorMod(cursor+k,n)));
            if(sh.feed!=null&&stack(l,g,sh))worked=true;if(worked)cursor=(cursor+1)&0x7fffffff;return worked;
        }
        Component read(ServerLevel l,VoxelPlant.Snapshot g){var s=shape(g);if(s.toes.isEmpty()&&s.feed==null)return text("alignment");
            int cap=0,n=0;for(var e:s.cap.entrySet()){cap+=e.getValue();n+=column(l,e.getKey()).units;}
            var ports=new HashSet<BlockPos>();for(var m:s.toes)ports.add(m.pos);return text(s.feed==null?"drain_only":s.toes.isEmpty()?"store_only":"report",n,cap,s.cap.size(),ports.size());}
    }
}
