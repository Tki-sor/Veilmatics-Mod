#!/usr/bin/env python3
"""Bake the rolling stand's castings into section-local meshes and clipped collision.
Coordinates in model texels: x = roll axis, z = entry, y = height over head bottom.
One casting may cross a block boundary. Clip its faces, not its UV scale or grain.
"""
from itertools import product
from pathlib import Path
from collections import defaultdict
import hashlib, json, math
from PIL import Image
ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'src/main/resources/assets/veilmatics'
JAVA = ROOT / 'src/main/java/io/github/tki_sor/veilmatics/server/RollCastingShapes.java'
BASE = ASSETS / 'models/block/rolling_cast'
FACE = ('west','down','north','east','up','south')
# Seven compulsory pieces surround the real belt and its master. Toe extensions
# are individual plates, never an exclusion of all the cells in an outer cube.
SLOTS = [(0,0,0), (0,-2,0)]
for x in (-1,1):
    SLOTS += [(x,y,0) for y in (-2,-1,0)]
for x,z in product((-1,1),(-1,1)):
    SLOTS.append((x,-2,z))
# The only non-owned overlap is the installed conveyor directly beneath the crown.
BED=(0,-1,0)
def texture():
    # Registered 16px/block surface. Typical cast fields are quiet (one-value
    # flecks); parting lines, machining and bolt highlights belong to geometry.
    colors=[(50,68,76),(66,84,89),(37,51,58),(91,108,111),
            (133,149,146),(58,74,79),(172,113,68),(40,78,81),
            (113,127,124),(66,60,48),(45,92,93),(71,82,81),
            (147,155,146),(57,66,69),(106,78,59),(30,42,48)]
    img=Image.new('RGB',(64,64))
    for k,base in enumerate(colors):
        for j,i in product(range(16),repeat=2):
            noise=(i*73+j*53+i*j*19+k*31)%37
            delta=3 if noise<3 else -3 if noise==5 else 0
            if k in (3,4,8,12) and j in (3,11): delta+=3
            if k==9 and j!=1 and i in (1,6,11): delta+=6
            if k==7 and i in (3,4) and 3<j<12:delta+=11
            img.putpixel(((k%4)*16+i,(k//4)*16+j),tuple(v+delta for v in base))
    target=ASSETS/'textures/block/roll_casting_iron.png';target.parent.mkdir(parents=True,exist_ok=True);img.save(target)
def make(finish,lift,left):
    boxes=[]
    def box(tag,xyz,end,mat,col=True):
        boxes.append((tag,tuple(min(a,b) for a,b in zip(xyz,end)),tuple(max(a,b) for a,b in zip(xyz,end)),mat,col))
    def part(tag,x0,y0,z0,x1,y1,z1,mat,coll=True):
        box(tag,(x0,y0,z0),(x1,y1,z1),mat,coll)
    # Hollow tunnel through the cast bed, with a darker window below the backups.
    part("lower bed sole",-18.9,-31.85,-5.8,18.9,-29.9,5.8,2)
    part("lower bearing saddle",-16.8,-29.9,-4.1,16.8,-27.25,4.1,0)
    for s in (-1,1):
        def p(name,a,b,c,d,e,f,mat,coll=True):
            part(name,s*a,b,c,s*d,e,f,mat,coll)
        drive=s==(-1 if left else 1)
        # Continuous feet. Window posts land on a widening quoin and then the sole.
        p("foot runner",11.45,-31.9,-18.65,20.5,-29.65,18.65,0)
        for z in (-1,1):
            def flank(name,a,b,c,d,e,f,m,coll=True):p(name,a,b,z*c,d,e,z*f,m,coll)
            flank("anchor shoe",12.0,-29.65,12.3,19.9,-28.85,16.35,3)
            for ax in (13.15,18.75):
                flank("forged hold-down",ax-.40,-28.85,14.0,ax+.40,-28.16,14.85,8,False)
            flank("cast haunch",12.1,-29.65,2.65,18.35,-25.1,10.9,0)
            flank("haunch step",12.85,-25.1,3.25,17.9,-21.25,8.0,1)
            flank("window pier",12.7,-26.1,4.0,17.35,8.45,7.52,0)
            flank("recessed upright face",17.35,-22.6,4.82,17.73,6.3,6.79,1,False)
            flank("window slide rail",12.5,-24.4,3.60,17.15,7.5,4.02,3,False)
            # Leave the front face and both journal covers open to view.
            flank("rough shoulder rib" if not finish else "finish shoulder seat",
                  12.0,6.9,3.65,18.15,9.25,7.65 if not finish else 7.06,1)
        p("closed window sill",11.9,-27.25,-6.9,18.55,-23.3,6.9,1)
        p("closed top shoulder",11.8,8.4,-7.0,18.05,11.75,7.0,0)
        p("machined cap seam",12.0,11.75,-5.85,17.9,12.26,5.85,3)
        p("screw nut bridge",12.65,12.26,-2.85,17.5,14.2,2.85,1)
        p("screw hex bank",13.52,14.2,-1.6,16.58,15.07,1.6,4)
        p("screw copper bush",13.70,7.68+lift*.55,-1.44,16.30,8.48+lift*.55,1.44,6)
        p("adjusting ram",14.05,5.20+lift,-.96,15.95,7.68+lift*.55,.96,4)
        p("square wrench boss",14.12,15.07,-.88,15.9,15.85,.88,4)
        for z in (-4.6,4.6):
            p("housed cap stud",12.7,12.25,z-.38,13.49,12.85,z+.38,8,False)
        # The drive package is carried by its own bolted foot, not by the roll neck.
        if drive:
            p("drive sole",18.55,-30.9,-6.86,23.75,-28.8,6.86,2)
            p("drive seat",20.15,-28.8,-5.60,23.5,-20.40,5.6,0)
            p("drive cheek",21.52,-20.40,-5.02,23.65,-12.85,5.02,1)
            p("twin reduction housing",21.55,-14.2,-4.08,23.82,-2.8,4.08,0)
            p("split line flange",21.1,-10.08,-4.36,23.88,-9.57,4.36,3)
            p("drive shoulder",21.95,-3.0,-3.8,23.67,0.15,3.8,1)
            p("cable riser",22.16,0.1,-1.89,23.65,7.01,1.89,2)
            p("side terminal",22.11,6.85,-2.26,23.99,9.23,2.26,6)
        else:
            p("level glass",17.65,-19.75,5.12,17.95,-13.62,6.46,7,False)
            p("calibration scale",17.70,-19.38,6.45,17.96,-13.91,6.86,12,False)
        if finish:
            p("micrometer box",16.60,6.3,-6.8,18.45,9.1,-4.45,5)
            p("micrometer bezel",18.44,6.9,-6.54,18.71,8.13,-4.82,10,False)
        else:
            p("bearing load seat",11.83,-24.2,-5.92,12.7,-22.91,5.92,3)
    # Single low rear tie: leaving the apex open is what exposes the upper arc.
    part("rear cross tie",-12.55,8.12,-7.31,12.55,9.89,-5.38,0)
    part("machined tie edge",-12.2,9.89,-7.15,12.2,10.15,-6.62,3,False)
    for sign in (-1,1):
        for step,(a,b) in enumerate(((3.17,3.85),(3.86,4.59),(4.59,5.39))):
            z=3.2+step*1.57
            part("splayed entry guide",sign*a,-9.16,z,sign*b,-7.70,z+1.60,3)
        if finish:
            part("exit edge guide",sign*3.61,-9.1,-7.94,sign*4.15,-8.01,-4.74,4)
    return boxes
def dump(path,obj):
    path.parent.mkdir(parents=True,exist_ok=True);path.write_text(json.dumps(obj,ensure_ascii=False,separators=(',',':'))+'\n')
def r(v):return round(float(v),4)
def tiles(boxes,idx):
    u,v,w=(SLOTS+[BED])[idx]
    origin=(u*16-8,v*16,w*16-8)
    es=[];hit=[]
    for name,low,hi,mat,col in boxes:
        a=[max(lo,o) for lo,o in zip(low,origin)]
        b=[min(top,o+16) for top,o in zip(hi,origin)]
        if any(upper-lower<.00001 for lower,upper in zip(a,b)):continue
        rel=[r(i-o) for i,o in zip(a,origin)]+[r(i-o) for i,o in zip(b,origin)]
        if col:hit.append(rel)
        faces={}
        for k,face in enumerate(FACE):
            axis=k%3
            if k<3 and a[axis]>low[axis]+.00001 or k>=3 and b[axis]<hi[axis]-.00001:continue
            # Material scale is one pixel per model unit, independently clipped per cell.
            s,t=((2,1),(0,2),(0,1))[axis]
            x=(mat%4)*4;y=(mat//4)*4
            q=(x+rel[s]/4,y+rel[t]/4,x+rel[s+3]/4,y+rel[t+3]/4)
            faces[face]={'texture':'#metal','uv':[r(i) for i in q]}
        if faces: es.append({'name':name,'from':rel[:3],'to':rel[3:],'faces':faces})
    return es,hit
def run():
    texture(); BASE.mkdir(exist_ok=True,parents=True)
    resources={};variants=defaultdict(dict);hits={}
    modelprefix='veilmatics:block/rolling_cast/'
    def model(key,es):
        content=json.dumps(es,separators=(',',':'));old=resources.get(content)
        if old is None:
            old=resources[content]=key
            dump(BASE/(key+'.json'),{'parent':'minecraft:block/block','textures':{'metal':'veilmatics:block/roll_casting_iron','particle':'#metal'},'elements':es})
        return modelprefix+old
    for finish,lift,left in product((False,True),repeat=3):
        parts=make(finish,2.25 if lift else 0,left)
        # Collision follows the material roll surface, not the exterior cuboid.
        solids=list(parts)
        for cy,radius,end in ((-9.0-3,3,12),(-9.0-11,5,12),(-9+1.37+3,3,12),(-9+1.37+11+(2.25 if lift else 0),5,12)):
            for scale,lower,upper in ((.62,-.98,-.63),(.94,-.63,.63),(.62,.63,.98)):
                solids.append(('roll',(-end,cy+radius*lower,-radius*scale),(end,cy+radius*upper,radius*scale),0,True))
        for idx in range(len(SLOTS)+1):
            es,_=tiles(parts,idx)
            _,hit=tiles(solids,idx)
            hits[idx,lift,left,finish]=hit
            if idx==len(SLOTS):continue
            if idx==0:
                be,_=tiles(parts,len(SLOTS))
                for e in be:
                    for k in ('from','to'):e[k][1]=r(e[k][1]-16)
                es+=be
            phase=('fine' if finish else 'rough')+('_raised' if lift else '')+('_left' if left else '')
            current=model('s'+str(idx)+'_'+phase,es)
            for facing,angle in (('north',0),('east',90),('south',180),('west',270)):
                state='facing='+facing+',finish='+str(finish).lower()+',lifted='+str(lift).lower()+',drive_left='+str(left).lower()
                if idx:state+=',part='+str(idx)
                else:state+=',fitted=true'
                variants[bool(idx)][state]={'model':current,**({'y':angle} if angle else {})}
                if not idx:
                    variants[False][state.replace('fitted=true','fitted=false')]={'model':'veilmatics:block/roll_stand',**({'y':angle} if angle else {})}
    dump(ASSETS/'blockstates/roll_stand.json',{'variants':variants[False]})
    dump(ASSETS/'blockstates/roll_stand_casting.json',{'variants':variants[True]})
    # Deduplicate exact immutable profiles; a localized baked part and its collision
    # both originate in precisely the same world cell. No chunk gets an oversize box.
    lines=['package io.github.tki_sor.veilmatics.server;','import net.minecraft.core.Direction;','import net.minecraft.world.level.block.Block;','import net.minecraft.world.phys.shapes.Shapes;','import net.minecraft.world.phys.shapes.VoxelShape;','import java.util.Map;','/// Generated from tools/build_rolling_casting.py; units are 1/16 block.','final class RollCastingShapes {','    private RollCastingShapes() {}','    static final int[][] OFFSET = {'+','.join('{'+','.join(map(str,s))+'}' for s in SLOTS)+'};']
    lut=[]; old={}
    for i in range(len(SLOTS)+1):
        for lift,left,finish in product((False,True),repeat=3):
            h=hits[i,lift,left,finish]
            k=json.dumps(h);j=old.setdefault(k,len(old));lut.append(j)
            if j==len(old)-1 and not any(' h'+str(j)+'()' in s for s in lines):
                boxes=','.join('Block.box('+','.join(str(round(n,4)).removesuffix('.0') for n in row)+')' for row in h)
                lines.append('    private static VoxelShape h'+str(j)+'(){return Shapes.or(Shapes.empty()'+(',' if boxes else '')+boxes+');}')
    lines+=['    private static final int[] INDEX={'+','.join(map(str,lut))+'};',
            '    private static final java.util.List<Map<Direction,VoxelShape>> SHAPES=java.util.List.of('+','.join('Shapes.rotateHorizontal(h'+str(i)+'())' for i in range(len(old)))+');',
            '    static VoxelShape get(int slot, Direction f, boolean lift, boolean left, boolean finish){return SHAPES.get(INDEX[slot*8+(lift?4:0)+(left?2:0)+(finish?1:0)]).get(f);}','}']
    JAVA.write_text('\n'.join(lines)+'\n')
if __name__=='__main__':run()
