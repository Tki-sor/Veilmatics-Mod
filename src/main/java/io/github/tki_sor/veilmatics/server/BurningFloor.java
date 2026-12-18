package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.FiringTower.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.storage.*;
import org.jspecify.annotations.Nullable;

/// Reserve ingredients and fuel together. Exhaust heat may only be booked
/// against an actual second, waiting charge in a connected upper header.
final class BurningFloor {
    enum Kind {
        BRICK(Items.CLAY_BALL,Items.BRICK),STONE(Items.COBBLESTONE,Items.STONE),
        POLISHED(Items.STONE,Items.SMOOTH_STONE),CERAMIC(Items.CLAY,Items.TERRACOTTA),
        DEEPSLATE(Items.COBBLED_DEEPSLATE,Items.DEEPSLATE),BASALT(Items.BASALT,Items.SMOOTH_BASALT);
        final Item raw,out;Kind(Item i,Item o){raw=i;out=o;}
        static @Nullable Kind get(Item i){for(var k:values())if(k.raw==i)return k;return null;}
    }
    static final class Load {
        final Kind material;final int duration,preheat;int count,elapsed;
        Load(Kind k,int n,int heat,int elapsed,int duration){material=k;count=n;preheat=heat;this.elapsed=elapsed;this.duration=duration;}
        void save(ValueOutput out){out.putString("firing_load",material.name());out.putInt("firing_count",count);out.putInt("firing_preheat",preheat);out.putInt("firing_elapsed",elapsed);out.putInt("firing_period",duration);}
        static @Nullable Load read(ValueInput in){
            String id=in.getStringOr("firing_load","");if(id.isEmpty())return null;Kind k;
            try{k=Kind.valueOf(id);}catch(IllegalArgumentException ex){return null;}
            int n=in.getIntOr("firing_count",0),d=in.getIntOr("firing_period",0),e=in.getIntOr("firing_elapsed",-2),h=in.getIntOr("firing_preheat",0);
            if(n<1||n>16||d<50||d>120||e< -1||e>d||h<0||h>8)return null;
            return new Load(k,n,h,e,d);
        }
        void drop(ServerLevel l,BlockPos p){Block.popResource(l,p,new ItemStack(elapsed>=duration?material.out:material.raw,count));}
    }
    private record Stock(Container box,BlockPos at){}
    private static List<Stock> stocks(ServerLevel l,BlockPos machine,Direction[] faces,MachinePorts.Role role){
        var a=new ArrayList<Stock>();var tray=WorkshopHatch.reserve(l,machine,role);if(tray!=null)a.add(new Stock(tray,machine));
        for(var f:faces){var q=machine.relative(f);
            if(!PowerCableBlock.activePosition(l,q)||!ComparatorOutput.canNotify(l,q))continue;
            var bin=MechanicalPressBlock.inventory(l,q);if(bin!=null)a.add(new Stock(bin,q));
        }return a;
    }
    private static int plain(Stock s,Item item){
        int n=0;for(int i=0;i<s.box.getContainerSize();i++){var st=s.box.getItem(i);if(st.is(item)&&st.getComponentsPatch().isEmpty())n+=st.getCount();}return n;
    }
    private record Input(Kind kind,int quantity,ElectricWorkshopBlock.Batch tx){}
    private static @Nullable Input raw(ServerLevel l,Shaft shaft){
        var ports=new ArrayList<Direction>();if(exposed(l,shaft.bell(),shaft.intake(),BELL))ports.add(shaft.intake());
        if(exposed(l,shaft.bell(),Direction.UP,BELL))ports.add(Direction.UP);
        for(var s:stocks(l,shaft.bell(),ports.toArray(Direction[]::new),MachinePorts.Role.FEED)){
            for(int i=0;i<s.box.getContainerSize();i++){
                var st=s.box.getItem(i);var k=Kind.get(st.getItem());if(k==null||!st.getComponentsPatch().isEmpty())continue;
                int n=Math.min(shaft.capacity(),plain(s,k.raw));var tx=new ElectricWorkshopBlock.Batch(l);
                if(n>0&&tx.sharedReserve(s.box,s.at,k.raw,-n))return new Input(k,n,tx);
            }
        }return null;
    }
    private static int buyFuel(ServerLevel l,ProcessBuffer core,int units,ElectricWorkshopBlock.Batch bill){
        int credit=core.firingFuel,left=units-credit;if(left<=0)return -left;
        var own=core.getBlockPos();var face=core.getBlockState().getValue(FACE);
        if(!exposed(l,own,face,FIRE))return -1;

        for(var s:stocks(l,own,new Direction[]{face},MachinePorts.Role.FUEL)){
            for(var item:new Item[]{Items.CHARCOAL,Items.COAL,Items.DRIED_KELP_BLOCK}){
                int denomination=FiringTower.fuelUnits(item);int n=Math.min(Math.ceilDiv(units-credit,denomination),plain(s,item));if(n<=0)continue;
                if(!bill.sharedReserve(s.box,s.at,item,-n))return -1;
                credit+=denomination*n;if(credit>=units)return credit-units;
            }
        }return -1;
    }
    private static boolean eligible(ServerLevel l,FiringTower.Shaft shaft){return PowerCableBlock.activePosition(l,shaft.arch())&&PowerCableBlock.activePosition(l,shaft.bell())
        &&!SignalLanes.held(l,shaft.arch())&&!SignalLanes.held(l,shaft.bell());}
    // Returns either a regular inventory slot or a physically accepting belt.
    private record Path(MechanicalPressBlock.@Nullable SlotChange slot,@Nullable TransportBlockEntity belt,Direction direction,BlockPos target){}
    private static @Nullable Path path(ServerLevel l,Shaft shaft,Item out){
        var arch=shaft.arch();for(var f:new Direction[]{shaft.outlet(),Direction.DOWN}){
            if(!exposed(l,arch,f,DRAW))continue;var target=arch.relative(f);
            if(!PowerCableBlock.activePosition(l,target)||!ComparatorOutput.canNotify(l,target))continue;
            var bin=MechanicalPressBlock.inventory(l,target);
            if(bin!=null){var slot=MechanicalPressBlock.findOutput(bin,new ItemStack(out));
                if(slot!=null&&slot.canSetItem(l,target))return new Path(slot,null,f,target);}
            if(TransportBlockEntity.present(l,target) instanceof TransportBlockEntity belt&&belt.receiveFired(l,arch,f,new ItemStack(out),false))
                return new Path(null,belt,f,target);
        }return null;
    }
    private static boolean publish(ServerLevel l,Shaft shaft,ProcessBuffer holder){
        var job=holder.firingLoad;if(job==null||job.elapsed<job.duration)return false;
        var dest=path(l,shaft,job.material.out);if(dest==null)return false;
        // Debit before notifying synchronous neighbours of a new item. A
        // removed arch now drops only what it still physically contains.
        int previous=job.count;if(--job.count==0)holder.firingLoad=null;holder.setChanged();
        if(dest.slot!=null)dest.slot.apply();
        else if(dest.belt==null||!dest.belt.receiveFired(l,shaft.arch(),dest.direction,new ItemStack(job.material.out),true)){
            if(!holder.isRemoved()){job.count=previous;holder.firingLoad=job;holder.setChanged();}
            else Block.popResource(l,shaft.arch(),new ItemStack(job.material.out));
            return false;
        }return true;
    }
    private record Trial(ProcessBuffer holder,Load load,ElectricWorkshopBlock.Batch invoice,int fuel,KilnRecuperator.@Nullable Intake heat){}
    private static @Nullable Trial stage(ServerLevel l,ProcessBuffer core,Shaft shaft,boolean warming,int recovered){
        if(!eligible(l,shaft))return null;var b=ProcessBuffer.get(l,shaft.arch(),false);if(b==null||b.isRemoved())return null;
        var prev=b.firingLoad;Load next;ElectricWorkshopBlock.Batch bill;
        if(prev!=null){
            if(warming||prev.elapsed!=-1||prev.count>shaft.capacity())return null;
            if(path(l,shaft,prev.material.out)==null)return null;
            next=new Load(prev.material,prev.count,prev.preheat,0,shaft.cycle());bill=new ElectricWorkshopBlock.Batch(l);
        }else{
            var stock=raw(l,shaft);if(stock==null||path(l,shaft,stock.kind.out)==null)return null;
            int h=warming?Math.min(recovered,stock.quantity/2):0;if(warming&&h==0)return null;
            next=new Load(stock.kind,stock.quantity,h,warming?-1:0,shaft.cycle());bill=stock.tx;
        }
        KilnRecuperator.Intake intake=null;
        if(!warming && next.preheat<next.count/2){
            intake=KilnRecuperator.offer(l,FiringTower.geometry(core,VoxelPlant.read(l,core.getBlockPos())).dampers());
            if(intake!=null)next=new Load(next.material,next.count,next.preheat+intake.value(),next.elapsed,next.duration);
        }
        int fuel=warming?core.firingFuel:buyFuel(l,core,next.count-next.preheat,bill);
        if(fuel<0)return null;return new Trial(b,next,bill,fuel,intake);
    }
    private static boolean assign(ProcessBuffer core,Trial t){
        if(t==null||t.holder.isRemoved()||core.isRemoved())return false;
        if(!(core.getLevel() instanceof ServerLevel l) || t.heat!=null&&!t.heat.pay(l))return false;
        core.firingFuel=t.fuel;t.holder.firingLoad=t.load;core.setChanged();t.holder.setChanged();
        t.invoice.release();if(t.heat!=null)t.heat.notifyPaid(l);return true;
    }
    private static void light(ServerLevel l,Shaft shaft,boolean lit){
        for(var p:shaft.rings()){var s=PowerCableBlock.loaded(l,p);
            if(s!=null&&s.getBlock() instanceof Course&&s.getValue(LIT)!=lit)l.setBlock(p,s.setValue(LIT,lit),Block.UPDATE_CLIENTS);}
    }
    static void drive(ServerLevel l,BlockPos pos){
        var core=ProcessBuffer.get(l,pos,false);if(core==null||core.isRemoved())return;
        var s=VoxelPlant.read(l,pos);if(!s.formed()||!pos.equals(s.core()))return;
        var layout=FiringTower.geometry(core,s);var kilns=layout.banks();int n=kilns.size(),first=0;
        if(core.firingLast!=null)for(int i=0;i<n;i++)if(kilns.get(i).arch().equals(core.firingLast)){first=(i+1)%n;break;}
        Shaft burning=null;ProcessBuffer current=null;boolean pending=false,stop=SignalLanes.held(l,pos);
        for(var shaft:kilns){
            var bed=ProcessBuffer.get(l,shaft.arch(),false);if(bed==null)continue;var charge=bed.firingLoad;
            if(charge!=null&&charge.elapsed>=charge.duration){if(!stop&&eligible(l,shaft))publish(l,shaft,bed);pending|=bed.firingLoad!=null;}
            if(charge!=null&&charge.elapsed>=0&&charge.elapsed<charge.duration){if(burning==null){burning=shaft;current=bed;}else light(l,shaft,false);}
        }
        int delay=pending?5:30;
        if(burning!=null){
            var work=current.firingLoad;
            if(!stop&&eligible(l,burning)&&work.count<=burning.capacity()){
                light(l,burning,true);work.elapsed=Math.min(work.duration,work.elapsed+5);current.setChanged();delay=5;
                if(work.elapsed==work.duration){
                    light(l,burning,false);core.firingLast=burning.arch();core.setChanged();
                    int exhaust=work.count/2;
                    for(int j=0;j<n;j++){var next=kilns.get((first+j)%n);
                        if(next==burning||Collections.disjoint(burning.headers(),next.headers()))continue;
                        var preheated=stage(l,core,next,true,exhaust);
                        if(assign(core,preheated)){exhaust-=preheated.load.preheat;break;}
                    }
                    // Upper-charge preheat takes priority over drying. Unused
                    // heat leaves now; it is not banked for a later batch.
                    KilnDryingRack.exhaust(l,layout,burning,exhaust);
                    publish(l,burning,current);
                }
            }else light(l,burning,false);
        }else if(!stop){
            outer:for(int priority=0;priority<2;priority++)for(int j=0;j<n;j++){
                var next=kilns.get((first+j)%n);var bin=ProcessBuffer.get(l,next.arch(),false);if(bin==null)continue;
                if(priority==0!=(bin.firingLoad!=null&&bin.firingLoad.elapsed==-1))continue;
                var trial=stage(l,core,next,false,0);if(assign(core,trial)){light(l,next,true);delay=5;break outer;}
            }
        }
        if(!core.isRemoved()&&VoxelPlant.read(l,pos).formed())l.scheduleTick(pos,core.getBlockState().getBlock(),delay);
    }
    static Component readout(ServerLevel l,BlockPos pos){
        var shape=VoxelPlant.read(l,pos);if(!shape.formed()||shape.core()==null)return text("shape");
        var c=ProcessBuffer.get(l,shape.core(),false);if(c==null)return text("shape");var banks=FiringTower.geometry(c,shape).banks();
        boolean linked=false;for(var a:banks)for(var b:banks)if(a!=b&&!Collections.disjoint(a.headers(),b.headers()))linked=true;
        for(var shaft:banks){if(!pos.equals(shape.core())&&!pos.equals(shaft.arch())&&!pos.equals(shaft.bell())&&!shaft.rings().contains(pos))continue;
            var bin=ProcessBuffer.get(l,shaft.arch(),false);var load=bin==null?null:bin.firingLoad;
            if(load!=null)return text(load.elapsed==-1?"warm":load.elapsed>=load.duration?"out":"firing",load.count,new ItemStack(load.material.out).getHoverName(),load.preheat);
        }return text(linked?"paired":"solo",banks.size(),banks.stream().mapToInt(Shaft::capacity).sum(),c.firingFuel);
    }
    private BurningFloor(){}
}
