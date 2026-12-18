package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.SeismicSection.word;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// A portable survey is cheaper than building a whole pit on an unknown seam.
/// Mast height and grounded pickup spacing both matter; independent shots from
/// different ends of an irregular frame can be retained as separate paper maps.
public final class SeismicArray extends VoxelPlantBlock implements ProcessBuffer.Host,PowerInlet {
    static final String FAMILY="seismic_line", SOURCE="impact", SENSOR="pickup", TABLE="recorder";
    public static final EnumProperty<Direction> FACE=BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty STRUCK=BooleanProperty.create("struck");
    private static final VoxelShape TABLE_BOX=Shapes.or(box(2,0,3,14,1,13),box(1.2,1,2.5,14.8,5.4,13.5),box(2,5.4,3,14,8.1,13));
    private static final VoxelShape HAMMER_BOX=Shapes.or(box(1,0,1,15,3,15),box(2,3,5,5,15,11),box(11,3,5,14,15,11),box(5,5,5,11,13,11));
    private static final VoxelShape SENSOR_BOX=Shapes.or(box(2,0,2,14,1.6,14),box(5,1.6,5,11,8.3,11));
    private static final int STEP_J=400;
    public SeismicArray(Properties p){super(p,FAMILY,TABLE,true);registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH));}
    @Override public int tankCapacity(){return 0;}
    @Override public boolean acceptsPower(BlockState s,Direction face){return face==null||!joined(s,face);}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACE);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getHorizontalDirection().getOpposite());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return TABLE_BOX;}
    @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACE),word("paper"));}
    static boolean solidGround(ServerLevel l,BlockPos p){
        var g=PowerCableBlock.loaded(l,p.below());return g!=null&&(GeologicSamplerItem.rock(g)||g.is(BlockTags.DIRT)||g.is(BlockTags.SAND)
                ||g.is(Blocks.GRAVEL)||g.is(Blocks.CLAY))&&g.isFaceSturdy(l,p.below(),Direction.UP);
    }
    record Stroke(BlockPos pos,int height,List<BlockPos> pickups){
        int price(){return 2000*height;}
        List<SeismicSection.Beam> beams(ServerLevel l){
            if(!solidGround(l,pos))return List.of();
            var live=new ArrayList<BlockPos>();for(var p:pickups)if(solidGround(l,p))live.add(p);
            return SeismicSection.beams(pos,live,height);
        }
        List<SeismicSection.Beam> thermal(ServerLevel l){
            var tips=new ArrayList<BlockPos>();for(var p:pickups){
                if(!solidGround(l,p))continue;var rock=PowerCableBlock.loaded(l,p.below());
                var tip=PowerCableBlock.loaded(l,p.below(2));
                if(rock!=null&&GeologicSamplerItem.rock(rock)&&tip!=null&&tip.getBlock() instanceof GeothermalWell.Member m
                        &&m.role().equals(GeothermalWell.ROCK)&&GeothermalWell.contact(l,p.below(2))>=2)tips.add(p);
            }
            return SeismicSection.beams(pos,tips,height);
        }
    }
    record Layout(VoxelPlant.Snapshot survey,List<Stroke> strokes){}
    private static final Map<ProcessBuffer,Layout> CACHE=new WeakHashMap<>();
    static Layout layout(VoxelPlant.Snapshot s){
        var sources=new ArrayList<BlockPos>();var receivers=new ArrayList<BlockPos>();
        for(var part:s.parts().values()){if(part.role().equals(SOURCE))sources.add(part.pos());else if(part.role().equals(SENSOR))receivers.add(part.pos());}
        var result=new ArrayList<Stroke>();var sensors=List.copyOf(receivers);
        for(var pos:sources){
            int h=0;for(int i=1;i<=SeismicSection.BANDS;i++){var q=s.parts().get(pos.above(i));if(q==null||!q.role().equals("frame"))break;h++;}
            if(h>0&&!SeismicSection.beams(pos,sensors,h).isEmpty())result.add(new Stroke(pos,h,sensors));
        }
        result.sort(Comparator.comparingInt(Stroke::height).reversed().thenComparing(Stroke::pos));return new Layout(s,List.copyOf(result));
    }
    static Layout layout(ProcessBuffer b,VoxelPlant.Snapshot s){
        var found=CACHE.get(b);if(found==null||found.survey!=s){found=layout(s);CACHE.put(b,found);}return found;
    }
    @Override protected boolean accepts(VoxelPlant.Snapshot s){return !layout(s).strokes.isEmpty();}
    @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return accepts(s)?null:word("build");}
    static final class Run {
        @Nullable BlockPos armed;
        SeismicSection.@Nullable Record sheet;
        void save(ValueOutput o){
            if(armed!=null)o.putLong("line_stamp",armed.asLong());
            if(sheet!=null)o.store("seismic_profile",CompoundTag.CODEC,sheet.encode());
        }
        static @Nullable Run load(ValueInput i){
            var run=new Run();run.armed=i.getLong("line_stamp").map(BlockPos::of).orElse(null);
            run.sheet=i.read("seismic_profile",CompoundTag.CODEC).map(SeismicSection.Record::decode).orElse(null);
            return run.armed==null&&run.sheet==null?null:run;
        }
    }
    private static @Nullable Stroke find(ProcessBuffer b,VoxelPlant.Snapshot s,@Nullable BlockPos at){
        var list=layout(b,s).strokes;if(at==null)return list.isEmpty()?null:list.getFirst();
        for(var p:list)if(p.pos.equals(at))return p;return null;
    }
    static Component arm(ServerLevel l,VoxelPlant.Snapshot s,@Nullable BlockPos at){
        if(!s.formed()||s.core()==null)return word("build");if(l.dimension()!=Level.OVERWORLD)return word("other_world");
        var b=ProcessBuffer.get(l,s.core(),false);if(b==null)return word("build");
        var strike=find(b,s,at);if(strike==null)return word("build");var beams=strike.beams(l);if(beams.isEmpty())return word("ground");
        var run=b.seismic==null?new Run():b.seismic;
        if(run.armed!=null&&!run.armed.equals(strike.pos))return word("already");
        b.seismic=run;run.armed=strike.pos;b.setChanged();l.scheduleTick(s.core(),l.getBlockState(s.core()).getBlock(),1);
        return word("charge",beams.size(),b.joules(),strike.price());
    }
    @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){
        var b=ProcessBuffer.get(l,p,false);if(s.formed()&&b!=null&&b.seismic!=null&&b.seismic.armed!=null)l.scheduleTick(p,this,1);
    }
    @Override protected void tick(BlockState state,ServerLevel l,BlockPos p,RandomSource random){
        var b=ProcessBuffer.get(l,p,false);if(b==null||b.seismic==null||b.seismic.armed==null)return;
        var s=VoxelPlant.read(l,p);if(!s.formed()||!p.equals(s.core()))return;
        l.scheduleTick(p,this,10);if(SignalLanes.held(l,p))return;var shot=find(b,s,b.seismic.armed);
        if(shot==null||SignalLanes.held(l,shot.pos)||l.dimension()!=Level.OVERWORLD)return;
        var beams=shot.beams(l);if(beams.isEmpty())return;int ask=Math.min(STEP_J,shot.price()-b.joules());
        if(ask>0){int have=PowerCableBlock.transfer(l,p,null,ask,STEP_J,true);if(have>0)b.store(b.joules()+have);}
        if(b.joules()<shot.price()||b.isRemoved()||VoxelPlant.read(l,p)!=s)return;
        var record=SeismicSection.sound(l,shot.pos,beams);if(record==null)return;
        var heat=ThermalSection.sample(l,shot.pos,shot.thermal(l));
        b.store(b.joules()-shot.price());b.seismic.sheet=heat.isEmpty()?record:new SeismicSection.Record(record.originX(),record.originZ(),record.world(),record.echoes(),heat);b.seismic.armed=null;b.setChanged();
        var h=l.getBlockState(shot.pos);if(h.getBlock() instanceof Hammer){
            l.setBlock(shot.pos,h.setValue(STRUCK,true),Block.UPDATE_CLIENTS);l.scheduleTick(shot.pos,h.getBlock(),5);
            l.playSound(null,shot.pos,SoundEvents.PISTON_CONTRACT,SoundSource.BLOCKS,.7f,.67f);
        }
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState state){
        var s=VoxelPlant.read(l,p);var b=ProcessBuffer.get(l,p,false);
        if(b!=null&&b.seismic!=null&&b.seismic.armed!=null){
            var shot=s.formed()?find(b,s,b.seismic.armed):null;
            if(shot==null)return word("detached",b.joules());var beams=shot.beams(l);if(beams.isEmpty())return word("ground");
            return word("charge",beams.size(),b.joules(),shot.price());
        }
        if(b!=null&&b.seismic!=null&&b.seismic.sheet!=null)return word("ready",b.seismic.sheet.echoes().size());
        return s.formed()?word("idle"):word("build");
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level world,BlockPos p,Player actor,BlockHitResult hit){
        if(!MachineHints.handsEmpty(actor))return InteractionResult.PASS;
        if(world instanceof ServerLevel l&&actor instanceof ServerPlayer user&&MachinePorts.permitted(user,l,p)){
            var b=ProcessBuffer.get(l,p,false);
            if(b!=null&&b.seismic!=null&&b.seismic.armed!=null&&user.isSecondaryUseActive()){
                b.seismic.armed=null;b.setChanged();user.sendOverlayMessage(word("cancel",b.joules()));
            }else user.sendOverlayMessage((b!=null&&b.seismic!=null&&(b.seismic.armed!=null||b.seismic.sheet!=null&&!user.isSecondaryUseActive()))
                    ?readStatus(l,p,s):arm(l,VoxelPlant.read(l,p),null));
        }return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useItemOn(ItemStack held,BlockState s,Level world,BlockPos p,Player actor,InteractionHand hand,BlockHitResult hit){
        if(!PaperCopy.plain(held))return super.useItemOn(held,s,world,p,actor,hand,hit);
        if(world instanceof ServerLevel l&&actor instanceof ServerPlayer user&&MachinePorts.permitted(user,l,p)){
            var b=ProcessBuffer.get(l,p,false);
            if(b==null||b.seismic==null||b.seismic.sheet==null){user.sendOverlayMessage(word("blank"));return InteractionResult.SUCCESS;}
            if(!PaperCopy.issue(user,hand,b.seismic.sheet.sheet()))user.sendOverlayMessage(word("full"));
            else user.sendOverlayMessage(word("copied"));
        }return InteractionResult.SUCCESS;
    }
    public static final class Hammer extends VoxelPlantBlock{
        public Hammer(Properties p){super(p,FAMILY,SOURCE,false);registerDefaultState(defaultBlockState().setValue(STRUCK,false));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(STRUCK);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return HAMMER_BOX;}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return false;}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(STRUCK,false);}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource rnd){if(s.getValue(STRUCK))l.setBlock(p,s.setValue(STRUCK,false),Block.UPDATE_CLIENTS);}
        @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player actor,BlockHitResult hit){
            if(!MachineHints.handsEmpty(actor))return InteractionResult.PASS;
            if(w instanceof ServerLevel l&&actor instanceof ServerPlayer user&&MachinePorts.permitted(user,l,p))
                user.sendOverlayMessage(arm(l,VoxelPlant.read(l,p),p));
            return InteractionResult.SUCCESS;
        }
    }
    public static final class Pickup extends VoxelPlantBlock{
        public Pickup(Properties p){super(p,FAMILY,SENSOR,false);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return SENSOR_BOX;}
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){return word(solidGround(l,p)?"anchored":"ground");}
    }
}
