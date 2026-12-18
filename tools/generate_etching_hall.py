"""Baked shapes of the modular rinse gallery; do not bake invisible cube faces."""
from pathlib import Path
import json, random
from PIL import Image

RES=Path("src/main/resources")
ART=RES/"assets/veilmatics"
DATA=RES/"data/veilmatics"
FACES={"north":(0,0),"east":(0,90),"south":(0,180),"west":(0,270),"up":(270,0),"down":(90,0)}
NAMES=("etching_hall","etching_bath","etching_electrode","etching_stock","etching_crystal","etching_grains","etching_rinse")
TEX={
    "structure":"plant_shell_metal","socket":"plant_shell_base","metal":"workshop_copper",
    "dark":"plant_shell_roof","gasket":"bridge_ceramic","enamel":"etching_enamel",
    "wet":"etching_water","violet":"etching_marker","gold":"dynamo_copper",
    "ceramic":"brine_works_enamel"
}
def put(path,d):
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_text(json.dumps(d,ensure_ascii=False,indent=2)+"\n")
def texture(name, base, salt, bands):
    rng=random.Random(salt)
    img=Image.new("RGBA",(16,16))
    for y in range(16):
        for x in range(16):
            tone=rng.choice((-4,-2,-1,0,0,1,3))+bands(x,y)
            img.putpixel((x,y),tuple(max(0,min(255,c+tone)) for c in base)+(255,))
    img.save(ART/f"textures/block/etching_{name}.png",optimize=True)
texture("enamel",(34,56,63),17,lambda x,y:(8 if y in (0,1,6,14) else -5 if y in (2,7) else 0) + (-4 if x in (0,15) else 0))
texture("water",(23,128,139),74,lambda x,y:12 if (2*x+y+4*(y//5))%19 in (0,1,2) else -8 if y%5==0 else 0)
texture("marker",(153,118,190),40,lambda x,y:18 if (x^y)&3==0 else -17 if y>12 else 0)

def element(a,b,t,bands=None):
    return {"from":a,"to":b,"faces":{f:{"texture":"#"+(bands or {}).get(f,t)} for f in FACES}}
def model(name, elements):
    put(ART/f"models/block/{name}.json",{"parent":"minecraft:block/block","textures":dict(particle="veilmatics:block/etching_enamel",**{k:"veilmatics:block/"+v for k,v in TEX.items()}),"elements":elements})

body=[
    element([1,0,1],[15,2,15],"socket"),
    element([2,2,2],[14,4,14],"structure"),
    *[element([x,1,z],[x+2,6,z+2],"metal") for x in (1,13) for z in (1,13)],
]
control=body+[
    element([3,4,4],[13,11.5,12],"enamel",{"up":"dark"}),
    element([4,8.75,3],[12,10,4],"metal",{"north":"gasket"}),
    element([5,6,3.2],[11,8,4],"violet"),
    element([5,11.25,6],[6.75,12.4,10],"metal"),
    element([9.25,11.25,6],[11,12.4,10],"metal"),
    element([6,3.5,1],[10,5,15],"ceramic"),
]
model("etching_hall_open",control)
model("etching_hall_joined",control+[element([6.5,12.1,5],[9.5,14.1,11],"dark",{"up":"violet"})])
model("etching_hall_grille",[
    element([3.5,4,0.22],[5,13,1.35],"structure"),
    element([11,4,0.22],[12.5,13,1.35],"structure"),
    *[element([5,yy,0.7],[11,yy+0.65,1.55],"ceramic") for yy in (5,7,9,11)],
])
vat=[
    element([0,0,0],[16,2.65,16],"structure",{"up":"ceramic"}),
    element([1,2,1],[15,3.1,15],"ceramic"),
    *[element([xx,.15,zz],[xx+1.35,3,zz+1.35],"metal") for xx in (.25,14.4) for zz in (.25,14.4)],
]
model("etching_bath_floor",vat)
model("etching_bath_flank",[
    element([0,2.25,.25],[16,7.85,2.05],"enamel",{"south":"ceramic","up":"ceramic"}),
    element([0,7.7,0],[16,8.8,2.35],"structure",{"up":"metal"}),
    element([3,3.2,0],[13,6.3,.42],"dark"),
    *[element([x,3.3,.03],[x+.45,6.5,.62],"metal") for x in (3.35,5.2,10.4,12.25)],
])
model("etching_bath_neck",[
    element([0,2.2,0],[16,3.45,2.35],"ceramic"),
    element([0,3.1,0],[1.3,8.55,2.35],"structure"),
    element([14.7,3.1,0],[16,8.55,2.35],"structure"),
])
model("etching_bath_open",vat+[
    element([0,2.25,0],[16,8.8,2.4],"enamel"),element([0,2.25,13.6],[16,8.8,16],"enamel"),
    element([0,2.25,2.4],[2.4,8.8,13.6],"ceramic"),element([13.6,2.25,2.4],[16,8.8,13.6],"ceramic"),
])
for i in range(1,5):
    top=3.15+i*1.04
    model("etching_bath_water_"+str(i),[
        element([1.75,top-.27,1.85],[14.25,top,14.15],"wet"),
    ])

# The orientation shown here is north, including the true empty bore
# into which a pipe, cable, or machine belt can dock.
for name,tint in (("electrode","gold"),("stock","metal"),("crystal","violet"),("grains","ceramic"),("rinse","wet")):
    socket=[
        element([2,3,3],[14,13,14],"enamel",{"up":"structure"}),
        element([3,4,1],[5,12,5],tint),element([11,4,1],[13,12,5],tint),
        element([5,4,1],[11,5.6,6],tint),element([5,10.4,1],[11,12,6],tint),
        element([5,5.6,6],[11,10.4,6.8],"socket"),
    ]
    if name=="electrode":
        socket+=[element([4,12,6],[12,13.35,13],"ceramic"),
                 element([7.25,7.3,0.04],[8.75,8.7,4],"gold"),
                 element([7,13.4,8],[9,15.25,10],"metal")]
    else:
        socket+=[element([2,3,14],[14,13,15.7],"structure")]
        if name=="crystal":
            socket+=[element([5.5,7.4,0.15],[10.5,8.1,.95],"violet")]
        if name=="rinse":
            socket+=[element([6.5,6.8,2.4],[9.5,9.2,4.5],"wet")]
    model("etching_"+name+"_open",socket)
    model("etching_"+name+"_cap",[element([3,4,.25],[13,12,.85],"dark"),
                                 element([5,5,.1],[11,11,.61],"structure"),
                                 element([6,7.45,0],[10,8.55,.25],"metal")])
for i in range(1,5):
    model("etching_electrode_charge_"+str(i),[
        element([4,12.1,4.2],[4+i*2,12.65,5.2],"violet"),
        element([7,6.6-i*.65,13.1],[9,9.4,15.9],"metal")
    ])

def rotated(name,d):
    pitch,yaw=FACES[d]
    return dict(model="veilmatics:block/"+name,**({"x":pitch} if pitch else {}),**({"y":yaw} if yaw else {}))
def case(model, **when):
    return dict(when=when,apply=model)
def structure(name, state):
    put(ART/f"blockstates/{name}.json",dict(multipart=state))
    put(ART/f"items/{name}.json",{"model":{"type":"minecraft:model","model":"veilmatics:block/"+name+"_open"}})
core=[case(rotated("etching_hall_open","north"),formed="false"),
      case(rotated("etching_hall_joined","north"),formed="true")]
for face in ("north","east","south","west"):
    core.append(case(rotated("etching_hall_grille",face),formed="true",**{face:"false"}))
structure("etching_hall",core)
bath=[case(rotated("etching_bath_open","north"),formed="false"),
      case(rotated("etching_bath_floor","north"),formed="true")]
for face in ("north","east","south","west"):
    bath.extend(case(rotated("etching_bath_"+shape,face),formed="true",**{face:joined})
                for joined,shape in (("false","flank"),("true","neck")))
bath.extend(case(rotated("etching_bath_water_"+str(i),"north"),formed="true",filled=str(i)) for i in range(1,5))
structure("etching_bath",bath)
for name in NAMES[2:]:
    ports=[]
    for face in FACES:
        ports.append(case(rotated(name+"_open",face),facing=face))
        ports.append(case(rotated(name+"_cap",face),formed="true",facing=face,**{face:"true"}))
        if name=="etching_electrode":
            ports.extend(case(rotated(name+"_charge_"+str(i),face),formed="true",facing=face,stroke=str(i),**{face:"false"})
                          for i in range(1,5))
    structure(name,ports)

recipes={
 "etching_hall":([" S ","PCP","GGG"],{'S':'veilmatics:precision_bearing','P':'veilmatics:iron_plate','C':'veilmatics:motor_coil','G':'veilmatics:plant_frame'},1),
 "etching_bath":(["B B","GPG","PPP"],{'B':'minecraft:brick','G':'minecraft:glass','P':'veilmatics:iron_plate'},1),
 "etching_electrode":([" G ","CWC","PPP"],{'G':'minecraft:copper_ingot','C':'veilmatics:copper_strip','W':'veilmatics:power_cable','P':'veilmatics:iron_plate'},1),
 "etching_stock":([" I ","CBC"," I "],{'I':'veilmatics:iron_plate','C':'veilmatics:copper_strip','B':'minecraft:hopper'},1),
 "etching_crystal":([" A ","GCG"," I "],{'A':'minecraft:amethyst_shard','G':'minecraft:glass','C':'veilmatics:copper_strip','I':'veilmatics:iron_plate'},1),
 "etching_grains":([" C ","WBW"," I "],{'C':'veilmatics:copper_strip','W':'minecraft:copper_ingot','B':'minecraft:brick','I':'veilmatics:iron_plate'},1),
 "etching_rinse":([" G ","CPC"," I "],{'G':'minecraft:glass','C':'veilmatics:copper_strip','P':'veilmatics:fluid_pipe','I':'veilmatics:iron_plate'},1),
}
for name,(pattern,key,count) in recipes.items():
    q="veilmatics:"+name
    put(DATA/f"recipe/{name}.json",{"type":"minecraft:crafting_shaped","pattern":pattern,"key":key,"result":{"id":q,"count":count}})
    put(DATA/f"advancement/recipes/{name}.json",{"parent":"minecraft:recipes/root",
        "criteria":{"has_part":{"trigger":"minecraft:inventory_changed","conditions":{"items":[{"items":"veilmatics:iron_plate"}]}},
        "crafted":{"trigger":"minecraft:recipe_unlocked","conditions":{"recipes":q}}},
        "requirements":[["has_part","crafted"]],"rewards":{"recipes":[q]}})
    put(DATA/f"loot_table/blocks/{name}.json",{"type":"minecraft:block","pools":[{"rolls":1,"entries":[{"type":"minecraft:item","name":q}],
        "condition":{"type":"minecraft:survives_explosion"}}]})

# The dry wing is mechanically distinct: open platen, articulated pressure head,
# and a low output mouth rather than recoloring a closed wet basin.
model("etching_platen_open",[
    element([1,0,2],[15,2.9,14],"dark"),
    element([2,2.7,3],[4,7,13],"structure"),element([12,2.7,3],[14,7,13],"structure"),
    element([2,6.85,2],[14,8.15,14],"enamel",{"up":"gasket"}),
    element([3,8.01,3],[13,9.4,4.3],"metal"),element([3,8.01,11.7],[13,9.4,13],"metal"),
    element([1.3,7,4.3],[2.4,8.35,11.7],"metal"),element([13.6,7,4.3],[14.7,8.35,11.7],"metal"),
    element([5.3,7,2],[10.7,8.3,2.45],"violet"),
])
model("etching_platen_link",[
    element([4,0,.15],[12,2.7,1.6],"structure"),element([6,.65,0],[10,2.35,.65],"metal"),
])
model("etching_laminator_open",[
    element([1,2,1],[15,3.25,14.95],"dark"),
    element([2.35,2.9,3.8],[4,14.75,13.85],"enamel"),
    element([12,2.9,3.8],[13.65,14.75,13.85],"enamel"),
    element([4,12,4],[12,14.45,13.8],"structure",{"up":"enamel"}),
    element([3.25,11,2.15],[12.75,12.65,6.1],"metal"),
    element([6,9.6,2.3],[10,11.8,5.4],"ceramic"),
    element([7.25,10,.3],[8.75,11.6,2.65],"gold"),
    element([5,12.9,8.2],[11,14.7,12.65],"dark",{"up":"metal"}),
])
model("etching_laminator_cap",[element([3.2,8.75,.25],[12.8,13.75,1.65],"enamel")])
for stage in range(1,5):
    y=9.6-1.35*min(stage,5-stage)
    model("etching_laminator_charge_"+str(stage),[
       element([5.3,y,6],[10.7,y+2.45,12],"metal",{"down":"ceramic"}),
       element([7.2,y+2.35,7.75],[8.8,13.5,10.25],"structure"),
       element([4.8,13.95,4.25],[4.8+stage*1.6,14.6,5.35],"violet"),
    ])
model("etching_board_gate_open",[
    element([2,3,1],[14,5.25,14],"enamel"),
    element([2,9.15,1],[14,11.75,14],"structure",{"up":"enamel"}),
    element([2,5,4],[4.25,9.3,14],"enamel"),
    element([11.75,5,4],[14,9.3,14],"enamel"),
    element([4.25,5.7,3.05],[11.75,6.55,4.0],"metal"),
    element([3.45,11.05,1.9],[12.55,12.25,3.4],"ceramic",{"north":"violet"}),
    element([4.3,6.45,12.3],[11.7,9.2,13.2],"socket"),
])
model("etching_board_gate_cap",[element([2,4.2,.3],[14,10.1,1.1],"dark")])
structure("etching_platen",[dict(apply=rotated("etching_platen_open","north"))]+[
    case(rotated("etching_platen_link",side),formed="true",**{side:"true"}) for side in ("north","east","south","west")
])
for name in ("etching_laminator","etching_board_gate"):
    states=[]
    for f in FACES:
        states.extend([case(rotated(name+"_open",f),facing=f),case(rotated(name+"_cap",f),formed="true",facing=f,**{f:"true"})])
        if name=="etching_laminator":
            states.extend(case(rotated(name+"_charge_"+str(i),f),formed="true",facing=f,stroke=str(i),**{f:"false"}) for i in range(1,5))
    structure(name,states)

for name,(pattern,ingredients) in {
    "etching_platen":([" P ","GIG","III"],{'P':'veilmatics:silica_plate','G':'minecraft:glass','I':'veilmatics:iron_plate'}),
    "etching_laminator":(["MGM","ICI","PPP"],{'M':'veilmatics:copper_strip','G':'veilmatics:steel_gear','I':'veilmatics:iron_plate',
                         'C':'veilmatics:motor_coil','P':'veilmatics:precision_bearing'}),
    "etching_board_gate":([" G ","CPC","III"],{'G':'minecraft:glass','C':'veilmatics:copper_strip','P':'minecraft:hopper','I':'veilmatics:iron_plate'})
}.items():
    q="veilmatics:"+name
    put(DATA/f"recipe/{name}.json",{"type":"minecraft:crafting_shaped","pattern":pattern,"key":ingredients,"result":{"id":q,"count":1}})
    put(DATA/f"advancement/recipes/{name}.json",{"parent":"minecraft:recipes/root",
        "criteria":{"has_part":{"trigger":"minecraft:inventory_changed","conditions":{"items":[{"items":"veilmatics:iron_plate"}]}},
        "crafted":{"trigger":"minecraft:recipe_unlocked","conditions":{"recipes":q}}},
        "requirements":[["has_part","crafted"]],"rewards":{"recipes":[q]}})
    put(DATA/f"loot_table/blocks/{name}.json",{"type":"minecraft:block","pools":[{"rolls":1,
        "condition":{"type":"minecraft:survives_explosion"},"entries":[{"type":"minecraft:item","name":q}]}]})
