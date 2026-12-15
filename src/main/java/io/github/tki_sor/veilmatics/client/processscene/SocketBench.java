package io.github.tki_sor.veilmatics.client.processscene;

import static io.github.tki_sor.veilmatics.client.MachineRoleLabels.*;

import io.github.tki_sor.veilmatics.client.PortNotebook;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.PortPlan;
import io.github.tki_sor.veilmatics.server.PortStencil;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

/// Edit a copy of the side assignment. Save only changes the notebook; a site
/// transfer still goes through the checked, distance-limited server menu.
final class SocketBench extends BenchScreen {
    private final BlockState model;
    private final MachinePorts source;
    private final PortStencil type;
    private final List<Role> roles;
    private MachinePorts sketch;
    private @Nullable MachinePorts previous;
    private Role current;
    private int confirm;
    private @Nullable String status;

    SocketBench(Screen parent, BlockState state, MachinePorts ports) {
        super(parent, state.getBlock().getName(), -32, 26, GREEN);
        this.model = state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH) : state;
        source = sketch = PortPlan.of(ports).facing(Direction.NORTH);
        type = sketch.type();
        roles = type.roles();
        current = roles.getFirst();
        accent = color(type, current);
        playing = false;
        phase = .5/steps();
    }

    @Override int steps() { return roles.size(); }
    @Override double seconds() { return 1.75 * steps(); }

    @Override void step(int index) {
        super.step(index);
        select(index, true);
    }

    private void select(int index, boolean lookAt) {
        current = roles.get(index);
        accent = color(type, current);
        if (lookAt) {
            var side = sketch.side(current);
            yaw = switch (side) {
                case WEST -> -67;
                case EAST -> 67;
                case SOUTH -> 157;
                default -> -23;
            };
            pitch = side == Direction.UP ? 65 : side == Direction.DOWN ? -65 : 24;
        }
    }

    private void change(MachinePorts value) {
        if (!sketch.equals(value)) {
            previous = sketch;
            sketch = value;
        }
        confirm = 0;
        status = null;
        playing = false;
    }

    private void save() {
        var plan = PortPlan.of(sketch);
        var old = PortNotebook.get(type);
        if (old != null && !old.equals(plan) && confirm == 0) {
            confirm = 60;
            status = "replace_note";
            return;
        }
        status = plan.equals(old) || PortNotebook.keep(plan) ? "in_book" : "no_book";
        confirm = 0;
    }

    @Override public void tick() {
        super.tick();
        if (confirm > 0 && --confirm == 0) status = null;
    }

    private void assign(Direction face) {
        change(sketch.with(current,face));
    }

    private int row() { return Math.clamp((room()-51)/roles.size(),16,27); }

    @Override void controls() {
        head(5,39,"original", () -> change(source), () -> source.equals(sketch));
        head(47,41,"notebook", () -> {
            var plan = PortNotebook.get(type);
            if (plan != null) change(plan.facing(Direction.NORTH));
            else status = "none_saved";
        }, () -> PortPlan.of(sketch).equals(PortNotebook.get(type)));
        for (int i = 0; i < roles.size(); i++) {
            int index = i;
            Role role = roles.get(i);
            key(split,toolY()+row()*i,dock-2,row()-1,
                    () -> name(type,role).copy().append(" · ").append(relative(sketch.side(role))),
                    () -> step(index), () -> current == role);
        }
        int i = 0;
        for (var side : Direction.values()) {
            int col = i%3, t = i++/3;
            int left = split + col*dock/3, right = split + (col+1)*dock/3;
            key(left, foot-85+t*17, right-left-2, 16, () -> relative(side), () -> assign(side),
                    () -> sketch.side(current) == side);
        }
        key(split,foot-49,31,16,() -> word("undo"), () -> { if (previous != null) change(previous); }, () -> previous != null);
        key(split+33,foot-49,dock-35,16,() -> word(confirm > 0 ? "overwrite" : "keep"), this::save, () -> true);
    }

    @Override float fit() { return Math.min(frame.width(), frame.height())/2.28f; }

    @Override BenchRenderer.Subject model() {
        select(step(), false);
        return new Fixture(model, sketch, current);
    }

    private BenchProjection.@Nullable Hit pick(BenchProjection lens, double px, double py) {
        return lens.pick(px,py,0,0,0,.54);
    }

    @Override void tapped(BenchProjection lens, double px, double py, boolean alternate) {
        var hit = pick(lens,px,py);
        if (hit == null) return;
        if (!alternate) assign(hit.face());
        else {
            for (int j=1; j<=roles.size(); j++) {
                int i = (step()+j)%roles.size();
                if (sketch.side(roles.get(i)) == hit.face()) {
                    step(i);
                    return;
                }
            }
        }
    }

    @Override void details(GuiGraphicsExtractor g, BenchProjection lens) {
        var under = frame.containsPoint(g.mouseX(),g.mouseY()) ? pick(lens,g.mouseX(),g.mouseY()) : null;
        var face = under == null ? sketch.side(current) : under.face();
        Component note = name(type,current).copy().append(" › ").append(relative(face));
        chip(g,frame.left()+4,frame.top()+4,note,accent);
        if (under != null) {
            var point = lens.project(-face.getStepX()*.58,face.getStepY()*.58,-face.getStepZ()*.58);
            int px=point.left(), py=point.top();
            if (frame.containsPoint(px-5,py-5) && frame.containsPoint(px+5,py+5))
                g.outline(px-4,py-4,9,9,accent);
        }
        label(g,frame.left()+6,frame.bottom()-14,frame.width()-40,
                word(status == null ? "port_hint" : status), confirm>0 ? COPPER : STEEL);
    }

    private record Fixture(BlockState state, MachinePorts sketch, Role active) implements BenchRenderer.Subject {
        @Override public void submit(BenchRenderer.Canvas c) {
            c.block(state,0,0,0,1);
            c.solid(mesh -> {
                for (var face : Direction.values()) {
                    int count=0;
                    for (var role : sketch.type().roles()) if (sketch.side(role) == face) count++;
                    int i=0;
                    for (var role : sketch.type().roles()) {
                        if (sketch.side(role) != face) continue;
                        int row = count<=3 ? 0 : i/3;
                        int span = count<=3 ? count : row==0 ? 3 : count-3;
                        double u=(i%3-(span-1)*.5)*.217;
                        double v=count<=3 ? 0 : row==0 ? .116 : -.116;
                        i++;
                        int x=-face.getStepX(),y=face.getStepY(),z=-face.getStepZ();
                        double cx=x*.535+(x==0?u:0), cy=y*.535+(y==0?v:0), cz=z*.535+(x!=0?u:y!=0?v:0);
                        boolean chosen=role==active;
                        mesh.cube(chosen ? BenchMesh.GLINT : BenchMesh.BASE,cx,cy,cz,chosen ? .21 : .18);
                        double d=chosen ? .125 : .079;
                        mesh.cube(color(sketch.type(),role),cx+x*d,cy+y*d,cz+z*d,chosen ? .15 : .108);
                        if (chosen) mesh.cube(BenchMesh.GILT,cx+x*.21,cy+y*.21,cz+z*.21,.075);
                    }
                }
            });
        }
    }
}
