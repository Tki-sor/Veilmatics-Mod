package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;

/// The belt itself chooses whether the open face delivers raw stock or picks up
/// finished parts. There is no input-only world direction or invisible factory-wide pocket.
public final class MachiningPortBlock extends VoxelPlantBlock implements ProcessBuffer.Host {
    public MachiningPortBlock(Properties p){super(p,"precision","stock_port",false);}
    @Override public int tankCapacity(){return 0;}
    private static int qty(ProcessBuffer b,MachinePorts.Role role,net.minecraft.world.item.Item item){
        return b==null || b.hatch==null?0:b.hatch.machiningTray(role).countItem(item);
    }
    @Override protected void tick(BlockState st,ServerLevel l,BlockPos pos,RandomSource rng){
        super.tick(st,l,pos,rng);var b=ProcessBuffer.get(l,pos,false);if(b==null)return;
        // A compact silhouette uses real counts; repeated network packets are
        // not needed while the stock or the blocked handoff remains unchanged.
        int blank=qty(b,FEED,IRON_BLANK.get()),strip=qty(b,REAGENT,COPPER_STRIP.get()),bearing=qty(b,PRODUCT,PRECISION_BEARING.get());
        int view=(blank==0?0:blank==1?1:2) | (strip==0?0:strip==1?1:2)<<2 | (bearing==0?0:16);
        if(qty(b,REAGENT,STEEL_PLATE.get())+qty(b,REAGENT,IRON_PLATE.get())>0)view|=32;
        if(qty(b,PRODUCT,FORMING_DIE_ITEM.get())>0)view|=64;
        ProcessBuffer.signal(l,pos,ProcessBuffer.IDLE,view,false);
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState st){
        var b=ProcessBuffer.get(l,p,false);
        int blanks=qty(b,FEED,IRON_BLANK.get()),strips=qty(b,REAGENT,COPPER_STRIP.get()),finished=qty(b,PRODUCT,PRECISION_BEARING.get());
        if(st.getValue(FORMED) && (qty(b,PRODUCT,FOUNDRY_TUYERE_ITEM.get())>0 ||
                (VoxelPlant.read(l,p).count("pipe_vise")>0 && qty(b,REAGENT,FLUID_PIPE_ITEM.get())>0 && (strips>0||blanks>0))))
            return Component.translatable("status.veilmatics.machining_port.jacket",blanks,qty(b,REAGENT,FLUID_PIPE_ITEM.get()),strips,qty(b,PRODUCT,FOUNDRY_TUYERE_ITEM.get()));
        if(st.getValue(FORMED) && qty(b,REAGENT,net.minecraft.world.item.Items.COPPER_INGOT)+qty(b,REAGENT,FLUID_PIPE_ITEM.get())+qty(b,REAGENT,CONTROL_CIRCUIT.get())+qty(b,PRODUCT,VESSEL_IMPELLER_ITEM.get())>0)
            return Component.translatable("status.veilmatics.machining_port.pump",qty(b,REAGENT,net.minecraft.world.item.Items.COPPER_INGOT),qty(b,REAGENT,FLUID_PIPE_ITEM.get()),qty(b,REAGENT,CONTROL_CIRCUIT.get()),qty(b,PRODUCT,VESSEL_IMPELLER_ITEM.get()));
        if(st.getValue(FORMED) && (qty(b,REAGENT,STEEL_PLATE.get())+qty(b,REAGENT,IRON_PLATE.get())+qty(b,REAGENT,SHAFT_ITEM.get())+qty(b,PRODUCT,FORMING_DIE_ITEM.get())>0))
            return Component.translatable("status.veilmatics.machining_port.mill",qty(b,REAGENT,STEEL_PLATE.get()),qty(b,REAGENT,IRON_PLATE.get()),qty(b,REAGENT,SHAFT_ITEM.get()),qty(b,PRODUCT,FORMING_DIE_ITEM.get()));
        return st.getValue(FORMED) ? Component.translatable("status.veilmatics.machining_port.cargo",blanks,strips,finished) : super.readStatus(l,p,st);
    }
    static boolean open(BlockState st,Direction face){
        return st.getBlock() instanceof MachiningPortBlock && st.getValue(FORMED) && !joined(st,face);
    }
    static boolean hasConveyorOut(ServerLevel l,BlockPos p,BlockState st){
        for(var face:Direction.Plane.HORIZONTAL)if(open(st,face)){
            var n=PowerCableBlock.loaded(l,p.relative(face));
            if(n!=null && n.getBlock() instanceof TransportBlock.Belt && n.getValue(TransportBlock.FACING)==face)return true;
        }
        return false;
    }
}
