package io.github.tki_sor.veilmatics.server;

import java.util.Map;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// Waste rock from one particular lift batch. The deposit ordinal, never the
/// machine clock, determines the grains in an ore skip. Redistributing a seam
/// among several shafts or banking ore at a different landing cannot mint fines.
public final class GangueScreen extends VoxelPlantBlock implements ProcessBuffer.Host {
    public static final EnumProperty<Direction> FACE=BlockStateProperties.HORIZONTAL_FACING;
    private static final int TRAY_LIMIT=1;
    private static final Map<Direction,VoxelShape> FORMS=Shapes.rotateHorizontal(Shapes.or(
            box(1,0,2,15,2,15),box(1,2,3,3,7.5,15),box(13,2,3,15,7.5,15),
            box(3,3,6,13,5.5,15),box(4,1,0,12,3.5,6)));
    public GangueScreen(Properties p){super(p,PitWorks.FAMILY,"ore_fines",false);registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH));}
    @Override public int tankCapacity(){return 0;}
    @Override protected boolean observesPlant(){return true;}
    @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){
        if(s.formed()){var b=ProcessBuffer.get(l,p,false);if(b!=null&&b.hatch!=null&&!b.hatch.tray(MachinePorts.Role.PRODUCT).isEmpty())l.scheduleTick(p,this,1);}
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return FORMS.get(s.getValue(FACE));}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getHorizontalDirection().getOpposite());}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACE);}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
    @Override protected boolean shapeChanged(BlockState old,BlockState next){return old.getValue(FACE)!=next.getValue(FACE);}
    @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACE),word("out"));}
    public record Seam(Item material,int stride,int offset) {
        /// Count crossovers in the *specific* half-open interval of paid ore units.
        int amount(DeepLodeReserves.Observation at,int units){
            int mined=at.lode().initialUnits()-at.remaining();
            return Math.floorDiv(mined+units+offset,stride)-Math.floorDiv(mined+offset,stride);
        }
    }
    public static Seam seam(long seed,DeepLodes ore){
        long packed=((long)ore.cellX()<<32)|Integer.toUnsignedLong(ore.cellZ());
        long x=seed^Long.rotateLeft(packed,21)^0x76f9e388ba89cd17L;
        x=(x^(x>>>30))*0xbf58476d1ce4e5b9L;x=(x^(x>>>27))*0x94d049bb133111ebL;x^=x>>>31;
        int kind=(int)Long.remainderUnsigned(x,3);
        // Fast iron deposits do not automatically mean rich accessory minerals.
        int stride=4+(int)((x>>>22)&3);
        return new Seam(switch(kind){case 0->Items.CALCITE;case 1->Items.QUARTZ;default->Items.REDSTONE;},stride,(int)Long.remainderUnsigned(x>>>32,stride));
    }
    static Component word(String k,Object...args){return Component.translatable("status.veilmatics.gangue."+k,args);}
    static Component survey(ServerLevel l,DeepLodes site){
        var s=seam(l.getSeed(),site);return word("assay",s.material().getDefaultInstance().getHoverName(),s.stride());
    }
    record Fines(ProcessBuffer bay,WorkshopHatch.Tray tray,Item grain,int before){
        boolean ready(){var held=tray.getItem(0);return !bay.isRemoved()&&before<TRAY_LIMIT&&held.getCount()==before&&(held.isEmpty()||held.is(grain));}
        void set(boolean publish){
            tray.setItem(0,publish?new ItemStack(grain,before+1):before==0?ItemStack.EMPTY:new ItemStack(grain,before));
        }
    }
    /// No screen or no grain in this lump: the original mine route is unchanged.
    record Parcel(boolean accepted,@Nullable Fines grain){}
    private static final Parcel NONE=new Parcel(true,null),FULL=new Parcel(false,null);
    static Parcel stage(ServerLevel l,VoxelPlant.Snapshot shell,BlockPos tip,DeepLodeReserves.Observation site,int count){
        var p=tip.below();var part=shell.parts().get(p);
        if(part==null||!(part.state().getBlock() instanceof GangueScreen))return NONE;
        var seam=seam(l.getSeed(),site.lode());if(seam.amount(site,count)==0)return NONE;
        if(!part.exposed(part.state().getValue(FACE))||SignalLanes.held(l,p))return FULL;
        var b=ProcessBuffer.get(l,p,false);if(b==null)return FULL;
        var tray=b.workshop().tray(MachinePorts.Role.PRODUCT);var work=new Fines(b,tray,seam.material(),tray.getItem(0).getCount());
        return work.ready()?new Parcel(true,work):FULL;
    }
    @Override protected void tick(BlockState s,ServerLevel level,BlockPos p,RandomSource random){
        super.tick(s,level,p,random);
        var b=ProcessBuffer.get(level,p,false);if(b==null||b.hatch==null)return;
        var tray=b.hatch.tray(MachinePorts.Role.PRODUCT);if(tray.isEmpty())return;
        var shape=VoxelPlant.read(level,p);var me=shape.parts().get(p);if(!shape.formed()||me==null)return;
        var face=s.getValue(FACE);var dest=p.relative(face);boolean sent=false;
        if(me.exposed(face)&&!SignalLanes.held(level,p)&&ComparatorOutput.canNotify(level,dest)){
            var one=tray.getItem(0).copyWithCount(1);
            if(TransportBlockEntity.present(level,dest) instanceof TransportBlockEntity belt){
                if(belt.getBlockState().is(io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.BELT.get())&&belt.getBlockState().getValue(TransportBlock.SLOPE)==TransportBlock.Slope.FLAT&&belt.receivePick(level,p,face,one,false)){
                    var paid=tray.removeItem(0,1);sent=belt.receivePick(level,p,face,paid,true);
                    if(!sent)tray.setItem(0,paid);
                }
            }else{
                var box=MechanicalPressBlock.inventory(level,dest);
                var tx=new ElectricWorkshopBlock.Batch(level);
                if(box!=null&&ComparatorOutput.canMarkChanged(level,dest,box)&&tx.sharedReserve(box,dest,one.getItem(),1)){
                    tray.removeItem(0,1);tx.release();sent=true;
                }
            }
        }
        if(!sent||!tray.isEmpty())level.scheduleTick(p,this,10);
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState state){
        var b=ProcessBuffer.get(l,p,false);if(b!=null&&b.hatch!=null&&!b.hatch.tray(MachinePorts.Role.PRODUCT).isEmpty())
            return word("waiting",b.hatch.tray(MachinePorts.Role.PRODUCT).getItem(0).getHoverName());
        var s=VoxelPlant.read(l,p);if(!s.formed())return s.message();
        var tip=s.parts().get(p.above());if(tip==null||!(tip.state().getBlock() instanceof PitWorks.Tippler))return word("fit");
        return word("ready");
    }
}
