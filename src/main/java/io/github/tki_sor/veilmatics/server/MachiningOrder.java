package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

/// A signed order asks for real finished cuts. It does not create trays, give
/// parts, debit an existing stockroom, or dispatch the same cut to two zones.
final class MachiningOrder {
    final KitDocketItem.Bill bill;
    private final int[] made;
    private int totalMade;
    private long clip;
    private MachiningOrder(KitDocketItem.Bill bill){this.bill=bill;made=new int[bill.rows().size()];}
    static boolean supported(KitOrder line){
        var item=line.item();return line.tool()==0&&(CenterLathe.job(item)>=0||item==PRECISION_BEARING.get()||item==FORMING_DIE_ITEM.get()
            ||item==VESSEL_IMPELLER_ITEM.get()||item==FOUNDRY_TUYERE_ITEM.get()||item==PORTAL_SPAR_ITEM.get()||item==LOADED_BEARING_PALLET.get()||item==BORE_EXCHANGER_ITEM.get()||item==SHORE_INTAKE_ITEM.get()||item==BULL_WHEEL_ITEM.get()&&TurnWork.forgedRing()!=net.minecraft.world.item.Items.AIR||item==ENGINE_CRANK_THROW_ITEM.get()||item!=net.minecraft.world.item.Items.AIR&&item==TurnWork.emitter());
    }
    int left(Item item){
        for(int i=0;i<made.length;i++)if(bill.rows().get(i).item()==item)return bill.rows().get(i).target()-made[i];
        return 0;
    }
    boolean complete(){return totalMade==bill.total();}
    int comparator(){return complete()?15:1+(int)(13L*totalMade/bill.total());}
    Component status(){
        var c=Component.translatable(complete()?"status.veilmatics.mill_order.done":"status.veilmatics.mill_order.running",totalMade,bill.total());
        for(int i=0;i<made.length;i++){
            var row=bill.rows().get(i);
            c.append("\n").append(Component.translatable("status.veilmatics.mill_order.line",row.item().getDefaultInstance().getHoverName(),made[i],row.target()));
        }
        return c;
    }
    void note(Item item){
        for(int i=0;i<made.length;i++)if(bill.rows().get(i).item()==item&&made[i]<bill.rows().get(i).target()){made[i]++;totalMade++;return;}
        throw new IllegalStateException("Machining receipt without an authorised output");
    }
    static Component mount(ProcessBuffer target,KitDocketItem.Bill bill,boolean repeat){
        for(var line:bill.rows())if(!supported(line))return Component.translatable("status.veilmatics.mill_order.other",line.item().getDefaultInstance().getHoverName());
        var old=target.machiningOrder;
        if(old!=null){
            if(old.bill.equals(bill) && (!repeat||!old.complete()))return old.status();
            if(!old.complete())return Component.translatable("status.veilmatics.mill_order.busy");
        }
        target.machiningOrder=new MachiningOrder(bill);changed(target);return target.machiningOrder.status();
    }
    /// A physical queue signs a separate run even when two sheets order the same thing.
    /// A busy bench is never cancelled by its rack. Retain the completed order as a
    /// quantity stop: an empty tray must not silently return the shop to continuous cutting.
    static boolean fromRack(ServerLevel l,ProcessBuffer target,KitDocketItem.Bill bill,long stamp){
        if(stamp==0||!VoxelPlant.read(l,target.getBlockPos()).formed()||!bill.rows().stream().allMatch(MachiningOrder::supported))
            return false;
        var old=target.machiningOrder;if(old!=null&&!old.complete())return false;
        var next=new MachiningOrder(bill);next.clip=stamp;target.machiningOrder=next;changed(target);return true;
    }
    boolean retains(long stamp){return stamp!=0&&clip==stamp&&!complete();}
    static void changed(ProcessBuffer target){
        target.setChanged();
        if(target.getLevel() instanceof ServerLevel l && !target.isRemoved())
            ComparatorOutput.update(l,target.getBlockPos(),target.getBlockState().getBlock());
    }
    static Component show(ServerLevel l,BlockPos p,Component normal){
        var buffer=ProcessBuffer.get(l,p,false);
        return buffer==null||buffer.machiningOrder==null?normal:normal.copy().append("\n").append(buffer.machiningOrder.status());
    }
    void save(ValueOutput out){
        out.store("shop_docket",KitDocketItem.Bill.CODEC,bill);
        if(clip!=0)out.putLong("shop_docket_clip",clip);
        for(int i=0;i<made.length;i++)if(made[i]>0)out.putInt("shop_issued_"+i,made[i]);
    }
    static @Nullable MachiningOrder load(ValueInput in){
        var bill=in.read("shop_docket",KitDocketItem.Bill.CODEC).orElse(null);
        if(bill==null||!bill.rows().stream().allMatch(MachiningOrder::supported))return null;
        var order=new MachiningOrder(bill);order.clip=in.getLongOr("shop_docket_clip",0);
        for(int i=0;i<order.made.length;i++){
            order.made[i]=Math.clamp(in.getIntOr("shop_issued_"+i,0),0,bill.rows().get(i).target());
            order.totalMade+=order.made[i];
        }
        return order;
    }
}
