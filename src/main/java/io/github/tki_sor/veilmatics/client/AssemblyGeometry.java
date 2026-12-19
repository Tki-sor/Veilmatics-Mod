package io.github.tki_sor.veilmatics.client;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/// Cached, machine-relative visual geometry. It neither finds parts nor decides
/// what space the server occupies. Families feed it their accepted placements
/// and sectionable pieces; the world and the design viewer share the result.
public final class AssemblyGeometry {
    private AssemblyGeometry() {}

    public enum Layer { COVER, FRAME, WORKING, SERVICES, LIQUID }
    public enum Mode {
        RAW, FORMED, SECTION, EXPLODED;

        public Mode next() { return switch (this) {
            case RAW -> FORMED;
            case FORMED -> SECTION;
            case SECTION -> EXPLODED;
            case EXPLODED -> RAW;
        }; }
    }

    public record Point(double x, double y, double z) {
        public static final Point ZERO = new Point(0, 0, 0);
        public Point {
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z))
                throw new IllegalArgumentException("Non-finite assembly coordinate");
        }
        public Point plus(Point b) { return new Point(x + b.x, y + b.y, z + b.z); }
        public Point minus(Point b) { return new Point(x - b.x, y - b.y, z - b.z); }
        public Point times(double scale) { return new Point(x * scale, y * scale, z * scale); }
        public double lengthSquared() { return x * x + y * y + z * z; }
        private Point unit() {
            double n = lengthSquared();
            if (n <= 1e-14) throw new IllegalArgumentException("Zero-length assembly edge");
            return times(1 / Math.sqrt(n));
        }
        private Point cross(Point b) {
            return new Point(y * b.z - z * b.y, z * b.x - x * b.z, x * b.y - y * b.x);
        }
    }

    public record UV(float u,float v) {
        public UV {
            if(!Float.isFinite(u)||!Float.isFinite(v)||u<0||u>1||v<0||v>1)
                throw new IllegalArgumentException("Texture coordinate outside its sheet");
        }
        UV lerp(UV next,double f){
            return new UV((float)(u+(next.u-u)*f),(float)(v+(next.v-v)*f));
        }
    }

    /// A patch of an original sheet. The caller sets it per generated section
    /// or explicit vertex, so a longer machine does not stretch its rivets.
    public record FaceUV(UV a,UV b,UV c,UV d) {
        private static final UV CENTER=new UV(.5f,.5f);
        private static final FaceUV SWATCH=new FaceUV(CENTER,CENTER,CENTER,CENTER);
        public static FaceUV pixels(float u0,float v0,float u1,float v1,float edge){
            if(!Float.isFinite(edge)||edge<=0)throw new IllegalArgumentException("Invalid sheet size");
            return new FaceUV(new UV(u0/edge,v0/edge),new UV(u1/edge,v0/edge),
                    new UV(u1/edge,v1/edge),new UV(u0/edge,v1/edge));
        }
        UV at(int corner){return switch(corner){case 0->a;case 1->b;case 2->c;default->d;};}
    }

    public record Bounds(Point min, Point max) {
        public Point center() { return min.plus(max).times(.5); }
        public Bounds join(Bounds other) {
            return new Bounds(new Point(Math.min(min.x,other.min.x),Math.min(min.y,other.min.y),Math.min(min.z,other.min.z)),
                    new Point(Math.max(max.x,other.max.x),Math.max(max.y,other.max.y),Math.max(max.z,other.max.z)));
        }
        private Bounds include(Point p) { return join(new Bounds(p,p)); }
    }

    /// Once finalized, the point, normal, and material arrays stay private.
    /// Submission walks them without creating any boxes, vectors, or faces.
    public static final class Fragment {
        private static final int STRIDE = 15;
        private final String name;
        private final Layer layer;
        private final boolean detail;
        private final float[] positions;
        private final @Nullable Identifier sheet;
        private final float @Nullable [] uv;
        private final int[] colors;
        private final Bounds bounds;

        private Fragment(String name, Layer layer, boolean detail,@Nullable Identifier sheet,List<Face> faces, Bounds bounds) {
            this.name = name;
            this.layer = layer;
            this.detail = detail;
            this.bounds = bounds;
            this.sheet = sheet;
            positions = new float[faces.size() * STRIDE];
            uv = sheet==null?null:new float[faces.size()*8];
            colors = new int[faces.size()];
            for (int n=0; n<faces.size(); n++) {
                var f = faces.get(n);
                int at = n * STRIDE;
                put(at, f.a); put(at+3, f.b); put(at+6, f.c); put(at+9, f.d); put(at+12, f.normal);
                colors[n] = f.color;
                if(uv!=null)for(int i=0;i<4;i++){
                    var point=f.texels.at(i);
                    uv[n*8+i*2]=point.u;
                    uv[n*8+i*2+1]=point.v;
                }
            }
        }

        private void put(int at, Point p) {
            positions[at]=(float)p.x;
            positions[at+1]=(float)p.y;
            positions[at+2]=(float)p.z;
        }

        public String name() { return name; }
        public Layer layer() { return layer; }
        public boolean detail() { return detail; }
        public Bounds bounds() { return bounds; }
        public int faces() { return colors.length; }
        public int color(int face) { return colors[face]; }
        public @Nullable Identifier sheet(){return sheet;}
        public float u(int face,int corner){return uv==null?.5f:uv[face*8+corner*2];}
        public float v(int face,int corner){return uv==null?.5f:uv[face*8+corner*2+1];}
        public float position(int face,int vertex,int component) { return positions[face*STRIDE+vertex*3+component]; }
        public float normal(int face,int component) { return positions[face*STRIDE+12+component]; }
    }

    public static final class Plan {
        private final List<Fragment> fragments;
        private final List<Visible> opaque, liquid, exposedOpaque, exposedLiquid, spreadOpaque, spreadLiquid;
        private final Bounds bounds;
        private final Map<Mode,Layers> batches;
        private volatile Slice lastSlice;
        private record Layers(List<Batch> solids,List<Batch> glass){}
        private record Slice(double height,Plan geometry) {}
        private Plan(List<Fragment> source) {
            fragments = List.copyOf(source);
            Bounds seen = null;
            for (var f:fragments) seen=seen==null?f.bounds:seen.join(f.bounds);
            bounds=seen==null?new Bounds(Point.ZERO,Point.ZERO):seen;
            var center=bounds.center();
            var all=new ArrayList<Visible>(); var water=new ArrayList<Visible>();
            var inner=new ArrayList<Visible>(); var innerWater=new ArrayList<Visible>();
            var spread=new ArrayList<Visible>(); var spreadWater=new ArrayList<Visible>();
            for (var f:fragments) {
                var live=new Visible(f,Point.ZERO);
                boolean wet=f.layer==Layer.LIQUID;
                (wet?water:all).add(live);
                if (f.layer!=Layer.COVER) (wet?innerWater:inner).add(live);
                var delta=f.bounds.center().minus(center);
                Point off=delta.lengthSquared()>1e-8?delta.unit().times(spread(f.layer)):new Point(0,.5,0);
                (wet?spreadWater:spread).add(new Visible(f,off));
            }
            opaque=List.copyOf(all); liquid=List.copyOf(water);
            exposedOpaque=List.copyOf(inner); exposedLiquid=List.copyOf(innerWater);
            spreadOpaque=List.copyOf(spread); spreadLiquid=List.copyOf(spreadWater);
            var grouped=new EnumMap<Mode,Layers>(Mode.class);
            for(var mode:Mode.values())
                grouped.put(mode,new Layers(group(visible(mode,false)),group(visible(mode,true))));
            batches=Map.copyOf(grouped);
        }

        private static List<Batch> group(List<Visible> shapes){
            var bySheet=new LinkedHashMap<Identifier,List<Visible>>();
            for(var piece:shapes)bySheet.computeIfAbsent(piece.shape.sheet,n->new ArrayList<>()).add(piece);
            return bySheet.entrySet().stream().map(entry->new Batch(entry.getKey(),List.copyOf(entry.getValue()))).toList();
        }

        public List<Batch> batches(Mode mode,boolean transparent){
            var layer=batches.get(mode);
            return transparent?layer.glass:layer.solids;
        }
        private static double spread(Layer layer) { return switch (layer) {
            case COVER -> 1.15;
            case SERVICES -> .72;
            case WORKING -> .48;
            case FRAME -> .28;
            case LIQUID -> .44;
        }; }
        public List<Fragment> fragments() { return fragments; }
        public Bounds bounds() { return bounds; }
        public boolean isEmpty() { return fragments.isEmpty(); }

        /// The existing world cutaway changes in block steps. Retain one
        /// sliced mesh per view and re-use unsliced fragments by identity.
        public Plan below(double height) {
            if (Double.isNaN(height) || height>=bounds.max.y || isEmpty()) return this;
            var old=lastSlice;
            if (old!=null && old.height==height) return old.geometry;
            var remaining=new ArrayList<Fragment>();
            for (var f:fragments) {
                if (f.bounds.max.y<=height) remaining.add(f);
                else if (f.bounds.min.y<height) {
                    var build=new Builder();
                    var part=new Part(build,f.name,f.layer,f.detail,f.sheet);
                    for(int face=0;face<f.faces();face++) cut(f,face,height,part);
                    part.finish();
                    remaining.addAll(build.pieces);
                }
            }
            var result=new Plan(remaining);
            lastSlice=new Slice(height,result);
            return result;
        }

        private record Corner(Point xyz,UV uv){}
        private static Corner corner(Fragment f,int face,int i){
            return new Corner(point(f,face,i),new UV(f.u(face,i),f.v(face,i)));
        }
        private static void cut(Fragment f,int face,double y,Part sink) {
            var poly=new ArrayList<Corner>(5);
            var last=corner(f,face,3);
            for (int n=0;n<4;n++) {
                var p=corner(f,face,n);
                if ((p.xyz.y<=y)!=(last.xyz.y<=y)) {
                    double t=(y-last.xyz.y)/(p.xyz.y-last.xyz.y);
                    var at=new Point(last.xyz.x+(p.xyz.x-last.xyz.x)*t,y,last.xyz.z+(p.xyz.z-last.xyz.z)*t);
                    poly.add(new Corner(at,last.uv.lerp(p.uv,t)));
                }
                if (p.xyz.y<=y) poly.add(p);
                last=p;
            }
            if (poly.size()<3) return;
            if (poly.size()==4 && area(poly.get(0).xyz,poly.get(1).xyz,poly.get(2).xyz)) {
                patch(f,face,sink,poly.get(0),poly.get(1),poly.get(2),poly.get(3));
                return;
            }
            for (int n=1;n+1<poly.size();n++) {
                var a=poly.get(0);var b=poly.get(n);var c=poly.get(n+1);
                if(area(a.xyz,b.xyz,c.xyz))patch(f,face,sink,a,b,c,c);
            }
        }
        private static void patch(Fragment f,int face,Part to,Corner a,Corner b,Corner c,Corner d){
            to.quad(f.color(face),a.xyz,b.xyz,c.xyz,d.xyz,new FaceUV(a.uv,b.uv,c.uv,d.uv));
        }

        private static Point point(Fragment f,int face,int n) {
            return new Point(f.position(face,n,0),f.position(face,n,1),f.position(face,n,2));
        }
        private static boolean area(Point a,Point b,Point c) {
            return b.minus(a).cross(c.minus(a)).lengthSquared()>1e-14;
        }

        public List<Visible> visible(Mode mode,boolean translucent) { return switch(mode) {
            case RAW -> List.of();
            case FORMED -> translucent?liquid:opaque;
            case SECTION -> translucent?exposedLiquid:exposedOpaque;
            case EXPLODED -> translucent?spreadLiquid:spreadOpaque;
        }; }
    }

    public record Visible(Fragment shape, Point offset) {}
    public record Batch(@Nullable Identifier sheet,List<Visible> pieces) {}
    private record Face(Point a,Point b,Point c,Point d,Point normal,int color,FaceUV texels) {}

    public static final class Builder {
        private final List<Fragment> pieces = new ArrayList<>();
        public Part part(String name,Layer layer) { return new Part(this,name,layer,false,null); }
        public Part part(String name,Layer layer,Identifier sheet) { return new Part(this,name,layer,false,sheet); }
        public Part detail(String name,Layer layer) { return new Part(this,name,layer,true,null); }
        public Part detail(String name,Layer layer,Identifier sheet) { return new Part(this,name,layer,true,sheet); }
        public Plan build() { return new Plan(pieces); }
    }

    /// Author one mechanically meaningful span/group, not one element per block.
    /// All positions are relative to its plant's core in Minecraft block units.
    public static final class Part {
        private final Builder owner;
        private final String name;
        private final Layer layer;
        private final boolean detail;
        private final @Nullable Identifier sheet;
        private final List<Face> faces=new ArrayList<>();
        private Bounds bounds;
        private boolean ended;

        private Part(Builder owner,String name,Layer layer,boolean detail,@Nullable Identifier sheet) {
            this.owner=owner;this.name=name;this.layer=layer;this.detail=detail;this.sheet=sheet;
        }

        public Part quad(int color,Point a,Point b,Point c,Point d) {
            return quad(color,a,b,c,d,FaceUV.SWATCH);
        }

        public Part quad(int color,Point a,Point b,Point c,Point d,FaceUV paint) {
            return shadedQuad(color,a,b,c,d,paint,b.minus(a).cross(c.minus(a)).unit());
        }

        /// Same polygon/winding; an opt-in baked shading normal for a narrow cast fillet.
        Part shadedQuad(int color,Point a,Point b,Point c,Point d,FaceUV paint,Point unitNormal) {
            if (ended) throw new IllegalStateException("Assembly fragment already finalized");
            faces.add(new Face(a,b,c,d,unitNormal,color,paint));
            bounds=(bounds==null?new Bounds(a,a):bounds.include(a)).include(b).include(c).include(d);
            return this;
        }

        public Part box(int color, double x0,double y0,double z0,double x1,double y1,double z1) {
            if (x0>=x1||y0>=y1||z0>=z1) throw new IllegalArgumentException("Empty assembly box");
            Point lo=new Point(x0,y0,z0),hi=new Point(x1,y1,z1);
            Point a=new Point(x1,y0,z0),b=new Point(x0,y1,z0),c=new Point(x1,y1,z0);
            Point d=new Point(x0,y0,z1),e=new Point(x1,y0,z1),f=new Point(x0,y1,z1);
            return quad(color,lo,a,e,d).quad(color,b,f,hi,c)
                   .quad(color,lo,d,f,b).quad(color,a,c,hi,e)
                   .quad(color,lo,b,c,a).quad(color,d,e,hi,f);
        }

        /// Box section with a real non-axis-aligned member, e.g. a knee brace.
        public Part beam(int color,Point from,Point to,double width,double depth) {
            if (!(width>0 && depth>0)) throw new IllegalArgumentException("Empty assembly beam");
            var axis=to.minus(from).unit();
            var u=lateral(axis).times(width*.5);var v=axis.cross(u.unit()).times(depth*.5);
            Point a=from.minus(u).minus(v),b=from.plus(u).minus(v),c=from.plus(u).plus(v),d=from.minus(u).plus(v);
            Point h=to.minus(u).minus(v),i=to.plus(u).minus(v),j=to.plus(u).plus(v),k=to.minus(u).plus(v);
            return quad(color,a,d,c,b).quad(color,h,i,j,k)
                    .quad(color,a,b,i,h).quad(color,b,c,j,i).quad(color,c,d,k,j).quad(color,d,a,h,k);
        }

        /// Regular axial profile. Cap only the ends of the full physical span.
        /// A nonzero inner radius emits a real bore, not a black disk.
        public Part tube(int color,Point from,Point to,double radius,double bore,int sides,boolean capStart,boolean capEnd) {
            if (!(radius>0 && bore>=0 && bore<radius) || sides<4 || sides>48)
                throw new IllegalArgumentException("Invalid assembly tube profile");
            var axis=to.minus(from).unit(); var u=lateral(axis);var v=axis.cross(u);
            for(int i=0;i<sides;i++){
                var e=ring(u,v,i,sides);var f=ring(u,v,i+1,sides);
                var a=from.plus(e.times(radius));var b=from.plus(f.times(radius));
                var c=to.plus(f.times(radius));var d=to.plus(e.times(radius));
                quad(color,a,b,c,d);
                var ai=from.plus(e.times(bore));var bi=from.plus(f.times(bore));
                var ci=to.plus(f.times(bore));var di=to.plus(e.times(bore));
                if(bore>0)quad(color,ai,di,ci,bi);
                if(capStart)quad(color,b,a,ai,bi);
                if(capEnd)quad(color,d,c,ci,di);
            }
            return this;
        }

        private static Point lateral(Point axis) {
            return axis.cross(Math.abs(axis.y)<.92?new Point(0,1,0):new Point(1,0,0)).unit();
        }
        private static Point ring(Point u,Point v,int i,int count) {
            if (i==count) return u;
            double a=i*(Math.TAU/count);
            return u.times(Math.cos(a)).plus(v.times(Math.sin(a)));
        }

        public Builder finish() {
            if (ended) throw new IllegalStateException("Assembly fragment already finalized");
            ended=true;
            if (bounds!=null) owner.pieces.add(new Fragment(name,layer,detail,sheet,faces,bounds));
            return owner;
        }
    }
}
