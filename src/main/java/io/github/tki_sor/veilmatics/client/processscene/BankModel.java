package io.github.tki_sor.veilmatics.client.processscene;

import static io.github.tki_sor.veilmatics.client.processscene.BenchMesh.*;

import io.github.tki_sor.veilmatics.server.CrystalBank;
import io.github.tki_sor.veilmatics.server.CrystalBank.Circuit;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.SteamMotion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;

/// The shell and conveyor turns come from the running game. Cut the drawing into
/// water, power or belt layers without losing the position of any machine.
record BankModel(CrystalBank bank, Circuit layer, BlockPos selected, double phase, long completedBatches) implements BenchRenderer.Subject {
    private static final double DECK = ConveyorMotion.DECK - .5;
    private static final Direction[] SIDES = Direction.values();

    static double offset(CrystalBank bank) { return bank.setup().stacked() ? 1 : -.34; }

    @Override public void submit(BenchRenderer.Canvas c) {
        double y0 = offset(bank);
        for (var part : bank.parts().values()) {
            if (layer != Circuit.CORE && part.circuit() != layer && part.circuit() != Circuit.CORE) continue;
            var at = part.at();
            double x = -at.getX(), y = at.getY()-y0, z = -at.getZ();
            var state = part.state();
            if (part.circuit() == Circuit.BELT) {
                c.belt(state, state.getValue(TransportBlock.FACING), bank.inlet(at), x, y, z);
            } else c.block(state, x, y, z, 1);
        }
        c.solid(m -> moving(m, y0));
    }

    private void moving(BenchMesh m, double y0) {
        // A wheel and a flywheel do not return to their starting angles on
        // every wafer. Carry the same timebase across consecutive batches.
        var across = m.alongX();
        double cycles = completedBatches + phase;
        boiler(across, y0, cycles);
        if (layer == Circuit.CORE || layer == Circuit.WATER) {
            for (var at : bank.pipes()) pipe(m, bank.parts().get(at).state(), -at.getX(), at.getY()-y0, -at.getZ());
            double turns = cycles * bank.setup().ticks() / ProcessWater.PUMP_TICKS;
            for (var at : bank.pumps()) source(m, across, -at.getX(), at.getY()-y0, -at.getZ(), turns);
            if (bank.setup().condense()) {
                m.block(AZURE, 0, -.36-y0, 1, .79, .14, .79);
                m.block(GLINT, 0, -.29-y0, 1, .77, .02, .77);
            }
        }
        if (layer == Circuit.CORE || layer == Circuit.POWER) {
            for (var at : bank.cables()) spark(m, at, y0);
        }
        double step = (double)bank.setup().ticks()/BeltTransfer.stepTicks(bank.setup().boosted());
        for (var at : bank.cells()) {
            double x = -at.getX(), y = at.getY()-y0, z = -at.getZ();
            if (layer == Circuit.CORE || layer == Circuit.BELT) {
                double travel = phase*step;
                if (travel < 1) m.ingot(COPPER, x, y+DECK, z-1.5+travel, 1.2);
                if (travel >= 2 && travel < 3) {
                    m.block(VIOLET, x, y+DECK+.12, z-3.5+travel, .21, .24, .17);
                    m.block(0xD0ABFF, x, y+DECK+.28, z-3.5+travel, .12, .08, .11);
                }
                if (travel < 2) {
                    m.block(BASE, x-.5-travel, y+DECK+.05, z, .39, .10, .39);
                    m.block(JADE, x-.5-travel, y+DECK+.12, z, .32, .05, .32);
                    m.block(VIOLET, x-.5-travel, y+DECK+.16, z, .19, .04, .19);
                }
                if (travel < 3) {
                    double turn = Math.min(1,travel)*Math.PI*.5;
                    double cx = x-.5*(1-Math.cos(turn))-Math.max(0,travel-1);
                    double cz = z+.5+.5*Math.sin(turn);
                    m.block(COPPER, cx, y+DECK+.10, cz, .27, .20, .25);
                    m.block(HOT, cx, y+DECK+.20, cz, .20, .05, .19);
                }
            }
            m.block(DEEP, x, y+.04, z, .72, .24, .72);
            m.block(mix(AZURE,GLINT,.3+.24*Math.cos(TAU*phase)), x, y+.18, z, .72, .04, .72);
            if (bank.setup().boosted()) m.block(VIOLET, x, y+.525, z, .28, .05, .28);
        }
        brackets(m, -selected.getX(), selected.getY()-y0, -selected.getZ(), JADE);
    }

    private void boiler(BenchMesh across, double y0, double cycles) {
        double spent = cycles * bank.setup().count() * Electrical.ELECTROLYSIS_J;
        double turn = SteamMotion.turns((float)((spent % Electrical.STEAM_BATCH_J) / Electrical.STEAM_BATCH_J));
        for (int sign=-1;sign<=1;sign+=2) {
            // Project both ends of BoilerWorks onto the existing shell's bearing seats.
            double bearing = sign*5.14/16;
            across.wheel(COPPER,-.25,-y0-.0625,bearing,.211,.167,.052);
            for (int i=0;i<6;i++) {
                across.spoke(i==0?GILT:EDGE,-.25,-y0-.0625,bearing,TAU*(turn+i/6.),.025,.172,.031,.045);
            }
            across.shaft(GILT,-.25,-y0-.0625,bearing,.042,.081);
            across.block(HOT,.25,-y0-.26,sign*.379,.323,.117,.018);
            for (int i=-2;i<=2;i++) {
                across.block(IRON,.25+i*.064,-y0-.26,sign*.396,.016,.149,.024);
            }
            across.block(AZURE,.25,-y0-.035,sign*.33,.08,.18,.048);
            across.block(GLINT,.25,-y0+.05,sign*.33,.082,.023,.049);
        }
    }

    private static void source(BenchMesh m, BenchMesh across, double x, double y, double z, double turns) {
        m.block(DEEP,x,y-.94,z,1,.85,1);
        m.block(AZURE,x,y-.52,z,.97,.04,.97);
        m.block(DEEP,x+2,y-.83,z,.94,.6,1.85);
        m.block(AZURE,x+2,y-.506,z,.94,.052,1.85);
        for (int i=0;i<3;i++) {
            m.block(GLINT,x+1.7+i*.2,y-.478,z+.65-1.3*((turns*4+i*.35)%1),.045,.014,.23);
        }

        // The same six spokes, twelve buckets and single pale tally paddle
        // as the working wheel. Local (u, v, w) maps to (w, v, -u).
        double hub = x+2;
        across.shaft(IRON,-z,y,hub,.109,.86);
        for (int sign=-1;sign<=1;sign+=2) {
            across.wheel(BRONZE,-z,y,hub+.137*sign,.351,.302,.048);
            across.shaft(COPPER,-z,y,hub+.166*sign,.146,.059);
        }
        for (int i=0;i<12;i++) {
            double theta=TAU*(i/12.+turns);
            if ((i&1)==0) across.spoke(COPPER,-z,y,hub,theta,.095,.437,.094,.24);
            across.spoke(i%2==0?0xBC8458:0xAB6D45,-z,y,hub,theta,.398,.484,.218,.35);
            across.spoke(i==0?GILT:0xD79E64,-z,y,hub,theta,.484,.49,.103,.353);
        }
    }

    private void pipe(BenchMesh m, BlockState state, double x, double y, double z) {
        double r = 3./16;
        for (var side : SIDES) {
            if (!state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side))) continue;
            int dx = -side.getStepX(), dy = side.getStepY(), dz = -side.getStepZ();
            m.block(AZURE,x+dx*.25,y+dy*.25,z+dz*.25,dx==0?r:.5,dy==0?r:.5,dz==0?r:.5);
        }
        if (state.getValue(FluidPipeBlock.SPAN)) {
            double p = phase-.5;
            if (state.getValue(PipeBlock.EAST)) m.block(GLINT,x-p,y,z,.15,.195,.195);
            else if (state.getValue(PipeBlock.UP)) m.block(GLINT,x,y+p,z,.195,.15,.195);
            else m.block(GLINT,x,y,z+Math.copySign(1,z)*(x>0?-p:p),.195,.195,.15);
        }
    }

    private void spark(BenchMesh m, BlockPos at, double y0) {
        double p = phase * (bank.setup().stacked() ? 9 : 10);
        int order = at.getX()-1+Math.abs(at.getZ())+at.getY();
        if (p >= order && p < order+1) {
            double dx = at.getZ() == 0 && at.getY() == 0 ? p-order-.5 : 0;
            double dz = at.getZ() == 0 ? 0 : Math.signum(at.getZ())*(p-order-.5);
            double dy = at.getY() != 0 && at.getZ()==0 ? p-order-.5 : 0;
            m.cube(GILT,-at.getX()-dx,at.getY()-y0+dy,-at.getZ()-dz,.20);
        }
    }

    static void brackets(BenchMesh m,double x,double y,double z,int ink) {
        for (int sx=-1;sx<=1;sx+=2) for (int sz=-1;sz<=1;sz+=2) {
            m.block(ink,x+.44*sx,y+.55,z+.56*sz,.29,.055,.045);
            m.block(ink,x+.56*sx,y+.55,z+.44*sz,.045,.055,.29);
            m.block(ink,x+.56*sx,y+.43,z+.56*sz,.045,.27,.045);
        }
    }
}
