package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.ModuleIssue.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ModuleDrawing.Refused;
import io.github.tki_sor.veilmatics.server.ModuleNet.Action;
import io.github.tki_sor.veilmatics.server.ModuleNet.Capacity;
import io.github.tki_sor.veilmatics.server.ModuleNet.Ink;
import io.github.tki_sor.veilmatics.server.ModuleNet.Report;
import io.github.tki_sor.veilmatics.server.ModuleNet.Request;
import io.github.tki_sor.veilmatics.simulation.ModulePlot;
import io.github.tki_sor.veilmatics.simulation.ModuleRow;
import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jspecify.annotations.Nullable;

/// The player owns one live drawing. Quotes are exact, disposable and
/// server-side, never retained with a player, inventory or level reference.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
final class ModuleSession {
    private static final Map<ServerPlayer, ModuleSession> WORKERS = new WeakHashMap<>();
    static final int SESSION = 12_000;
    private static final int QUOTE = 100;
    private static final Rotation[] TURNS = Rotation.values();
    private static final Action[] ACTIONS = Action.values();
    private static final ModuleSpan BLANK = new ModuleSpan(0, 0, 0);

    private record Price(int id, int tick, BlockPos pin, int turns, ModuleRow row, List<ModulePlacement.Mark> marks,
                         boolean creative, boolean cases, List<ModuleStock.CaseUse> draws) {
        boolean current(Request ask, int now) {
            return ask.quote() == id && ask.turns() == turns && ask.pin().equals(pin) && ask.cases() == cases
                    && ask.row().equals(row)
                    && now - tick >= 0 && now - tick <= QUOTE;
        }
    }
    private record Plan(long ticket, ResourceKey<Level> dimension, ModuleDrawing sheet, ModuleLogbook trial,
                        List<ModuleForecast.Line> limits) {
        static Plan survey(ServerPlayer actor, long ticket, ModuleDrawing drawing, ModuleLogbook book) {
            // Static upper bounds are invariant under rotation and movement.
            return new Plan(ticket, actor.level().dimension(), drawing, book,
                    ModuleForecast.evaluate(actor.level(), drawing));
        }
    }

    private @Nullable Plan live;
    private @Nullable Price price;
    private int touched, lastQuery = -10, lastCut = -10;
    private long ticket;
    private @Nullable ModuleLogbook latest;
    private int lastRead = -10, lastFile = -10;

    private final ModuleChronometer dial = new ModuleChronometer();

    private static void exit(PlayerEvent e) {
        var session = WORKERS.remove(e.getEntity());
        if (session != null) session.dial.close();
    }

    @SubscribeEvent static void logout(PlayerEvent.PlayerLoggedOutEvent e) { exit(e); }
    @SubscribeEvent static void respawn(PlayerEvent.PlayerRespawnEvent e) { exit(e); }
    @SubscribeEvent static void moved(PlayerEvent.PlayerChangedDimensionEvent e) { exit(e); }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void finish(LevelTickEvent.Post e) {
        if (e.getLevel() instanceof ServerLevel level) ModuleChronometer.finishTick(level);
    }

    static void watch(ModuleRace.Ask ask, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer actor)) return;
        var session = WORKERS.computeIfAbsent(actor, unused -> new ModuleSession());
        var reply = session.watch(actor, ask);
        if (reply != null) ctx.reply(reply);
    }

    ModuleRace.@Nullable Sheet watch(ServerPlayer actor, ModuleRace.Ask ask) {
        int now = actor.tickCount;
        var book = live != null && ask.ticket() == live.ticket && now - touched >= 0 && now - touched <= SESSION
                ? live.trial : latest != null && ask.ticket() == latest.ticket && latest.recent(now) ? latest : null;
        return dial.command(actor, ask, book);
    }

    static void receive(Request ask, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer actor)) return;
        var state = WORKERS.computeIfAbsent(actor, unused -> new ModuleSession());
        var reply = state.handle(actor, ask);
        if (reply != null) ctx.reply(reply);
    }

    static void browse(ModuleShelf.Ask ask, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer actor)) return;
        var state = WORKERS.computeIfAbsent(actor, unused -> new ModuleSession());
        var index = state.browse(actor, ask);
        if (index != null) ctx.reply(index);
    }

    ModuleShelf.@Nullable Index browse(ServerPlayer actor, ModuleShelf.Ask ask) {
        int now = actor.tickCount;
        if (ask.slot() < 0 || ask.slot() >= ModuleShelf.SLOTS || ask.serial() <= 0
                || ask.revision() < 0 || ask.ticket() < 0 || !ModuleShelf.label(ask.name())
                || now - lastFile >= 0 && now - lastFile < 2) return null;
        lastFile = now;
        if (!available(actor)) return new ModuleShelf.Index(ask.serial(), ModuleShelf.Result.FORBIDDEN, 0,
                ask.slot(), List.of(), null);
        var files = ModuleArchive.shelf(actor);
        var result = ModuleShelf.Result.BROWSED;
        Report cut = null;
        int slot = ask.slot();
        if (ask.command() != ModuleShelf.Command.BROWSE) {
            if (ask.revision() != files.revision()) result = ModuleShelf.Result.CHANGED;
            else switch (ask.command()) {
                case KEEP -> {
                    var plan = live;
                    if (plan == null || ask.ticket() != plan.ticket || plan.dimension != actor.level().dimension()
                            || now - touched < 0 || now - touched > SESSION) result = ModuleShelf.Result.EXPIRED;
                    else {
                        var page = new ModuleArchive.Page(ask.name().strip(), ask.layout(), plan.sheet);
                        result = files.replace(slot, page) ? ModuleShelf.Result.KEPT : ModuleShelf.Result.DAMAGED;
                    }
                }
                case ERASE -> {
                    if (!files.occupied(slot)) result = ModuleShelf.Result.CHANGED;
                    else {
                        files.replace(slot, null);
                        result = ModuleShelf.Result.ERASED;
                    }
                }
                case TAKE -> {
                    var page = files.get(slot);
                    if (page == null) result = ModuleShelf.Result.DAMAGED;
                    else {
                        var sheet = page.drawing();
                        var log = new ModuleLogbook(actor, ++ticket, null, sheet);
                        permit = null;
                        dial.close();
                        live = Plan.survey(actor, ticket, sheet, log);
                        price = null;
                        touched = now;
                        var request = new Request(ask.serial(), Action.CAPTURE.ordinal(), 0, 0,
                                page.layout().turns(), BlockPos.ZERO, BlockPos.ZERO);
                        cut = report(request, Action.CAPTURE, live, null, new ModuleStock(actor,sheet.bill));
                        result = ModuleShelf.Result.TAKEN;
                    }
                }
                case BROWSE -> throw new AssertionError();
            }
        }
        return new ModuleShelf.Index(ask.serial(), result, files.revision(), slot, files.cards(), cut);
    }

    private record Permit(ModuleService.Quote offer, int tick) {
        boolean accepts(ModuleService.Ask ask, int now, ServerPlayer worker) {
            return now - tick >= 0 && now - tick <= 300 && ask.ticket() == offer.ticket()
                    && ask.job() == offer.job() && ask.accept() == offer.serial()
                    && offer.creative() == worker.hasInfiniteMaterials();
        }
    }
    private @Nullable Permit permit;
    private int lastWork = -10;

    static void service(ModuleService.Ask ask, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer actor)) return;
        var state = WORKERS.computeIfAbsent(actor, unused -> new ModuleSession());
        var reply = state.service(actor, ask);
        if (reply != null) ctx.reply(reply);
    }

    ModuleService.@Nullable Quote service(ServerPlayer actor, ModuleService.Ask ask) {
        int now = actor.tickCount;
        if (ask.serial() <= 0 || ask.accept() < 0 || ask.ticket() <= 0 || now == lastWork) return null;
        lastWork = now;
        var held = permit;
        permit = null;
        price = null;
        var plan = live;
        if (plan == null || ask.ticket() != plan.ticket || plan.dimension != actor.level().dimension()
                || now - touched < 0 || now - touched > SESSION || plan.trial.origin() == null)
            return ModuleService.Quote.failure(ask, ModuleService.Result.REDRAW, BlockPos.ZERO);
        var origin = plan.trial.origin();
        if (ask.accept() > 0 && (held == null || !held.accepts(ask, now, actor)))
            return ModuleService.Quote.failure(ask, ModuleService.Result.CHANGED, origin);
        try {
            var invoice = new ModuleWork(actor,origin,plan.sheet,ask,plan.trial.plant()).evaluate();
            touched = now;
            if (invoice.result() == ModuleService.Result.READY) permit = new Permit(invoice, now);
            if (invoice.result() == ModuleService.Result.DONE) {
                dial.close();
                live = null;
            }
            return invoice;
        } catch (Refused why) {
            var result = switch (why.issue) {
                case RANGE, UNLOADED -> ModuleService.Result.RANGE;
                case PROTECTED -> ModuleService.Result.DENIED;
                default -> ModuleService.Result.CHANGED;
            };
            return ModuleService.Quote.failure(ask, result, why.where);
        }
    }

    static void compare(ModuleTrial.Ask ask, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer actor)) return;
        var state = WORKERS.computeIfAbsent(actor, unused -> new ModuleSession());
        var reply = state.compare(actor, ask);
        if (reply != null) ctx.reply(reply);
    }

    ModuleTrial.@Nullable Log compare(ServerPlayer actor, ModuleTrial.Ask ask) {
        int now = actor.tickCount;
        if (ask.sequence() <= 0 || ask.ticket() < 0 || ask.previous() < 0 || ask.previous() >= ModuleTrial.COPIES
                || now - lastRead >= 0 && now - lastRead < 10) return null;
        lastRead = now;
        if (!available(actor)) return ModuleLogbook.empty(ask);
        var book = ask.ticket() == 0 ? latest : live == null ? null : live.trial;
        if (book == null || (ask.ticket() == 0 ? !book.recent(now)
                : ask.ticket() != book.ticket || now - touched < 0 || now - touched > SESSION))
            return ModuleLogbook.empty(ask);
        return book.read(actor, ask);
    }

    /// Offer only a currently authorised template to on-paper estimators.
    /// There is deliberately no access to the surveyed location or inventory.
    static @Nullable ModuleDrawing drawing(ServerPlayer actor, long ticket) {
        var session = WORKERS.get(actor);
        if (session == null || !available(actor)) return null;
        var plan = session.live;
        int age = actor.tickCount - session.touched;
        return plan != null && plan.ticket == ticket && plan.dimension == actor.level().dimension()
                && age >= 0 && age <= SESSION ? plan.sheet : null;
    }

    static boolean available(ServerPlayer actor) {
        return WorkshopReach.active(actor) && actor.containerMenu == actor.inventoryMenu && !actor.isSleeping()
                && actor.isAlive() && !actor.isSpectator() && actor.mayBuild();
    }

    private static Report failure(Request ask, Action action, Refused why) {
        return new Report(ask.sequence(), action, ask.ticket(), ask.turns(), ask.pin(),
                why.where, why.issue, BLANK, List.of(), List.of(), List.of(), List.of(), 0, 0, false);
    }

    /// A narrowed selection is a fresh physical survey, never a splice of
    /// cached parts. An invalid cut must not discard the player's drawing.
    private void validateCut(ServerPlayer actor, Request ask, int now) {
        var plan = live;
        if (plan == null || plan.ticket != ask.ticket() || plan.dimension != actor.level().dimension()
                || now - touched < 0 || now - touched > SESSION) throw new Refused(EXPIRED, ask.pin());
        var first = plan.trial.origin();
        if (first == null || plan.trial.plant()!=null || plan.trial.hasPlacement()) throw new Refused(REFUSED, ask.pin());
        var span = plan.sheet.span;
        var end = ask.corner();
        if (ask.pin().getX() != first.getX() || ask.pin().getZ() != first.getZ()
                || end.getX() != first.getX() + span.x() || end.getZ() != first.getZ() + span.z()
                || !new ModulePlot(span,0).narrower(ask.pin().getY() - first.getY(),end.getY() - first.getY()))
            throw new Refused(SIZE, ask.pin());
    }

    @Nullable Report handle(ServerPlayer actor, Request ask) {
        int now = actor.tickCount;
        if (ask.action() < 0 || ask.action() >= ACTIONS.length || ask.sequence() <= 0
                || ask.turns() < 0 || ask.turns() > 3) return null;
        var action = ACTIONS[ask.action()];
        if ((action.survey() || action == Action.RELEASE) && !ask.row().equals(ModuleRow.SINGLE))
            return null;
        permit = null;
        if (action == Action.RELEASE) {
            dial.close();
            live = null;
            price = null;
            return null;
        }
        if (!available(actor))
            return failure(ask, action, new Refused(PROTECTED, ask.pin()));
        try {
            if (action.capture()) {
                boolean whole=action==Action.CAPTURE_PLANT;
                if(whole && (ask.ticket()!=0 || !ask.pin().equals(ask.corner())))return null;
                boolean crop = ask.ticket() != 0;
                if (now - lastCut >= 0 && now - lastCut < 5)
                    return crop ? failure(ask,action,new Refused(CHANGED,ask.pin())) : null;
                lastCut = now;
                price = null;
                if (ask.turns() != 0 || ask.cases()) return null;
                if (crop) validateCut(actor,ask,now);
                else {
                    dial.close();
                    live = null;
                }
                var cut=whole?ModuleDrawing.capturePlant(actor,ask.pin()):null;
                var origin=cut==null?ask.pin():cut.base();
                var drawing=cut==null?ModuleDrawing.capture(actor,ask.pin(),ask.corner()):cut.drawing();
                var book=new ModuleLogbook(actor,++ticket,origin,drawing,whole?ask.pin():null);
                var fresh = Plan.survey(actor, ticket, drawing, book);
                var result = report(ask, action, fresh, null, new ModuleStock(actor, drawing.bill));
                if (crop) dial.close();
                live = fresh;
                touched = now;
                return result;
            }
            var plan = live;
            if (plan == null || ask.ticket() != plan.ticket || plan.dimension != actor.level().dimension()
                    || now - touched < 0 || now - touched > SESSION) throw new Refused(EXPIRED, ask.pin());
            if (action == Action.REFLECT) {
                if (ask.quote() != 0 || ask.cases() || now - lastCut >= 0 && now - lastCut < 3)
                    throw new Refused(CHANGED,ask.pin());
                lastCut = now;
                price = null;
                var drawing = ModuleReflect.of(plan.sheet,ask.pin());
                var book = new ModuleLogbook(actor,++ticket,null,drawing);
                var fresh = Plan.survey(actor,ticket,drawing,book);
                var result = report(ask,action,fresh,null,new ModuleStock(actor,drawing.bill));
                dial.close();
                live = fresh;
                touched = now;
                return result;
            }
            if (action == Action.REVIEW) {
                if (now - lastQuery >= 0 && now - lastQuery < 3) return null;
                lastQuery = now;
            }
            var previous = price;
            price = null; // consume even a rejected placement; every retry needs a fresh survey
            if (action == Action.BUILD && (previous == null || !previous.current(ask, now)))
                throw new Refused(CHANGED, ask.pin());
            var drawing = plan.sheet.repeat(ask.row(), ask.pin());
            var site = new ModulePlacement(actor, drawing, ask.pin(), TURNS[ask.turns()], ask.cases());
            touched = now;
            if (site.issue == CLEAR) {
                if (action == Action.REVIEW) {
                    price = new Price(ask.sequence(), now, ask.pin(), ask.turns(), ask.row(), site.marks,
                            site.stock.infinite, ask.cases(), site.stock.cases);
                } else {
                    // The displayed quote priced particular sealed kits. Moving one,
                    // editing its contents or adding loose stock requires a fresh view.
                    if (previous == null || previous.creative != site.stock.infinite
                            || !previous.draws.equals(site.stock.cases) || !previous.marks.equals(site.marks))
                        throw new Refused(CHANGED, ask.pin());
                    dial.close();
                    site.build();
                    if (ask.row().count() > 1 && !site.stock.infinite) PlantMilestone.REPLICATED.earn(actor.level());
                    plan.trial.built(now, ask.pin(), TURNS[ask.turns()]);
                    latest = plan.trial;
                }
            }
            return report(ask, action, plan, site, action == Action.BUILD && site.issue == CLEAR
                    ? new ModuleStock(actor, site.purchase, ask.cases()) : site.stock);
        } catch (Refused stop) {
            return failure(ask, action, stop);
        }
    }

    private static Report report(Request ask, Action action, Plan plan, @Nullable ModulePlacement site, ModuleStock stock) {
        var sheet = site == null ? plan.sheet : site.drawing;
        var cells = new ArrayList<Ink>(sheet.parts.size());
        Map<BlockPos, ModuleDrawing.Part> diagram = Map.of();
        for (int i = 0; i < sheet.parts.size(); i++) {
            var part = sheet.parts.get(i);
            var p = part.offset();
            int key = sheet.span.pack(p.getX(), p.getY(), p.getZ());
            if (site == null) {
                var shape = PipeCut.diagram(part);
                boolean wire = shape.getBlock() instanceof PowerCableBlock;
                boolean hoist = LiftModules.fitted(shape);
                if (wire || hoist || StructureModules.braced(shape)) {
                    // Build a single position index only for drawings with fitted joints.
                    if (diagram.isEmpty()) {
                        diagram = HashMap.newHashMap(sheet.parts.size());
                        for (var cell : sheet.parts) diagram.put(cell.offset(), cell);
                    }
                    shape = wire ? PowerModules.diagram(part, diagram)
                            : hoist ? LiftModules.diagram(part, diagram) : StructureModules.diagram(part, diagram);
                }
                cells.add(new Ink(key, shape, CLEAR, part.open(), 0, 0, Ink.layout(part.ports()),
                        part.rule() instanceof ConduitModules ? LoomDrawing.read(part.note()).parts() : List.of()));
            } else {
                var mark = site.marks.get(i);
                cells.add(new Ink(key,site.outline(mark),mark.issue(),mark.pending(),mark.joined(),mark.conflict(),
                        0,List.of(),mark.kept()));
            }
        }
        var need = stock.rows.stream().map(ModuleStock.Row::material).toList();
        var rates = sheet.rated.entrySet().stream().map(e -> new Capacity(e.getKey(), e.getValue())).toList();
        var pin=action==Action.CAPTURE_PLANT && plan.trial.origin()!=null?plan.trial.origin():ask.pin();
        return new Report(ask.sequence(), action, plan.ticket, ask.turns(), pin,
                site == null ? pin : site.problem, site == null ? CLEAR : site.issue,
                sheet.span, List.copyOf(cells), need, rates, action.survey() ? plan.limits : List.of(),
                sheet.drawWatts, sheet.supplyWatts, stock.infinite);
    }
}
