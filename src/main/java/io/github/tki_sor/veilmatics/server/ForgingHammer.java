package io.github.tki_sor.veilmatics.server;
import io.github.tki_sor.veilmatics.simulation.CrankTravel;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/// Each heat owns its raw stock up to impact and its finished work from impact
/// to extraction. A stationary, jammed or unsupported hammer cannot forge by timer.
public final class ForgingHammer extends EnergyBuffer {
    private VoxelPlant.@Nullable Snapshot last;
    private ForgeFrame.@Nullable Frame frame;
    private ForgeRigging.@Nullable Layout rig;private int[] reeving=new int[0],crown=new int[0];private final int[] ropeCredit={0,0};private long pulls;
    long drumPulls(){return pulls;}
    public int[] ropes(){return reeving;} public int[] crown(){return crown;}
    private boolean busy, writeShape=true, struck;
    private int stock, credit, heat, totalFall, left;
    private long lastRun=Long.MIN_VALUE, heatUntil, hotUntil, spent, made;
    private int[] mass=new int[0];
    private @Nullable AABB bounds;
    // The client gets only changes of stroke, not twenty network samples a second.
    private long sample=Long.MIN_VALUE;
    private float height,previous;
    private int easing, showStock;
    ForgingHammer(BlockPos p,BlockState s){super(p,s);}
    void bind(ServerLevel l,VoxelPlant.Snapshot snap){
        if(snap==last)return;last=snap;frame=ForgeFrame.read(snap);
        int[] n=snap.formed()&&frame!=null?frame.pose():new int[0];
        rig=frame==null?null:ForgeRigging.plan(snap,frame);var ropes=rig==null?new int[0]:rig.pose(worldPosition);
        var roof=rig==null?new int[0]:rig.crown();
        if(Arrays.equals(n,mass)&&Arrays.equals(reeving,ropes)&&Arrays.equals(roof,crown))return;reeving=ropes;crown=roof;
        mass=n;bounds=null;writeShape=true;credit=heldEnergy();totalFall=left=0;
        if(frame!=null)credit=Math.min(credit,frame.blow());
        setChanged();pose(l,raised(),0);
    }
    public boolean falling(){return left>0;}
    private int heldEnergy(){
        if(left<=0||totalFall<=0)return credit;
        double elapsed=1.-(double)left/totalFall;
        return Math.max(0,(int)Math.floor(credit*(1.-elapsed*elapsed)));
    }
    public int[] weights(){return mass;}
    public int blank(){return showStock;}
    private float raised(){return frame==null?0:Math.min(1f,(float)credit/frame.blow());}
    public double position(long now,float partial){if(easing==0)return height;double t=Math.clamp((now-sample+partial)/easing,0.,1.);
        return previous+(height-previous)*(height<previous?t*t:t);}
    public AABB extent(){if(bounds!=null)return bounds;var a=new AABB(worldPosition);
        for(int j=0;j+1<crown.length;j+=2)a=a.minmax(new AABB(worldPosition.offset(crown[j],0,crown[j+1])));
        for(int j=0;j+3<reeving.length;j+=4){var top=worldPosition.offset(reeving[j],reeving[j+1],reeving[j+2]);a=a.minmax(new AABB(top)).minmax(new AABB(top.relative(Direction.from3DDataValue(reeving[j+3]))));}
        if(mass.length>=5)for(int i=2;i+2<mass.length;i+=4){var top=worldPosition.offset(mass[i],mass[i+1],mass[i+2]);a=a.minmax(new AABB(top)).minmax(new AABB(top.below(mass[0]+1)));}
        return bounds=a.inflate(.25);}
    int credit(){return credit;}long work(){return spent;}long products(){return made;}
    Component display(ServerLevel l,ForgeFrame.Frame f){String key=!f.clear(l)?"clear":f.ring()&&f.score()<6?"light":falling()?"drop":struck?"ready":stock!=0?"lift":"idle";
        if(rig!=null){if(rig.drum()==null)return Component.translatable(ForgeParts.KEY+"rope_fit");
            return Component.translatable(ForgeParts.KEY+"reeving",rig.mass(),rig.ratio(),rig.teeth(),f.blow(),ropeStatus(l,f,key));}
        return Component.translatable(ForgeParts.KEY+"read",f.weights().size(),f.lift(),f.blow(),Component.translatable(ForgeParts.KEY+key));}
    /// The source is queried without claiming work, and only when the player
    /// inspects a stopped job. In particular, a shop that has no raw material
    /// does not probe its motor just to redraw a tooltip.
    private Component ropeStatus(ServerLevel l,ForgeFrame.Frame f,String normal){
        String k=normal;
        if(rig!=null&&rig.drum()!=null){
            if(!rig.safe(l))k="rope_block";
            else if(SignalLanes.held(l,rig.drum())||SignalLanes.held(l,worldPosition))k="rope_held";
            else if(f.clear(l)&&!falling()&&!struck&&(!f.ring()||f.score()>=6)){
                int style=f.ring()?2:1;
                if(outgoing(l,f,style)==null&&!QuenchBath.offer(l,f.die().relative(f.out()),f.out().getOpposite(),style,0,null))k="rope_out";
                else if((stock!=0||charge(l,f,style)!=null)&&credit<f.blow()){
                    if(rig.teeth()>5)k="rope_torque";
                    else {
                        var sample=MechanicalPressBlock.gearFeed(l,rig.drum(),rig.feed(),rig.teeth(),MechanicalPressBlock.DriveIntent.PREVIEW);
                        if(sample==MechanicalPressBlock.Drive.NO_SHAFT||sample==MechanicalPressBlock.Drive.CRANK_AXIS||sample==MechanicalPressBlock.Drive.MISALIGNED)k="rope_shaft";
                        else if(!sample.running()){
                            boolean light=rig.teeth()>1&&MechanicalPressBlock.gearFeed(l,rig.drum(),rig.feed(),1,MechanicalPressBlock.DriveIntent.PREVIEW).running();
                            k=light?"rope_torque":"rope_supply";
                        }else k=stock==0?"rope_ready":"lift";
                    }
                }
            }
        }
        return Component.translatable(ForgeParts.KEY+k);
    }
    private void pose(ServerLevel l,float where,int ticks){previous=(float)position(l.getGameTime(),0);
        height=where;easing=ticks;sample=l.getGameTime();showStock=struck?-stock:stock;
        if(!isRemoved()){var s=getBlockState();l.sendBlockUpdated(worldPosition,s,s,Block.UPDATE_CLIENTS);}}
    private static Item product(int k){return k==2?FORGED_RING.get():STEPPED_SHAFT.get();}
    private static Item first(int k){return k==2?ROLLED_STEEL_SLEEVE.get():IRON_BLANK.get();}
    private static int count(int k){return k==2?1:2;}
    private static int gauge(int k){return k==2?2:1;}
    private static ElectricWorkshopBlock.@Nullable Batch outgoing(ServerLevel l,ForgeFrame.Frame f,int k){
        var p=f.die().relative(f.out());var b=MechanicalPressBlock.inventory(l,p);if(b==null)return null;
        var v=new ElectricWorkshopBlock.Batch(l);return v.sharedReserve(b,p,product(k),1)?v:null;
    }
    private record Heat(ElectricWorkshopBlock.Batch batch,Container box,BlockPos at,boolean firing){}
    private @Nullable Heat charge(ServerLevel l,ForgeFrame.Frame f,int k){
        var p=f.hearth().relative(f.inlet());var b=MechanicalPressBlock.inventory(l,p);if(b==null)return null;
        boolean fire=heatUntil<=l.getGameTime()||heat<gauge(k);var v=new ElectricWorkshopBlock.Batch(l);
        if(!v.sharedReserve(b,p,first(k),-count(k))||!v.sharedReserve(b,p,STEEL_PLATE.get(),-gauge(k)))return null;
        if(fire&&!v.sharedReserve(b,p,Items.CHARCOAL,-1)&&!v.sharedReserve(b,p,Items.COAL,-1))return null;
        return new Heat(v,b,p,fire);
    }
    private static int purchase(ServerLevel l,BlockPos p,Direction d,int need){
        if(need<1)return 0;int max=Math.min(3,need/CrankTravel.TOOTH_J);
        if(max>0){int teeth=MechanicalPressBlock.shopTeeth(l,p,d,max);if(teeth>0)return teeth*CrankTravel.TOOTH_J;}
        // Per five-tick work window. Preview and debit the same exposed power face.
        return PowerCableBlock.transfer(l,p,d,Math.min(500,need),2000,true);
    }
    void drive(ServerLevel l){
        if(busy||isRemoved()||lastRun==l.getGameTime())return;
        lastRun=l.getGameTime();busy=true;
        try{
            var body=VoxelPlant.read(l,worldPosition);bind(l,body);var f=frame;
            if(!body.formed()||f==null)return;
            if(struck){
                if(QuenchBath.offer(l,f.die().relative(f.out()),f.out().getOpposite(),stock,hotUntil,()->{stock=0;struck=false;made++;})){setChanged();pose(l,0,0);return;}
                var out=outgoing(l,f,stock);if(out!=null){stock=0;struck=false;made++;setChanged();out.release();pose(l,0,0);}return;}
            if(SignalLanes.held(l,worldPosition)||(stock!=0&&!f.clear(l))){
                if(left>0){credit=heldEnergy();left=totalFall=0;pose(l,raised(),0);setChanged();}return;
            }
            int k=stock==0?(f.ring()?2:1):stock;
            if((k==2)!=f.ring()||k==2&&f.score()<6)return;
            if(left>0){
                if(--left==0){credit=0;struck=true;hotUntil=l.getGameTime()+240+stock*80;pose(l,0,0);}setChanged();return;
            }
            if(outgoing(l,f,k)==null&&!QuenchBath.offer(l,f.die().relative(f.out()),f.out().getOpposite(),k,0,null))return;
            Heat raw=stock==0?charge(l,f,k):null;if(stock==0&&raw==null)return;
            if(raw!=null&&!f.clear(l))return;
            var before=raw==null?null:raw.batch.snapshot();var source=raw==null?null:TransportBlockEntity.present(l,raw.at);
            int need=Math.max(0,f.blow()-credit);
            if(need>0){
                var d=getBlockState().getValue(ForgeParts.Face.FACING);int moved=rig==null?purchase(l,worldPosition,d,need):ForgeRigging.pull(l,rig,need,ropeCredit);if(moved<=0)return;if(rig!=null)pulls+=ropeCredit[1];
                if(isRemoved()||TransportBlockEntity.present(l,worldPosition)!=this)return;
                credit+=moved;spent+=moved;setChanged();
            }
            if(VoxelPlant.read(l,worldPosition)!=body||SignalLanes.held(l,worldPosition))return;
            if(raw!=null){
                if(TransportBlockEntity.present(l,raw.at)!=source||!raw.batch.matches(before))return;
                raw=charge(l,f,k);if(raw==null)return;
                stock=k;int furnaceHeat=heatUntil<=l.getGameTime()?0:heat;heat=(raw.firing?Math.min(7,furnaceHeat+4):furnaceHeat)-gauge(k);
                if(raw.firing)heatUntil=l.getGameTime()+4800;
                setChanged();raw.batch.release();if(isRemoved()||VoxelPlant.read(l,worldPosition)!=body)return;
            }
            if(credit>=f.blow()){
                totalFall=left=4+Math.min(8,f.lift());previous=1;height=0;sample=l.getGameTime();easing=left;showStock=stock;setChanged();
                var s=getBlockState();l.sendBlockUpdated(worldPosition,s,s,Block.UPDATE_CLIENTS);
            }else pose(l,raised(),4);
        }finally{busy=false;}
    }
    @Override public void preRemoveSideEffects(BlockPos p,BlockState s){
        if(level instanceof ServerLevel l&&stock!=0){int k=stock;stock=0;
            if(struck)Block.popResource(l,p,new ItemStack(product(k)));
            else{Block.popResource(l,p,new ItemStack(first(k),count(k)));Block.popResource(l,p,new ItemStack(STEEL_PLATE.get(),gauge(k)));}
        }super.preRemoveSideEffects(p,s);
    }
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);o.putLong("forge_hot_until",hotUntil);o.putInt("forge_stock",stock);o.putBoolean("forge_struck",struck);
        o.putInt("forge_work",heldEnergy());o.putInt("forge_heat",heat);o.putLong("forge_until",heatUntil);
        o.putLong("drum_pulls",pulls);o.putInt("rope_paid",ropeCredit[0]);o.putLong("forge_spent",spent);o.putLong("forge_made",made);
        // An interrupted stroke is held up by the brake on reload, with its paid lift and hot stock intact.
    }
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);hotUntil=i.getLongOr("forge_hot_until",0);stock=Math.clamp(i.getIntOr("forge_stock",0),0,2);struck=stock!=0&&i.getBooleanOr("forge_struck",false);
        credit=Math.max(0,i.getIntOr("forge_work",0));heat=Math.clamp(i.getIntOr("forge_heat",0),0,7);heatUntil=i.getLongOr("forge_until",0);
        pulls=i.getLongOr("drum_pulls",0);ropeCredit[0]=Math.clamp(i.getIntOr("rope_paid",0),0,999);spent=i.getLongOr("forge_spent",0);made=i.getLongOr("forge_made",0);left=totalFall=0;}
    private CompoundTag sync(boolean shape){var n=new CompoundTag();n.putInt("blank",showStock);n.putFloat("height",height);n.putFloat("previous",previous);n.putLong("sample",sample);n.putInt("ease",easing);if(shape){n.putIntArray("tup",mass);n.putIntArray("reeving",reeving);n.putIntArray("crown",crown);}return n;}
    private void digest(ValueInput i){showStock=i.getIntOr("blank",0);height=i.getFloatOr("height",0);previous=i.getFloatOr("previous",0);sample=i.getLongOr("sample",0);easing=i.getIntOr("ease",0);
        i.getIntArray("crown").ifPresent(a->{if(a.length%2==0&&a.length<=4*VoxelPlant.PART_LIMIT){crown=a;bounds=null;}});
        i.getIntArray("reeving").ifPresent(a->{if(a.length%4==0&&a.length<=4+4*VoxelPlant.PART_LIMIT){reeving=a;bounds=null;}});
        i.getIntArray("tup").ifPresent(a->{if(a.length==0||a.length>=5&&(a.length-2)%4==0&&a.length<=2+VoxelPlant.PART_LIMIT*4){mass=a;bounds=null;}});}
    @Override public void onDataPacket(net.minecraft.network.Connection c,ValueInput i){digest(i);}
    @Override public void handleUpdateTag(ValueInput i){digest(i);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider r){return sync(true);}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this,(e,r)->{boolean s=writeShape;writeShape=false;return sync(s);});}
}
