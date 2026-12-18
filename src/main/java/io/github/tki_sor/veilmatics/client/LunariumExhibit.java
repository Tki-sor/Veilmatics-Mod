package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.LunariumLayouts;
import io.github.tki_sor.veilmatics.server.LunariumPart;
import io.github.tki_sor.veilmatics.server.LunarTemperBlock;
import io.github.tki_sor.veilmatics.server.LunarGridTapBlock;
import io.github.tki_sor.veilmatics.server.LunarHeatReceiverBlock;
import io.github.tki_sor.veilmatics.server.ResonantEtchBlock;
import io.github.tki_sor.veilmatics.server.HeatBridgeBlock;
import io.github.tki_sor.veilmatics.server.AlloyFurnaceBlock;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/// A rotating view of two actual legal collector arrangements.
final class LunariumExhibit {
    private static final BooleanProperty[] SIDES={BlockStateProperties.DOWN,BlockStateProperties.UP,
            BlockStateProperties.NORTH,BlockStateProperties.SOUTH,BlockStateProperties.WEST,BlockStateProperties.EAST};
    private record Piece(BlockPos pos,BlockState block) {}
    private final List<Piece> shapes;
    private final boolean high, heating, engraving, charging;
    private final java.util.Map<BlockPos,Integer> bankOrder;
    private final int clearWindows, capacity;
    private final VesselRenderer.State socket=new VesselRenderer.State();
    private final DeckIcons stock=new DeckIcons(net.minecraft.client.Minecraft.getInstance().getItemModelResolver());

    LunariumExhibit(boolean high){this(high,false);}
    LunariumExhibit(boolean high,boolean forging) {this(high,forging,false);}
    LunariumExhibit(boolean high,boolean forging,boolean electrical) {this(high,forging,electrical,false);}
    LunariumExhibit(boolean high,boolean forging,boolean electrical,boolean heating) {
        this(high,forging,electrical,heating,false);
    }
    LunariumExhibit(boolean high,boolean forging,boolean electrical,boolean heating,boolean engraving) {
        this(high,forging,electrical,heating,engraving,false);
    }
    LunariumExhibit(boolean high,boolean forging,boolean electrical,boolean heating,boolean engraving,boolean folded) {
        this.high=high;
        this.heating=heating;
        this.engraving=engraving;
        this.charging=!forging&&!electrical&&!heating&&!engraving;
        var cells=folded?LunariumLayouts.foldedEngraving(high)
                :engraving?LunariumLayouts.engraving(high):LunariumLayouts.cells(high,high,forging,electrical,heating);
        var view=new ArrayList<Piece>();
        cells.forEach((p,state)-> {
            var body=state.setValue(VoxelPlantBlock.FORMED,true);
            for (var dir : Direction.values())
                body=body.setValue(SIDES[dir.get3DDataValue()],cells.containsKey(p.relative(dir)));
            view.add(new Piece(p,io.github.tki_sor.veilmatics.server.MillGantryFrame.dressed(body,"lunarium")));
        });
        shapes=List.copyOf(view);
        var banks=view.stream().filter(p->p.block.getBlock() instanceof LunariumPart.Bank).map(Piece::pos)
                .sorted(java.util.Comparator.comparingInt((BlockPos b)->b.getY()).thenComparingLong(b->b.asLong())).toList();
        var bands=new java.util.HashMap<BlockPos,Integer>();
        for(int n=0;n<banks.size();n++)bands.put(banks.get(n),n);
        bankOrder=java.util.Map.copyOf(bands);
        clearWindows=(int)view.stream().filter(p->p.block.getBlock() instanceof LunariumPart.Aperture
                && !cells.containsKey(p.pos.above())).count();
        capacity=(clearWindows+4*banks.size())*io.github.tki_sor.veilmatics.simulation.MoonCycle.CAPACITY;
    }

    ResearchScene.Layout layout() { return heating ? new ResearchScene.Layout(-35,30,7,5,5) : high ? new ResearchScene.Layout(-35,30,5,5,5)
            : new ResearchScene.Layout(-31,33,3,3,3); }

    BenchStand stand() { return new BenchStand(heating?7:high?5:3,high?5:3,high?-2.5:-1.5); }

    void draw(BenchRenderer.Canvas canvas,float tick) {
        float y=high?-2.5f:-1.5f;
        float x=engraving?(high?-2f:-1f):high?-1.5f:-.5f;
        // One buildable illustrative shift: accumulate under a clear night sky,
        // then charge from that reserve after the roof closes in daylight.
        final int dose=io.github.tki_sor.veilmatics.simulation.MoonCycle.CAPACITY;
        final int step=io.github.tki_sor.veilmatics.simulation.MoonCycle.STEP;
        final int nightTicks=step*Math.ceilDiv(capacity,Math.max(1,clearWindows));
        final int jobs=capacity/dose, discharge=step*2;
        float sim=tick%Math.max(1,nightTicks+jobs*discharge+step*2);
        boolean night=sim<nightTicks;int dayTick=(int)Math.max(0,sim-nightTicks),job=dayTick/discharge;
        float phase=sim-nightTicks-job*discharge;boolean cycle=!night&&job<jobs;
        int amount=night?Math.min(capacity,(int)sim/step*clearWindows):Math.max(0,capacity-Math.min(jobs,job+1)*dose);
        for (var p : shapes) {
            var state=p.block;
            if (state.getBlock() instanceof LunariumPart.Aperture)
                state=state.setValue(LunariumPart.Aperture.EXPOSED,charging?night:(tick%90)<60);
            if(charging&&state.getBlock() instanceof LunariumPart.Bank)
                state=state.setValue(LunariumPart.Bank.BAND,Math.clamp(Math.ceilDiv(amount-bankOrder.get(p.pos)*4*dose,dose),0,4));
            if(state.getBlock() instanceof LunarTemperBlock)
                state=state.setValue(LunarTemperBlock.HEAT,Math.min(4,(int)(tick%100)/14));
            if(state.getBlock() instanceof LunarGridTapBlock)
                state=state.setValue(LunarGridTapBlock.LIT,tick%80<45);
            if(state.getBlock() instanceof LunarHeatReceiverBlock)
                state=state.setValue(LunarHeatReceiverBlock.LIT,tick%100>74);
            if(state.getBlock() instanceof ResonantEtchBlock)
                state=state.setValue(ResonantEtchBlock.ACTIVE,tick%100>=24&&tick%100<72);
            float cx=p.pos.getX()+x,cy=p.pos.getY()+y+.5f;
            float cz=p.pos.getZ()-(engraving?(high?2:1):(high?1.5f:.5f));
            canvas.block(state,cx,cy,cz,1);
            if(state.getBlock() instanceof LunariumPart.Aperture){
                var pose=canvas.pose();pose.pushPose();pose.translate(cx,cy+.184,cz);
                float loop=tick%90;float opening=charging?(night?Math.clamp(sim/8,0,1):Math.clamp(1-(sim-nightTicks)/8,0,1))
                        :loop<8?loop/8:loop<54?1:Math.clamp((62-loop)/8,0,1);
                LunarChargingDisplay.crown(pose,canvas.out(),opening,net.minecraft.util.LightCoordsUtil.FULL_BRIGHT);pose.popPose();
            }else if(charging&&state.getBlock() instanceof LunariumPart.Socket){
                boolean inlet=state.is(ContentRegistry.LUNAR_FEED.get());
                boolean show=cycle&&(inlet?phase<8:phase>=8&&phase<15);
                socket.facing=state.getValue(LunariumPart.Socket.FACING);socket.vent=inlet;
                socket.time=show?(inlet?phase:phase-8):0;socket.recipe=show?(inlet?1:3):0;
                socket.lightCoords=net.minecraft.util.LightCoordsUtil.FULL_BRIGHT;
                socket.spare=show?stock.icon(inlet&&phase<4?ContentRegistry.MOON_CELL.get():ContentRegistry.CHARGED_MOON_CELL.get(),
                        net.minecraft.client.Minecraft.getInstance().level):null;
                var pose=canvas.pose();pose.pushPose();pose.translate(cx-.5,cy-.5,cz-.5);
                LunarChargingDisplay.socket(socket,pose,canvas.out());pose.popPose();
            }
        }
        if(heating){
            var bridge=ContentRegistry.HEAT_BRIDGE.get().defaultBlockState().setValue(HeatBridgeBlock.FACING,Direction.EAST)
                    .setValue(HeatBridgeBlock.HEAT,Math.min(4,(int)(tick%100)/20));
            canvas.block(bridge,x-2,y+.5,-1.5,1);
            canvas.block(ContentRegistry.ALLOY_FURNACE.get().defaultBlockState().setValue(AlloyFurnaceBlock.FACING,Direction.NORTH),
                    x-3,y+.5,-1.5,1);
        }
    }
}
