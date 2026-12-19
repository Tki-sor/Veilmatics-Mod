package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.HobTravel;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.item.ItemStack;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import java.util.Map;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.*;

/// A common drive turns a gang of up to four arbors. Each occupied arbor
/// cuts a pair of blanks; neither the empty saddles nor a jam consume power.
public final class GearLatheBlock extends MineralMillBlock {
    public static final int WORK_J = 8000, CYCLE = 80, PAIR = 2;
    static final String KEY = "status.veilmatics.gear_lathe.";
    // Only the two real cast beds are occupied. The lifted tool envelope
    // belongs to the rear half; no part seals the empty quadrant at an elbow.
    static final VoxelShape COLUMN=Block.box(4.4,7,.44,11.6,15.58,3.25);
    static final VoxelShape SPINDLE=Block.box(2.5,5,.8,13.5,12.8,7.3);
    private static final Map<Direction,VoxelShape> BED=Shapes.rotateHorizontal(Shapes.or(
            Block.box(0,0,0,16,7.8,16),Block.box(.12,4,4.5,4.05,12.36,13.5),COLUMN,SPINDLE));

    public GearLatheBlock(BlockBehaviour.Properties properties) {
        super(properties, WORK_J, CYCLE, 0);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return BED.get(state.getValue(FACING));
    }

    @Override public int tankCapacity() { return 0; }
    @Override boolean accepts(Item material) { return material == ContentRegistry.STEEL_PLATE.get(); }
    @Override int feedCount() { return IndexingHeadBlock.MAX; }
    @Override Cuts cuts(BlockState state, Item material) {
        return new Cuts(1, ContentRegistry.STEEL_GEAR.get(), PAIR, null, 0);
    }
    @Override void delivered(ServerLevel level, int program) {}

    public static int rack(int program) { return program >>> 4 & 4095; }
    public static int seats(int program) { return IndexingHeadBlock.size(rack(program)); }
    public static int active(int program) { return Math.min(program & 7, seats(program)); }
    public static boolean delivered(int program) { return (program & 8) != 0; }
    public static int start(int program) { return program >>> 16 & 127; }

    private static int percent(int joules, int count) {
        return Math.clamp(joules * 100 / (Math.max(1, count) * WORK_J), 0, 100);
    }

    public static boolean loaded(int program,int slot) { return ((program >>> 23) & (1 << slot)) != 0; }

    private static int occupied(int original, int selected, int current) {
        int mask=0;
        for (int a=0;a<IndexingHeadBlock.size(original);a++)if ((selected&(1<<a))!=0)
            for (int b=0;b<IndexingHeadBlock.size(current);b++)
                if (IndexingHeadBlock.x(original,a)==IndexingHeadBlock.x(current,b)
                        && IndexingHeadBlock.z(original,a)==IndexingHeadBlock.z(current,b)) mask|=1<<b;
        return mask;
    }

    private static int readySeats(ServerLevel level,BlockPos pos,int rack,Direction main) {
        int free=0;
        for(int i=0;i<IndexingHeadBlock.size(rack);i++){
            BlockPos above=pos.offset(IndexingHeadBlock.x(rack,i),1,IndexingHeadBlock.z(rack,i));
            var face=i==0?main:ToolRackBlock.offset(rack,i).getOpposite();
            if(!blocked(level,above,face,PowerCableBlock.loaded(level,above)))free|=1<<i;
        }
        return free;
    }
    public static boolean blocked(Level world,BlockPos above,Direction facing,@Nullable BlockState roof) {
        return roof==null || !roof.isAir() && Shapes.joinIsNotEmpty(roof.getCollisionShape(world,above),
                HobTravel.OVERHEAD.get(facing),BooleanOp.AND);
    }
    private static int takeSeats(int mask,int count){
        int result=0;
        while(count-->0 && mask!=0){int next=Integer.lowestOneBit(mask);result|=next;mask^=next;}
        return result;
    }

    private static void show(ServerLevel level, BlockPos pos, MachinePorts ports, int mode, int rack,
                             int count, int mask, int before, int after, boolean paid, @Nullable Role fault) {
        int program = (mask << 23) | count | (paid ? 8 : 0) | (rack << 4) | (percent(before, count) << 16);
        ProcessBuffer.signal(level, pos, mode, program, false, CellEnvelope.outlets(ports, false),
                percent(after, count), fault);
    }

    private static boolean reserve(Batch draft, Container source, int count) {
        return draft.reserve(source, ContentRegistry.STEEL_PLATE.get(), -count);
    }

    private static boolean gears(Batch draft, BlockPos pos, BlockPos outlet, int count) {
        return draft.publish(pos, PRODUCT, outlet, ContentRegistry.STEEL_GEAR.get(), count * PAIR);
    }

    @Override
    void stroke(ServerLevel level, BlockPos pos, BlockState state, ProcessBuffer drive, MachinePorts ports) {
        int rack = IndexingHeadBlock.rack(level, pos);
        int width = IndexingHeadBlock.size(rack);
        int before = drive.joules();
        int count=drive.latheWidth;
        int eligibility=readySeats(level,pos,rack,state.getValue(FACING));
        int mask=occupied(drive.hobRack,drive.hobSlots,rack);
        var inlet=pos.relative(ports.side(FEED));
        var outlet=pos.relative(ports.side(PRODUCT));
        if (SignalLanes.held(level,pos)) {
            int progress=drive.hobCut ? count*WORK_J : before;
            show(level,pos,ports,PAUSED,rack,count,mask,progress,progress,false,null);
            return;
        }
        // No orphaned arbor can machine a blank. Release exactly the affected
        // unfinished stock once at its former mandrel. Already paid work stays
        // attached to its share; the other mandrels resume at the same fraction.
        if(count>0 && !drive.hobCut && Integer.bitCount(mask)<count) {
            int prior=count,selected=drive.hobSlots,oldRack=drive.hobRack;
            int remaining=occupied(rack,mask,oldRack);
            count=Integer.bitCount(remaining); drive.hobSlots=remaining;drive.latheWidth=count;
            if(count==0)drive.hobRack=0;
            int spent=(int)((long)before*(prior-count)/prior);
            if(spent>0)GridWork.spend(level,pos,state,spent);
            before=drive.joules();drive.setChanged();
            for(int i=0;i<IndexingHeadBlock.size(oldRack);i++)if(((selected&~remaining)&1<<i)!=0)
                Block.popResource(level,pos.offset(IndexingHeadBlock.x(oldRack,i),0,IndexingHeadBlock.z(oldRack,i)),new ItemStack(ContentRegistry.STEEL_PLATE.get()));
        }
        if (count==0) {
            if(eligibility==0){show(level,pos,ports,PAUSED,rack,0,0,0,0,false,null);return;}
            if (!ComparatorOutput.canNotify(level,inlet)) return;
            var source=WorkshopHatch.input(level,pos,FEED,inlet);
            Batch take=null;
            for (int n=Integer.bitCount(eligibility);source!=null&&n>0;n--) {
                var plan=new Batch(level);
                if (reserve(plan,source,n)) {take=plan;count=n;break;}
            }
            if (take==null) {
                show(level,pos,ports,NO_STOCK,rack,0,0,0,0,false,FEED);return;
            }
            if (!GridWork.available(level,pos,state,count*WORK_J,CYCLE)) {
                show(level,pos,ports,UNPOWERED,rack,0,0,0,0,false,POWER);return;
            }
            // The jaws take custody before notifying the incoming inventory.
            mask=takeSeats(eligibility,count);
            drive.latheWidth=count;drive.hobRack=rack;drive.hobSlots=mask;drive.hobCut=false;drive.setChanged();
            take.release();
            if (drive.isRemoved()||!ports.holds(level,pos,state)) return;
        }
        int cost=count*WORK_J;
        if (!drive.hobCut) {
            // A rearrangement may change traversal order. Never move a
            // loaded blank to a different coordinate, even after save/load.
            if ((eligibility&mask)!=mask || Integer.bitCount(mask)<count) {
                show(level,pos,ports,PAUSED,rack,count,mask,before,before,false,null);return;
            }
            var work=GridWork.advance(level,pos,state,cost,CYCLE);
            if (drive.isRemoved()||!ports.holds(level,pos,state)) return;
            int now=drive.joules();
            if (work!=GridWork.READY) {
                if(now>before)WorkshopMeter.observe(drive,level.getGameTime(),ContentRegistry.STEEL_GEAR.get(),0,true);
                show(level,pos,ports,now>before?RUNNING:UNPOWERED,rack,count,mask,before,now,false,now>before?null:POWER);
                return;
            }
            if (SignalLanes.held(level,pos)||IndexingHeadBlock.rack(level,pos)!=rack) return;
            drive.hobCut=true;drive.setChanged();
            GridWork.spend(level,pos,state,cost);
            if (drive.isRemoved())return;
        }
        // Already paid stock is real even while the receiving box is full;
        // retry only its delivery, never debit the grid or the plates twice.
        if (!ComparatorOutput.canNotify(level,outlet))return;
        var release=new Batch(level);drive.refused=null;
        if (!gears(release,pos,outlet,count)) {
            show(level,pos,ports,JAMMED,rack,count,mask,cost,cost,false,PRODUCT);return;
        }
        drive.latheWidth=0;drive.hobRack=0;drive.hobSlots=0;drive.hobCut=false;drive.setChanged();
        release.release();
        if (drive.isRemoved()||!ports.holds(level,pos,state))return;
        WorkshopMeter.observe(drive,level.getGameTime(),ContentRegistry.STEEL_GEAR.get(),count*PAIR,true);
        show(level,pos,ports,RUNNING,rack,count,mask,Math.max(before,7*cost/8),cost,true,null);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer actor) {
            var server=actor.level();int rack=IndexingHeadBlock.rack(server,pos);
            int seats=readySeats(server,pos,rack,state.getValue(FACING)), n=Integer.numberOfTrailingZeros(~seats);
            if(n<IndexingHeadBlock.size(rack))
                WorkshopClearanceMark.show(actor,pos.offset(IndexingHeadBlock.x(rack,n),1,IndexingHeadBlock.z(rack,n)));
            MachinePortsMenu.open(actor,pos);
        }
        return InteractionResult.SUCCESS;
    }

    static Component status(ServerLevel level, BlockPos pos) {
        var unit = ProcessBuffer.get(level, pos, false);
        int rack=IndexingHeadBlock.rack(level,pos),width=IndexingHeadBlock.size(rack);
        var hub=PowerCableBlock.loaded(level,pos);
        if(hub!=null && hub.getBlock() instanceof GearLatheBlock){
            int eligible=readySeats(level,pos,rack,hub.getValue(FACING));
            if(Integer.bitCount(eligible)<width){
                int seat=Integer.numberOfTrailingZeros(~eligible);
                var roof=pos.offset(IndexingHeadBlock.x(rack,seat),1,IndexingHeadBlock.z(rack,seat));
                return Component.translatable(KEY+"clearance",Integer.bitCount(eligible),width,roof.toShortString());
            }
        }
        int active = unit == null ? 0 : Math.min(width, active(unit.recipe()));
        int done = unit == null ? 0 : unit.assemblyTicks();
        return Component.translatable(KEY + "read", active, width, done);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return status(level, pos);
    }
}
