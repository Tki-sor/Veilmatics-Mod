"""Bake the straight and handed radial annealing tables. Run from the repository root."""
import json, math
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]/'src/main/resources/assets/veilmatics'
MODELS = ROOT/'models/block'
DISPLAY = {"gui":{"rotation":[30,32,0],"translation":[0,2.5,0],"scale":[0.94]*3}}
UV = dict(foot=("case",[0,12,8,16]), steel=("case",[0,5,8,8]),
          iron=("case",[8,12,16,16]), guide=("case",[8,8,16,12]),
          bearing=("case",[10,0,16,4]), ceramic=("ceramic",[1,2,13,7]))
def vec(v):return [round(k,3) for k in v]
def box(name,lo,hi,slot,rot=None):
    mat,uv=UV[slot]
    e={"name":name,"from":vec(lo),"to":vec(hi),
       "faces":{s:{"texture":"#"+mat,"uv":uv} for s in ["up","down","north","south","west","east"]}}
    if rot:e["rotation"]={"axis":"y","angle":rot[0],"origin":vec(rot[1])}
    return e
def save(name,els):
    model={"parent":"minecraft:block/block","ambientocclusion":True,
           "textures":{"particle":"veilmatics:block/annealing_roll","case":"veilmatics:block/annealing_roll",
                       "ceramic":"veilmatics:block/bridge_ceramic"},"display":DISPLAY,"elements":els}
    header=json.dumps({k:v for k,v in model.items() if k!="elements"},ensure_ascii=False,indent=2)[:-2]
    (MODELS/(name+".json")).write_text(header+',\n  "elements": [\n    '+',\n    '.join(json.dumps(e,separators=(',',':')) for e in els)+'\n  ]\n}\n')
def mirrored(e):
    v=e.copy();f,t=e["from"],e["to"]
    v["from"],v["to"]=vec((16-t[0],f[1],f[2])),vec((16-f[0],t[1],t[2]))
    if "rotation" in e:
        r=e["rotation"]; x,y,z=r["origin"];v["rotation"]={**r,"origin":vec((16-x,y,z)),"angle":-r["angle"]}
    return v

def body():
    return [box("Isolation foot", (1,0,2),(4,1.25,14),"foot"),
            box("Isolation foot", (12,0,2),(15,1.25,14),"foot"),
            box("Cast bed", (2,1.25,2),(14,3,14),"steel"),
            box("Bed flange",(1,3,1),(15,4,15),"iron")]

def straight():
    a=body()
    for x in (0.75,13.4):
        a.append(box("Side channel",(x,4,0),(x+1.85,6.65,16),"steel"))
    for z in (2,6,10,14):
        a.extend([box("Roller journal",(1.25,5.15,z-.60),(14.75,6.25,z+.60),"bearing"),
                  box("Porcelain drum",(3,5.2,z-1.27),(13,6.55,z+1.27),"ceramic"),
                  box("Drum crown",(3,6.55,z-.84),(13,7.04,z+.84),"ceramic")])
    return a

def radial(name,r,d,angle,y0,y1,width,tangent,slot):
    """Radial-direction lengths and tangents. Switch basis at 45°; native 22.5° steps only."""
    deg=math.radians(angle)
    x,z=r*math.sin(deg),r*math.cos(deg)
    if angle<=45: turn=angle; dx,dz=tangent/2,width/2
    else: turn=angle-90; dx,dz=width/2,tangent/2
    return box(name,(x-dx,y0,z-dz),(x+dx,y1,z+dz),slot,(turn,(x,d,z)) if turn else None)
def turn():
    a=body()
    # The outside rail follows the casting radius. Its open ends run exactly
    # along the adjoining straight machine; no tile-sized guard across the entry.
    for ang in (0,22.5,45,67.5,90):
        if ang in (0,90):
            if ang==0: a.append(box("Outer guard",(0,4,13.35),(2.95,6.65,15.15),"steel"))
            else:a.append(box("Outer guard",(13.35,4,0),(15.15,6.65,2.95),"steel"))
        else:a.append(radial("Outer guard",14.25,5,ang,4,6.65,1.8,5.55,"steel"))
    a.append(box("Inside pedestal",(0,4,0),(3.4,6.5,3.4),"bearing"))
    # Four stepped conical rollers. Their long axes point toward the centre of
    # the corner, so a sheet passes laterally onto each axle around the bend.
    for angle in (0,22.5,45,67.5,90):
        if angle in (0,90):
            if angle==0:a+= [box("Entry axle",(0,5.05,2.5),(1.15,6.2,14),"bearing"),
                              box("Entry half-roll",(0,5.8,3.65),(.88,7,12.9),"ceramic")]
            else:a+= [box("Exit axle",(2.5,5.05,0),(14,6.2,1.15),"bearing"),
                        box("Exit half-roll",(3.65,5.8,0),(12.9,7,.88),"ceramic")]
            continue
        a += [radial("Radial axle",8,5,angle,5.05,6.05,11.5,.82,"bearing"),
              radial("Small end",5.85,6,angle,5.82,7.0,4.2,1.05,"ceramic"),
              radial("Large end",10.5,6,angle,5.55,7.04,5.05,2,"ceramic")]
    return a
def canopy():
    # A low bell with four independent sides, not a filled box. The chimney
    # remains open down to the crown; both draft and occlusion remain legible.
    r = [box("Rolled hem", (1,0,1),(15,1.45,2.4),"iron"),
         box("Rolled hem", (1,0,13.6),(15,1.45,15),"iron"),
         box("Cheek",(1,0,2.4),(2.3,2.8,13.6),"steel"),
         box("Cheek",(13.7,0,2.4),(15,2.8,13.6),"steel")]
    for low,high,inner,outer in ((1.35,3.45,2,14),(3.45,5,3.25,12.75),(5,6.65,4.5,11.5)):
        w=1.5
        r.extend([box("Pressed hood",(inner,low,inner),(outer,high,inner+w),"steel"),
                  box("Pressed hood",(inner,low,outer-w),(outer,high,outer),"steel"),
                  box("Pressed hood",(inner,low,inner+w),(inner+w,high,outer-w),"steel"),
                  box("Pressed hood",(outer-w,low,inner+w),(outer,high,outer-w),"steel")])
    r.extend([box("Draught neck",(5,6.65,5),(11,9.4,5.85),"bearing"),
              box("Draught neck",(5,6.65,10.15),(11,9.4,11),"bearing"),
              box("Draught neck",(5,6.65,5.85),(5.85,9.4,10.15),"bearing"),
              box("Draught neck",(10.15,6.65,5.85),(11,9.4,10.15),"bearing"),
              box("Cleanout handle",(6.6,1.7,1.2),(9.4,2.2,1.95),"bearing")])
    return r
def supports():
    a=[]
    for x in (1.45,13.45):
        for z in (1.45,13.45):a.append(box("Canopy stay",(x,5,z),(x+1.1,16,z+1.1),"steel"))
    return a
def modelref(name,rot):
    return {"model":"veilmatics:block/"+name,**({"y":rot} if rot else {})}
if __name__=="__main__":
    save("annealing_roll", straight()); c=turn()
    save("annealing_roll_left", c);save("annealing_roll_right", [mirrored(e) for e in c])
    canopybody=canopy()
    save("cooling_hood",canopybody+[box("Open louvre",(6,8,7.6),(10,10,8.35),"guide")])
    save("cooling_hood_closed",canopybody+[box("Closed louvre",(5.75,9.35,5.75),(10.25,9.95,10.25),"iron")])
    save("annealing_stays",supports())
    multi=[]; hood={}
    for j,side in enumerate(("north","east","south","west")):
        for i,suffix in enumerate(("","_left","_right")):
            multi.append({"when":{"apron":str(i),"facing":side},"apply":modelref("annealing_roll"+suffix,j*90)})
        for vent in ("true","false"):
            hood[f"facing={side},open={vent}"]=modelref("cooling_hood"+("" if vent=="true" else "_closed"),j*90)
    multi.append({"when":{"hood":"true"},"apply":modelref("annealing_stays",0)})
    (ROOT/'blockstates/annealing_roll.json').write_text(json.dumps({"multipart":multi},indent=2)+"\n")
    (ROOT/'blockstates/cooling_hood.json').write_text(json.dumps({"variants":hood},indent=2)+"\n")
