package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.CrankTravel;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.Map;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// The end bell closes a straight rotor between a live steam crank and the
/// electrical bus. Nothing is consumed just because the crank is connected.
public final class AlternatorBlock extends Block implements EnergyBuffer.Host, PowerPlant, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LIT=BlockStateProperties.LIT;
    public static final int MAX_DRUMS=4, PAIR_W=1500, OUT_PER_TOOTH=CrankTravel.TOOTH_J*3/4;
    private static final Map<Direction,VoxelShape> BODY=Shapes.rotateHorizontal(Shapes.or(
            box(1,0,1,15,2,15),box(3,2,7,13,13,14),box(4,4,3,12,12,7),box(6,6,0,10,10,16)));
    public AlternatorBlock(Properties p){
        super(p.noOcclusion());registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(LIT,false));
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return BODY.get(s.getValue(FACING));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(FACING,LIT);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){
        var clicked=c.getClickedFace();
        return defaultBlockState().setValue(FACING,clicked.getAxis().isHorizontal()&&c.getLevel().getBlockState(c.getClickedPos().relative(clicked.getOpposite())).getBlock() instanceof RotorBedBlock
                ?clicked:c.getHorizontalDirection().getOpposite());
    }
    @Override protected BlockState rotate(BlockState s,Rotation r){return s.setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return s.setValue(FACING,m.mirror(s.getValue(FACING)));}
    @Override public int ratedW(){return MAX_DRUMS*PAIR_W;}
    @Override public int installedW(ServerLevel l,BlockPos p,BlockState s){return shaft(l,p,s).watts();}
    @Override public boolean steamDriven(){return true;}
    @Override public CoilBuffer newBlockEntity(BlockPos p,BlockState s){return new CoilBuffer(p,s);}
    public record Train(int drums,int poles,int pairs,@Nullable BlockPos crank){
        int watts(){return crank==null?0:Math.min(MAX_DRUMS,pairs)*PAIR_W;}
    }
    private static boolean pole(Level l,BlockPos drum,Direction face){
        var s=PowerCableBlock.loaded(l,drum.relative(face));
        return s!=null && s.getBlock() instanceof FieldCoilBlock && s.getValue(FieldCoilBlock.FACING)==face.getOpposite();
    }
    static Train shaft(ServerLevel l,BlockPos p,BlockState head){
        var front=head.getValue(FACING);var back=front.getOpposite();var side=front.getClockWise();
        int n=0,poles=0,pairs=0;
        for(int distance=1;distance<=MAX_DRUMS+1;distance++){
            var at=p.relative(back,distance);var s=PowerCableBlock.loaded(l,at);
            if(s==null)break;
            if(s.getBlock() instanceof SteamEngineBlock && n>0 && SteamEngineBlock.output(l,at,s)==front)
                return new Train(n,poles,pairs,at);
            if(distance>MAX_DRUMS||!(s.getBlock() instanceof RotorBedBlock)||s.getValue(RotorBedBlock.FACING).getAxis()!=front.getAxis())break;
            n++;
            boolean a=pole(l,at,side),b=pole(l,at,side.getOpposite()),c=pole(l,at,Direction.UP),d=pole(l,at,Direction.DOWN);
            poles+=(a?1:0)+(b?1:0)+(c?1:0)+(d?1:0);
            pairs+=(a&&b?1:0)+(c&&d?1:0);
        }
        return new Train(n,poles,pairs,null);
    }
    @Override public int generate(ServerLevel l,BlockPos p,BlockState s,Direction output,int joules,boolean exact,boolean commit){
        if(!(TransportBlockEntity.present(l,p) instanceof CoilBuffer buffer)||buffer.busy||joules<=0)return 0;
        var train=shaft(l,p,s);if(train.watts()==0)return 0;
        int quoted=Math.min(joules,train.watts()/2), credit=buffer.joules();
        if(exact&&quoted!=joules)return 0;
        int need=Math.ceilDiv(Math.max(0,quoted-credit),OUT_PER_TOOTH);var front=s.getValue(FACING);
        var crank=train.crank();
        if(need>0 && SteamEngineBlock.turn(l,crank,front,need,MechanicalPressBlock.DriveIntent.PREVIEW)!=MechanicalPressBlock.Drive.CRANK_READY){
            var engine=l.getBlockState(crank);
            int available=EnergyBuffer.storedJ(l,crank,engine)/CrankTravel.TOOTH_J;
            need=Math.min(need,available);
            if(need>0 && SteamEngineBlock.turn(l,crank,front,need,MechanicalPressBlock.DriveIntent.LOCAL)!=MechanicalPressBlock.Drive.CRANK_READY)need=0;
            quoted=Math.min(quoted,credit+need*OUT_PER_TOOTH);
        }
        if(quoted==0||exact&&quoted!=joules||!commit)return exact&&quoted!=joules?0:quoted;
        buffer.busy=true;
        try{
            if(need>0 && SteamEngineBlock.turn(l,crank,front,need,MechanicalPressBlock.DriveIntent.RUN)!=MechanicalPressBlock.Drive.CRANK_READY)return 0;
            buffer.store(credit+need*OUT_PER_TOOTH-quoted);
            buffer.paid(l,p,s,need);
            if(!s.getValue(LIT)&&l.getBlockState(p)==s){
                l.setBlock(p,s.setValue(LIT,true),Block.UPDATE_CLIENTS);
                l.scheduleTick(p,this,12);
            }
            return quoted;
        }finally{buffer.busy=false;}
    }
    public static final class CoilBuffer extends EnergyBuffer{
        boolean busy;long last=Long.MIN_VALUE;
        private int travel, phase, advertised, visible;
        private long sent=Long.MIN_VALUE, observed=Long.MIN_VALUE, changed;
        CoilBuffer(BlockPos p,BlockState s){super(p,s);}
        void paid(ServerLevel l,BlockPos p,BlockState s,int teeth){
            long now=l.getGameTime();
            phase=(phase+teeth)%1200;travel+=teeth;last=now;
            if(sent==Long.MIN_VALUE||now<sent||now-sent>=10){
                int rate=Math.min(20,travel);travel=0;sent=now;
                if(!s.getValue(LIT)||rate!=advertised||now-changed>=80){
                    changed=now;advertised=rate;l.sendBlockUpdated(p,s,s,Block.UPDATE_CLIENTS);
                }
            }
            setChanged();
        }
        public float turns(long now,float partial){
            if(!getBlockState().getValue(LIT)||advertised==0)return phase/10f;
            return phase/10f+(float)Math.clamp(now-changed+partial,0,80)*advertised/100f;
        }
        public int visibleDrums(Level world,Direction front,long now){
            if(observed!=Long.MIN_VALUE&&now>=observed&&now-observed<5)return visible;
            observed=now;visible=0;
            for(int i=1;i<=MAX_DRUMS;i++){
                var state=PowerCableBlock.loaded(world,worldPosition.relative(front.getOpposite(),i));
                if(state==null||!(state.getBlock() instanceof RotorBedBlock)||state.getValue(RotorBedBlock.FACING).getAxis()!=front.getAxis())break;
                visible++;
            }
            return visible;
        }
        @Override protected void saveAdditional(ValueOutput out){super.saveAdditional(out);out.putInt("turn",phase);}
        @Override protected void loadAdditional(ValueInput in){
            super.loadAdditional(in);phase=Math.clamp(in.getIntOr("turn",0),0,1199);
            advertised=Math.clamp(in.getIntOr("pace",0),0,20);changed=in.getLongOr("since",0);
        }
        @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
        @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries){
            var n=new CompoundTag();n.putInt("joules",joules());n.putInt("turn",phase);n.putInt("pace",advertised);n.putLong("since",changed);return n;
        }
    }
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource random){
        if(!s.getValue(LIT))return;
        var entity=TransportBlockEntity.present(l,p);long now=l.getGameTime();
        if(entity instanceof CoilBuffer b && b.last!=Long.MIN_VALUE && now>=b.last && now-b.last<12)l.scheduleTick(p,this,(int)(12-(now-b.last)));
        else {if(entity instanceof CoilBuffer b){b.advertised=0;b.travel=0;b.sent=Long.MIN_VALUE;} l.setBlock(p,s.setValue(LIT,false),Block.UPDATE_CLIENTS);}
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState s,ServerLevel l,BlockPos p,boolean moved){MachinePorts.removed(l,p);}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var t=shaft(l,p,s);
        return Component.translatable("status.veilmatics.alternator."+(t.crank()==null?"shaft":t.pairs()==0?"poles":"rated"),t.drums(),t.pairs(),t.poles(),EngineeringUnits.power(t.watts()),EngineeringUnits.power(PowerCircuit.actualW(l,p)));
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player who,BlockHitResult hit){
        if(l instanceof ServerLevel world && who instanceof ServerPlayer player){
            if(!player.isSecondaryUseActive()&&MachinePortsMenu.open(player,p))return InteractionResult.SUCCESS;
            player.sendOverlayMessage(readStatus(world,p,s));
        }
        return InteractionResult.SUCCESS;
    }
}
