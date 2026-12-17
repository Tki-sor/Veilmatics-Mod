package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.*;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.*;

import io.github.tki_sor.veilmatics.simulation.RainDeck;
import io.github.tki_sor.veilmatics.simulation.TowerHead;
import io.github.tki_sor.veilmatics.server.RainSurvey;
import io.github.tki_sor.veilmatics.client.process.ElectrolysisChamber;
import io.github.tki_sor.veilmatics.client.process.SteamTurbine;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CisternBalance;
import io.github.tki_sor.veilmatics.simulation.CondensingJacket;
import io.github.tki_sor.veilmatics.simulation.WetCurtain;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.ReserveValve;
import io.github.tki_sor.veilmatics.simulation.SteamMotion;
import io.github.tki_sor.veilmatics.simulation.StrokeDial;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/// Shop-floor instruments share their drawings with the recipe book, not its clock.
/// All quantities and tray contents come from the open menu. No world reads, JEI
/// classes, placeholder items, extrapolated production or screen-wide GUI scaling.
final class HydraulicBench {
    final SalvagePicker salvage = new SalvagePicker();
    private static final Identifier PUMP = texture("pump"), CELL = texture("electrolysis"), STEAM = texture("steam");
    private static final int STEEL = 0xFF466570, COPPER = 0xFFBE7142, BLUE = 0xFF267888, SHADOW = 0xFF0B141A;
    private static final int GLASS_TOP = 42, GLASS_BOTTOM = 138;
    private static final int X = InstrumentArea.INSET_X, Y = InstrumentArea.INSET_Y;
    private final RelayConsole relay = new RelayConsole();
    private final StrokeDial cell = new StrokeDial(Electrical.ELECTROLYSIS_J, 8);
    private final StrokeDial pump = new StrokeDial(Electrical.PUMP_J, 8);
    private final StrokeDial flywheel = new StrokeDial(Electrical.STEAM_BATCH_J, 10);
    private int mouseX, mouseY, previousRelease = -1;
    private double releasedAt = Double.NEGATIVE_INFINITY;
    private @Nullable List<Component> tip;

    static boolean supports(@Nullable PortStencil machine) {
        return machine == PortStencil.BUCKET_DOCK || machine == PortStencil.SAWMILL || machine == PortStencil.POLISHER || machine == PortStencil.CASTER || machine == PortStencil.LATHE || machine == PortStencil.MAGNET || machine == PortStencil.WIRE || machine == PortStencil.RETORT || machine == PortStencil.PLATING || machine == PortStencil.COPPICE || machine == PortStencil.PAN
                || machine == PortStencil.KILN || machine == PortStencil.REFLUX || machine == PortStencil.GLASS
                || machine == PortStencil.TANK || machine == PortStencil.PUMP || machine == PortStencil.RELAY
                || machine == PortStencil.CONDENSER || machine == PortStencil.THERMO
                || machine == PortStencil.HOIST || (machine == PortStencil.CRUSHER || machine == PortStencil.CRUSHER_ROLL) || machine == PortStencil.SALVAGE || machine == PortStencil.RIFFLE || machine == PortStencil.SWAGE || machine == PortStencil.BLAST
                || machine == PortStencil.ELECTROLYSIS || machine == PortStencil.STEAM;
    }

    static boolean overGauge(double x, double y) {
        return x >= 10 && x < 93 && y >= GLASS_TOP - 3 && y < GLASS_BOTTOM + 4;
    }

    static int markAt(double y) { return StrokeDial.setting(y,GLASS_TOP,GLASS_BOTTOM); }

    private static Component line(String token, Object... params) {
        return Component.translatable("machine_ports.veilmatics.gauge." + token,params);
    }

    private static Component lit(String text) { return Component.literal(text); }

    private boolean over(int x, int y, int w, int h) {
        return mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
    }

    void draw(GuiGraphicsExtractor g, MachinePortsMenu m, int left, int top, int preview) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var machine = m.machine();
        if (level == null || !supports(machine)) return;
        boolean reservoir = machine == PortStencil.TANK;
        int x = left + (reservoir ? 0 : X), y = top + (reservoir ? 0 : Y);
        mouseX = g.mouseX() - x;
        mouseY = g.mouseY() - y;
        tip = null;
        g.pose().pushMatrix();
        try {
            g.pose().translate(x, y);
            if (reservoir) {
                tank(g,m,preview);
            } else if (machine == PortStencil.CONDENSER || machine == PortStencil.THERMO) {
                tip = TwinWells.draw(g,m,mouseX,mouseY);
            } else {
                double now = level.getGameTime() + (double)mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
                boolean running = m.mode() == ProcessBuffer.RUNNING;
                if (machine == PortStencil.PAN) {
                    tip = PanGauge.draw(g, m, mouseX, mouseY);
                } else if (machine == PortStencil.CASTER) {
                    tip = CastingGauge.draw(g, m, mouseX, mouseY);
                } else if (machine == PortStencil.LATHE) {
                    tip = LatheGauge.draw(g, m, mouseX, mouseY);
                } else if (machine == PortStencil.SAWMILL) {
                    tip = TimberGauge.draw(g, m, mouseX, mouseY);
                } else if (machine == PortStencil.MAGNET) {
                    tip = MagnetGauge.draw(g, m, mouseX, mouseY);
                } else if (machine == PortStencil.WIRE) {
                    tip = WireGauge.draw(g, m, mouseX, mouseY, now);
                } else if (machine == PortStencil.KILN) {
                    tip = KilnGauge.draw(g, m, mouseX, mouseY);
                } else if (machine == PortStencil.BLAST) {
                    tip = BlastGauge.draw(g,m,mouseX,mouseY,now);
                } else if (machine == PortStencil.HOIST) {
                    tip = HoistGauge.draw(g,m,mouseX,mouseY);
                } else if (machine == PortStencil.SALVAGE) {
                    tip = SalvageGauge.draw(g, m, mouseX, mouseY, salvage);
                } else if ((machine == PortStencil.CRUSHER || machine == PortStencil.CRUSHER_ROLL)) {
                    tip = CrusherGauge.draw(g,m,mouseX,mouseY,now);
                } else if (machine == PortStencil.COPPICE) {
                    tip = CoppiceGauge.draw(g,m,mouseX,mouseY,now);
                } else if (machine == PortStencil.REFLUX) {
                    tip = RefluxGauge.draw(g,m,mouseX,mouseY,now);
                } else if (machine == PortStencil.GLASS) {
                    tip = GlassGauge.draw(g,m,mouseX,mouseY,now);
                } else if (machine == PortStencil.BUCKET_DOCK) {
                    tip = BucketGauge.draw(g,m,mouseX,mouseY,now);
                } else if (machine == PortStencil.POLISHER) {
                    tip = PolisherGauge.draw(g,m,mouseX,mouseY,now);
                } else if (machine == PortStencil.PLATING) {
                    tip = PlatingGauge.draw(g,m,mouseX,mouseY,now);
                } else if (machine == PortStencil.RETORT) {
                    tip = RetortGauge.draw(g,m,mouseX,mouseY);
                } else if (machine == PortStencil.RIFFLE) {
                    tip = RiffleGauge.draw(g,m,mouseX,mouseY,now);
                } else if (machine == PortStencil.SWAGE) {
                    tip = SwageGauge.draw(g,m,mouseX,mouseY,now);
                } else if (machine == PortStencil.RELAY) {
                    tip = relay.draw(g,m,mouseX,mouseY,now);
                } else {
                    if (machine == PortStencil.PUMP) river(g,m,running,now);
                    else if (machine == PortStencil.STEAM) boiler(g,m,running,now);
                    else bath(g,m,running,now);
                    lamp(g,m,machine);
                }
            }
        } finally {
            g.pose().popMatrix();
        }
        if (tip != null) g.setComponentTooltipForNextFrame(mc.font,tip,g.mouseX(),g.mouseY());
    }

    private static void lamp(GuiGraphicsExtractor g, MachinePortsMenu m, PortStencil machine) {
        int mode = m.mode();
        int color = mode == ProcessBuffer.RUNNING ? MINT : mode == ProcessBuffer.IDLE ? SILVER : RED;
        Component status = MachineRoleLabels.status(machine, mode, m.faultPort());
        g.fill(5,6,9,12,color);
        text(g,status,52,5,78,color);
    }

    private static void readout(GuiGraphicsExtractor g, String name, String data, int row, int ink) {
        text(g,line(name),133,row,59,SILVER);
        text(g,lit(data),199,row,68,ink);
    }

    /// North up. This shows drainage, not current rainfall: it stays useful
    /// at night, in dry weather, on a full tower and without the recipe book.
    private void apron(GuiGraphicsExtractor g, RainSurvey view) {
        var roof = view.plan();
        g.fill(87,24,101,38,SHADOW);
        g.fill(88,25,100,37,STEEL);
        g.fill(93,23,95,25,PAPER);
        for (int i = 0; i < RainDeck.AREA; ++i) {
            int x = 89 + 2 * (i % RainDeck.SIDE), y = 26 + 2 * (i / RainDeck.SIDE);
            boolean linked = (view.connected() & 1 << i) != 0;
            int ink = i == RainDeck.CENTER ? (roof.latched() ? RED : GOLD) : roof.missing(i) ? SHADOW
                    : !linked ? COPPER : roof.shaded(i) ? SILVER : WATER;
            g.fill(x,y,x+2,y+2,ink);
        }
        if (InstrumentArea.APRON.hit(mouseX,mouseY)) {
            int connected = Integer.bitCount(view.connected());
            tip = List.of(line("apron", connected, roof.installed()),
                    line("apron_loss", RainDeck.AREA - roof.installed(), connected - view.working()),
                    line(view.signal() ? "apron_signal" : roof.latched() ? "apron_shutter" : "apron_key"));
        }
    }

    private void tank(GuiGraphicsExtractor g, MachinePortsMenu m, int preview) {
        var water = m.waterMb();
        int courses = m.courses(), total = water + m.overheadMb(), capacity = TowerHead.capacity(courses);
        var valve = new ReserveValve(preview < 0 ? m.floorBuckets() : preview);
        var room = m.paused() ? 0 : valve.available(total);
        int cells = m.cisternSections(), backup = m.cisternMb();
        int combined = capacity + cells * CisternBalance.CELL_MB;
        int usable = room + (!m.paused() && valve.floorMb() < capacity ? backup : 0);
        var hot = new CondensingJacket(water,m.jacketHeatJ(),Integer.bitCount(m.jacketVentMask() & 63),m.jacketDucts());
        int cursor = GLASS_BOTTOM - valve.floorBuckets() * 6;
        int top = GLASS_BOTTOM - Math.ceilDiv(water * (GLASS_BOTTOM - GLASS_TOP), RESERVE_MB);
        int u = 18, v = 78, h = GLASS_BOTTOM;
        int amber = m.editable() ? GOLD : SILVER;
        int surfaceColor = m.paused() || room == 0 ? 0xFF6D97AA : WATER;
        // A cut glass tube with a brass float. The darker column is water that
        // cannot be drawn automatically, not empty space below the intake.
        var roof = m.roof();
        if (courses > 0 || roof != null) {
            // Course indicators are deliberately separate from the draggable
            // base. Floor and cooling capacity both belong to the jacket.
            text(g, m.editable() ? line("limit") : line("read_only"),32,28,43,amber);
            for (int i = 1; i <= courses; i++) {
                int x = 55 + 8 * (i - 1);
                int fill = Math.ceilDiv(TowerHead.slice(total, i) * 10, TowerHead.COURSE_MB);
                g.fill(x,24,x+7,38,SHADOW);
                g.fill(x+1,25,x+6,37,STEEL);
                g.fill(x+1,26,x+6,36,INK);
                if (fill > 0) {
                    g.fill(x+1,36-fill,x+6,36,BLUE);
                    g.fill(x+1,36-fill,x+6,37-fill,surfaceColor);
                    g.fill(x+2,36-fill,x+3,36,0x885EC9D5);
                }
                if (over(x,23,8,16)) tip = List.of(
                        line("course",i,volume(TowerHead.slice(total,i)),volume(TowerHead.COURSE_MB)),
                        line("tower",volume(total),volume(capacity),flow(TowerHead.rate(total))),
                        line("sump",volume(water),volume(RESERVE_MB)));
            }
            if (roof != null) apron(g,roof);
        } else text(g, m.editable() ? line("limit") : line("read_only"),51,28,80,amber);
        g.fill(u-3,GLASS_TOP-3,v+3,h+3,SHADOW);
        g.fill(u-2,GLASS_TOP-2,v+2,h+2,STEEL);
        g.fill(u,GLASS_TOP,v,h,INK);
        g.fill(u-1,GLASS_TOP-2,v+1,GLASS_TOP-1,SILVER);
        g.fill(u+3,GLASS_TOP,u+6,h,0xFF16313A);
        g.fill(v-6,GLASS_TOP,v-3,h,0xFF16313A);
        if (water > 0) {
            g.fill(u,top,v,h,0xFF224559);
            if (room > 0 && top < cursor) g.fill(u,top,v,cursor,BLUE);
            if (top+2 < h) g.fill(u,top+1,v,top+3,0xFF498A9E);
            g.fill(u,top,v,top+1,surfaceColor);
            g.fill(u+3,top,u+5,h,0x555EC9D5);
            g.fill(v-5,top,v-2,h,0x67152533);
        }
        for (int i = 0; i <= ReserveValve.STEPS; ++i) {
            int y = h - 6 * i;
            boolean major = i % 4 == 0;
            g.fill(v - (major ? 11 : 5),y,v,y+1,major ? SILVER : STEEL);
            if (major && Math.abs(cursor - y) > 5) text(g,lit(Integer.toString(i)),87,y-4,12,SILVER);
        }
        if (overGauge(mouseX,mouseY) && m.editable() && preview < 0) {
            int proposal = h - 6 * markAt(mouseY);
            for (int x = u; x < v; x += 6) g.fill(x,proposal,x+3,proposal+1,0xCCFFD29B);
        }
        g.fill(11,cursor-1,82,cursor+2,SHADOW);
        g.fill(12,cursor,82,cursor+1,amber);
        g.fill(9,cursor-3,17,cursor+4,SHADOW);
        g.fill(10,cursor-2,15,cursor+3,COPPER);
        g.fill(10,cursor-2,15,cursor,amber);
        g.fill(15,cursor-1,17,cursor+2,amber);
        text(g,lit(volume(valve.floorMb())),51,146,40,amber);
        if (overGauge(mouseX,mouseY)) {
            tip = courses == 0 ? List.of(line("fill",volume(water),volume(RESERVE_MB)),line("protect"),
                    m.editable() ? line("drag") : line("read_only"),line("manual")) : List.of(
                    line("tower",volume(total),volume(capacity),flow(TowerHead.rate(total))),
                    line("sump",volume(water),volume(RESERVE_MB)),line("protect"),
                    m.editable() ? line("drag") : line("read_only"),line("manual"));
        }

        int in = m.intakeMb(), out = m.deliveryMb();
        String mode = m.paused() ? "closed" : m.jacketSprayMask() != 0 ? "spraying" : out == 0 && in == 0 ? "standby"
                : in == out ? "topup" : in > out ? "filling" : "support";
        g.fill(102,29,236,46,SHADOW);
        text(g,line(mode),133,33,59,m.paused() ? RED : MINT);
        text(g,lit(courses == 0 && cells == 0 ? volume(water) : volume(total + backup) + "/" + volume(combined)),199,33,68,WATER);
        readout(g,"available",volume(usable),51,usable > 0 ? MINT : amber);
        readout(g,"intake",flow(in / 4.0),68,WATER);
        readout(g,"outflow",flow(out / 4.0),82,MINT);
        if (over(101,64,135,31)) tip = m.jacketMistMask() != 0
                ? List.of(line("admit"),line("flow4",volume(out)),mistBill(m),line("mist_paid"))
                : List.of(line("admit"),line("flow4",volume(out)));
        if (cells > 0) {
            for (int i = 0; i < cells; i++) {
                int x = 103 + 133 * i / cells, end = 102 + 133 * (i + 1) / cells;
                int stored = Math.clamp(backup - i * CisternBalance.CELL_MB, 0, CisternBalance.CELL_MB);
                g.fill(x,92,end,97,SHADOW);
                g.fill(x,96,end,97,STEEL);
                int bar = x + Math.ceilDiv((end - x) * stored, CisternBalance.CELL_MB);
                if (bar > x) {
                    g.fill(x,93,bar,96,BLUE);
                    g.fill(x,92,bar,93,WATER);
                }
            }
            if (over(101,91,135,8) || over(101,29,135,17)) tip = List.of(
                    line("cistern",cells,volume(backup),volume(combined - capacity)),
                    line("tower",volume(total),volume(capacity),flow(TowerHead.rate(total))),
                    line("cistern_mark",volume(CisternBalance.mark(capacity,valve.floorMb()))));
        }

        // Heat remains in the jacket after drawdown. Never clamp the numeric
        // reading to the new capacity: opening the shutters is still useful.
        g.fill(102,99,236,100,STEEL);
        readout(g,"heat",energy(hot.heatJ()),106,hot.heatJ() > hot.capacityJ() ? RED : GOLD);
        g.fill(107,119,232,124,SHADOW);
        int heat = Math.clamp(Math.round(123F * hot.heatJ() / Math.max(1,hot.capacityJ())), 0, 123);
        if (heat != 0) g.fill(108,120,108 + heat,123,hot.heatJ() > hot.capacityJ() ? RED : COPPER);
        for (int i = 0; i < 6; i++) {
            int q = 107 + i*11;
            boolean open = (m.jacketVentMask() & (1 << i)) != 0;
            g.fill(q,132,q+9,144,SHADOW);
            if ((m.jacketMistMask() & 1 << i) != 0) {
                boolean shut = (m.jacketClosedMask() & 1 << i) != 0;
                boolean paid = (m.jacketSprayMask() & 1 << i) != 0;
                boolean fast = (m.jacketFlushMask() & 1 << i) != 0;
                g.fill(q+1,133,q+8,135,shut ? RED : fast ? GOLD : COPPER);
                g.fill(q+1,141,q+8,143,shut ? STEEL : WATER);
                for (int x = q+2; x < q+8; x+=2)
                    g.fill(x,136,x+1,140,shut ? STEEL : paid ? MINT : BLUE);
                continue;
            }
            boolean fins = (m.jacketFinMask() & (1 << i)) != 0;
            for (int row = 0; row < 3; ++row) {
                if (fins) g.fill(q+1+row*3,133,q+2+row*3,143,hot.heatJ() == 0 ? COPPER : GOLD);
                else g.fill(q+1,133+row*4,q+8,135+row*4,open ? MINT : STEEL);
            }
        }
        boolean mist = m.jacketMistMask() != 0;
        boolean window = mist && m.jacketMeasured() && m.jacketReleasedJ() != 0;
        text(g,lit(power(window ? m.jacketReleasedJ()/4d : hot.rejectionW())),203,134,57,window ? WATER : SILVER);
        var note = !hot.primed() ? line("heat_low") : hot.rejectionW() == 0 ? line("heat_novent")
                : hot.waitTicks() > 0 ? line("hot",duration(hot.waitTicks()/20d))
                : line("heat_hold",hot.batchesReady());
        int spare = WetCurtain.spare(total,valve.floorMb());
        if (mist && hot.primed()) {
            if (m.jacketClosedMask() == m.jacketMistMask()) note = line("mist_closed");
            else if (spare == 0) note = line("mist_empty");
            else if (m.jacketWaterUsed() > 0)
                note = line(m.jacketMeasured() ? "mist_now" : "mist_warm",volume(m.jacketWaterUsed()));
            else note = line("mist_wait");
        }
        if ((!mist || m.jacketWaterUsed() == 0) && hot.primed()
                && m.regenerators() > 0 && hot.canAccept() && m.freePlates() > 0)
            note = line("capture", m.hotPlates(), m.regenerators() * 4);
        text(g, note,169,148,135,hot.waitTicks() > 0 ? GOLD : SILVER);
        if (over(102,100,134,62)) tip = List.of(line("heat_rack",energy(hot.heatJ()),energy(hot.capacityJ())),
                m.jacketFinMask() == 0 ? line("cooling",power(hot.rejectionW()))
                        : line("fins", hot.openFaces(), hot.ducts(), power(hot.rejectionW())),
                line("jacket",power(hot.continuousW())));
        if (mist && over(102,100,134,62)) {
            var lines = new java.util.ArrayList<Component>();
            lines.add(line("heat_rack",energy(hot.heatJ()),energy(hot.capacityJ())));
            lines.add(line("mist_hint",Integer.bitCount(m.jacketMistMask()),Integer.bitCount(m.jacketFlushMask()),
                    Integer.bitCount(m.jacketClosedMask())));
            lines.add(mistBill(m));
            if (m.jacketMeasured()) lines.add(line("mist_average",power(m.jacketReleasedJ()/4d),power(hot.rejectionW())));
            else lines.add(line("mist_level",power(hot.rejectionW())));
            lines.add(line("mist_usable",volume(spare)));
            lines.add(line("mist_port"));
            tip = lines;
        }
        if (over(102,100,134,62) && m.regenerators() > 0) {
            var lines = new java.util.ArrayList<>(tip);
            lines.add(line("capacity", m.hotPlates(), m.regenerators() * 4,
                    energy(m.hotPlates() * CondensingJacket.HEAT_PER_BATCH_J), m.freePlates()));
            lines.add(line("recoup"));
            tip = lines;
        }
    }

    private static Component mistBill(MachinePortsMenu m) {
        return line(m.jacketMeasured() ? "mist_spend" : "mist_initial",volume(m.jacketWaterUsed()),energy(m.jacketReleasedJ()));
    }

    private void gauge(GuiGraphicsExtractor g, MachinePortsMenu m, int top, int height, int dose) {
        int mb = m.waterMb();
        int y = top + height - Math.ceilDiv(height * mb, CAPACITY_MB);
        if (mb > 0) {
            g.fill(13,y,27,top+height,BLUE);
            g.fill(13,y,27,y+1,WATER);
        }
        meterGlass(g,13,top,height);
        text(g,lit(volume(mb)),23,top+height+6,43,mb < dose ? RED : WATER);
        var site = InstrumentArea.water(m.machine());
        if (site != null && site.contains(mouseX,mouseY)) {
            tip = List.of(line("fill",volume(mb),volume(CAPACITY_MB)),
                    dose == ELECTROLYSIS_MB ? line("water_cost",volume(dose))
                            : line(m.recipe() == 1 ? "loop_water" : "cycle_water",volume(dose)),line("filling_help"));
        }
    }

    private static void lineBar(GuiGraphicsExtractor g, int x, int y, int w, float part, int color) {
        g.fill(x,y,x+w,y+4,SHADOW);
        int end = Math.round((w - 2) * Math.clamp(part,0,1));
        if (end != 0) g.fill(x+1,y+1,x+1+end,y+3,color);
    }

    private void drive(GuiGraphicsExtractor g, MachinePortsMenu m, int x, int y, int width, boolean generator) {
        int color = !generator && m.watts() < m.demandW() ? RED : GOLD;
        g.fill(x,y,x+width,y+11,INK);
        text(g,lit(power(m.watts())),x+width/2,y+1,width-2,color);
        if (over(x-1,y-2,width+2,15)) {
            tip = List.of(Component.translatable("machine_ports.veilmatics.actual",power(m.watts())),
                    generator ? line("steam_cycle",energy(Electrical.STEAM_BATCH_J),power(Electrical.STEAM_W))
                            : Component.translatable("machine_ports.veilmatics.demand",power(m.demandW())));
        }
    }

    /// The hoppers pictured here are read-only windows into the menu's actual
    /// in-flight items. The ports tab owns the server-confirmed return action.
    private void window(GuiGraphicsExtractor g, MachinePortsMenu m, Role role, ItemStack stack,
                        int x, int y, int size) {
        boolean hovered = over(x-1,y-1,size+2,size+2);
        if (stack.isEmpty()) {
            int tint = role == Role.BYPRODUCT ? COPPER : STEEL;
            g.fill(x+4,y+8,x+12,y+9,tint);
            if (hovered) tip = List.of(MachineRoleLabels.name(m.machine(),role,m.recipe()),line("none"));
            return;
        }
        g.pose().pushMatrix();
        try {
            g.pose().translate(x,y);
            g.pose().scale(size / 16F);
            g.item(stack,0,0);
            if (stack.getCount() > 1) g.text(Minecraft.getInstance().font,Integer.toString(stack.getCount()),
                    10,10,PAPER,true);
        } finally {
            g.pose().popMatrix();
        }
        if (hovered) tip = List.of(line("staged",MachineRoleLabels.name(m.machine(),role,m.recipe())),
                stack.getHoverName().copy().append(" × " + stack.getCount()));
    }

    private void tray(GuiGraphicsExtractor g, MachinePortsMenu m, Role role, int x, int y) {
        window(g,m,role,m.staged(role,0),x,y,16);
    }

    private void reagents(GuiGraphicsExtractor g, MachinePortsMenu m) {
        int count = 0;
        int n = MachinePortsMenu.stagedSlots(Role.REAGENT);
        for (int i=0; i<n; i++) if (!m.staged(Role.REAGENT,i).isEmpty()) count++;
        if (count == 0) {
            window(g,m,Role.REAGENT,ItemStack.EMPTY,37,28,16);
            return;
        }
        // Up to four different additives can be staged. Fit them on their
        // metal shelf rather than letting a second row cover the belt/intake.
        int step = Math.min(18,34 / count), size = Math.min(16,step);
        int x = 45 - step * count / 2;
        for (int i=0; i<n; i++) {
            var item = m.staged(Role.REAGENT,i);
            if (item.isEmpty()) continue;
            window(g,m,Role.REAGENT,item,x,36 - size / 2,size);
            x += step;
        }
    }

    /// Graduations in the shared etched artwork stay visible above the fill.
    private static void graduation(GuiGraphicsExtractor g, int x, int y, int length, float part, int ink) {
        int w = Math.round(length * Math.clamp(part,0,1));
        if (w > 0) g.fill(x,y,x+w,y+2,ink);
    }

    private void bath(GuiGraphicsExtractor g, MachinePortsMenu m, boolean running, double now) {
        background(g,CELL);
        var product = switch (m.recipe()) {
            case 2 -> ElectrolysisChamber.Product.IRON;
            case 3,4 -> ElectrolysisChamber.Product.COPPER;
            default -> ElectrolysisChamber.Product.CRYSTAL;
        };
        float cycle = cell.sample(m.storedJ(),running,now);
        boolean wet = m.waterMb() >= ELECTROLYSIS_MB;
        Transmission.belt(g,10,48,52,Math.round(cycle * Electrical.WORKSHOP_TICKS),m.accelerated());
        // Water is debited at handoff. Do not invent fresh intake when a charged batch pauses.
        var dose = running && wet ? Transmission.Charge.through(Math.min(1, cycle * 2.5F),39,18) : Transmission.Charge.EMPTY;
        dose.across(g,27,81,39,0);
        Transmission.collar(g,31,81);
        Transmission.collar(g,62,81);
        ElectrolysisChamber.draw(g,cycle,running,product,wet);
        gauge(g,m,67,28,ELECTROLYSIS_MB);
        drive(g,m,76,28,48,false);

        tray(g,m,Role.FEED,11,28);
        reagents(g,m);
        tray(g,m,Role.PRODUCT,174,40);
        g.fill(172,84,192,104,STEEL);
        g.fill(173,85,191,103,SHADOW);
        g.fill(178,84,186,85,COPPER);
        tray(g,m,Role.BYPRODUCT,174,86);
        lineBar(g,137,47,32,cycle,running ? MINT : SILVER);
        g.fill(163,45,166,53,INK);
        g.fill(164,46,166,52,cycle > .87F ? MINT : STEEL);
        g.fill(166,47,168,51,cycle > .93F ? MINT : STEEL);
        g.fill(168,48,170,50,cycle > .97F ? MINT : STEEL);
        g.fill(140,52,142,95,STEEL);
        g.fill(142,93,170,95,STEEL);
        text(g,line("fit",m.waterMb() / ELECTROLYSIS_MB),158,5,85,WATER);
        int max = Electrical.ELECTROLYSIS_J;
        var nominal = duration((double)Electrical.workshopTicks(m.accelerated()) / Electrical.TICKS_PER_SECOND);
        text(g,lit(nominal),52,98,18,m.accelerated() ? GOLD : SILVER);
        if (over(42,93,20,21)) tip = List.of(line("pace",nominal,power(Electrical.workshopWatts(m.accelerated()))));
        g.fill(65,104,136,117,SHADOW);
        text(g,lit(energy(m.storedJ()) + " / " + energy(max)),101,106,68,PAPER);
        text(g,line("main"),182,63,41,MINT);
        text(g,line("residue"),181,107,43,SILVER);
        if (over(70,101,63,19)) tip = List.of(line("spent",energy(m.storedJ()),energy(max)),
                line("water_cost",volume(ELECTROLYSIS_MB)));
    }

    private void boiler(GuiGraphicsExtractor g, MachinePortsMenu m, boolean running, double now) {
        background(g,STEAM);
        int capacity = Electrical.STEAM_BATCH_J;
        // One revolution of the rotor per second at full load, driven by the real fall of the energy reserve.
        float paid = flywheel.sample(capacity - m.storedJ(),running,now);
        boolean loop = m.recipe() == 1;
        // Remaining water is not proof of inflow. The last bucket is visible
        // even after the tank empties; closed-loop priming never consumes it.
        var inlet = running && !loop
                ? Transmission.Charge.through(SteamMotion.feedProgress(now,m.programCode()),24,12)
                : Transmission.Charge.EMPTY;
        inlet.across(g,27,53,24,0);
        Transmission.collar(g,32,53);
        Transmission.collar(g,45,53);
        gauge(g,m,42,21,STEAM_MB);
        if (running || m.storedJ() > 0) {
            int depth = 7 + Math.round(16F * m.storedJ() / capacity);
            int row = Math.floorMod(Math.round(paid * 40),8);
            if (running) sprite(g,51,76-depth,64*(row%2),104+(row/2)*36,35,depth);
            else g.fill(51,76-depth,86,76,BLUE);
            g.fill(51,76-depth,86,77-depth,WATER);
            g.fill(52,50,53,74,0x6ADFFFFF);
        }
        if (running) SteamTurbine.fire(g,paid * 4);
        SteamTurbine.draw(g,SteamMotion.turns(paid));
        drive(g,m,144,26,51,true);
        tray(g,m,Role.FUEL,12,86);
        var insert = m.staged(Role.FUEL,1);
        if (!insert.isEmpty()) window(g,m,Role.FUEL,insert,97,89,16);
        if (loop) {
            var returnWater = running ? Transmission.Charge.through(paid,90,26) : Transmission.Charge.EMPTY;
            returnWater.vertical(g,118,80,111,0);
            // The lower leg runs right to left: turn this single charge around both bends.
            new Transmission.Charge(26 - returnWater.end(31,26),26 - returnWater.start(31,26))
                    .across(g,92,111,26,0);
            returnWater.vertical(g,92,111,78,57);
            Transmission.joint(g,92,111);
            Transmission.joint(g,118,111);
        }
        text(g,line(loop ? "cold" : "steam"),158,5,85,loop ? MINT : SILVER);
        // Upper scale belongs to the shaft (instant power), lower to stored energy.
        graduation(g,142,85,53,m.watts() / (float)Electrical.STEAM_W,GOLD);
        text(g,lit(energy(m.storedJ()) + " / " + energy(capacity)),169,96,64,MINT);
        graduation(g,142,112,53,m.storedJ() / (float)capacity,MINT);
        if (over(139,76,59,15)) tip = List.of(line("rated",power(m.watts()),power(Electrical.STEAM_W)));
        if (over(136,92,66,26)) tip = List.of(line("charge",energy(m.storedJ())),
                line("steam_cycle",energy(capacity),power(Electrical.STEAM_W)));
    }

    private void river(GuiGraphicsExtractor g, MachinePortsMenu m, boolean running, double now) {
        background(g,PUMP);
        float phase = pump.sample(m.crankJ(),running,now);
        if (running && previousRelease >= 0 && previousRelease != m.releaseMark()) releasedAt = now;
        previousRelease = m.releaseMark();
        int lifted = InstrumentArea.PUMP.waterMb(0,m.storedJ());
        boolean powered = m.watts() > 0;
        text(g,line("through"),128,5,45,SILVER);
        text(g,lit(volume(m.deliveryMb())),177,5,45,WATER);
        SteamTurbine.drawAt(g,66,44,phase);
        int pos = 69 - Math.round((float)(6.5 * (1 - Math.cos(2 * Math.PI * phase))));
        g.fill(35,52,40,pos+10,INK);
        g.fill(36,53,38,pos+10,SILVER);
        g.fill(30,pos+10,46,pos+15,COPPER);
        g.fill(31,pos+10,45,pos+12,GOLD);
        if (m.mode() != ProcessBuffer.DRY) {
            for (int i = 0; i < 3; ++i) {
                int x = 12 + Math.floorMod(5*i + Math.round(15*phase),16);
                g.fill(x,79+i*6,x+3,80+i*6,WATER);
            }
        }
        double age = now - releasedAt;
        var column = running && age >= 0 && age < 8
                ? Transmission.Charge.through(age / 8,63,28)
                : new Transmission.Charge(0, Math.round(63 * lifted / (float)PUMP_MB));
        column.across(g,109,55,63,0);
        Transmission.collar(g,112,55);
        Transmission.collar(g,170,55);
        text(g,line("lift"),136,28,53,SILVER);
        text(g,lit(volume(lifted)),136,39,64,WATER);
        text(g,line("outflow"),161,76,54,SILVER);
        text(g,lit(flow(m.deliveryMb() / 4.0)),161,90,68,MINT);
        text(g,lit(energy(m.storedJ())),84,99,47,GOLD);
        text(g,lit("/ " + energy(Electrical.PUMP_J)),84,110,47,SILVER);
        if (running && !powered) text(g,line("shaft"),22,35,18,GOLD);
        else drive(g,m,13,34,18,false);
        graduation(g,131,110,61,m.deliveryMb() / (float)PUMP_MB,MINT);
        if (over(125,68,72,46)) tip = List.of(line("admit"),line("flow4",volume(m.deliveryMb())),
                line("rated",flow(m.deliveryMb() / 4.0),flow(PUMP_MB * 20.0 / PUMP_TICKS)));
        if (InstrumentArea.PUMP.contains(mouseX,mouseY)) tip = List.of(line("step_water",volume(lifted),volume(PUMP_MB)),
                line("spent",energy(m.storedJ()),energy(Electrical.PUMP_J)));
    }
}
