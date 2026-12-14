"""Build the self-contained alpha.6 field guide from client captures and game data."""
from base64 import b64encode
from html import escape
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources"
SHOTS = {
    "main": ("主菜单", "从「创建新的世界」进入开拓流程。「试玩作坊」会单独创建一个短教程存档。"),
    "create": ("新建世界", "默认「工业原野」支持任意种子。留空随机生成，输入种子则按种子生成地貌与出生点。"),
    "pause": ("暂停", "游戏内按 Esc 打开暂停菜单，点「设置」进入同一套选项。"),
    "settings": ("设置", "顶部横栏可直接切换游戏、显示、声音、按键与辅助。点「完成」或按 Esc 返回。"),
    "video": ("显示", "在屏幕、画质与偏好之间快速定位，调整界面比例、视距和画质。"),
    "audio": ("声音", "顶部调整主音量，下面可分别调节各类音量、输出设备和字幕。"),
    "controls": ("按键", "进入按键绑定，核对开拓手册与作坊快捷键。"),
    "access": ("辅助", "切换高对比度、文本背景或视角摇晃，按需调整视觉效果。"),
    "camp": ("出生据点", "先找青白棚。棚下的工作台和双炉是第一条产线的起点。"),
    "guide": ("开拓手册", "按 K 查看当前目标、矿点与营地坐标。向东走 X 增大，向南走 Z 增大。"),
    "industry": ("月钢产线", "先接通水力，再检查压机的进出料桶。灌注机上方留空，夜间收集月能。"),
    "belt": ("传送带", "检查箭头与接收端。转弯处保持平坦，上下坡各留足水平距离。"),
}
GOALS = ("原木 4", "铁矿 16", "铜矿 4", "铁锭 15", "铜锭 5", "铺带 2", "铁板 8", "晶簇 1",
         "魔钢 4", "改造 1", "增产 24 板", "累计 16 钢")
TIPS = {
    "shaft": "点压机东侧，沿同一轴线接 1 至 8 根轴。",
    "belt": "从后方取料。青色混凝土两格各铺一段，箭头都朝北。",
    "mechanical_press": "站在黄格北边面朝南放置。压机出口朝北，南侧供铁锭。",
    "water_wheel": "点轴的东端安装。让流水经过轮缘，静止水源无法驱动。",
    "moon_infuser": "站在紫格北边面朝南放置。露天夜间储能，白天可用余量。",
    "shaft_from_plates": "有铁板后换这组配方，一次可得八根轴。",
    "chute": "从上方或同层带接货，正下方放传送带或木桶。",
    "splitter": "后方进料，前、左、右轮流输出，跳过堵塞的出口。",
    "sluice": "侧面紧贴流水，下方放桶。每 20 秒出一粒，三铁一铜循环。",
}
ITEMS = dict(iron_ingot="铁锭", copper_ingot="铜锭", planks="木板", shaft="轴", iron_plate="铁板",
             cobblestone="圆石", amethyst_shard="碎片", barrel="木桶", moon_steel="魔钢", belt="带")


def gallery():
    buttons, images = [], []
    for key, (name, tip) in SHOTS.items():
        path = ROOT / "docs/screenshots" / f"frontier-{key}.png"
        if not path.is_file():
            continue
        first = not buttons
        buttons.append(f'<button aria-pressed="{str(first).lower()}">{name}</button>')
        data = b64encode(path.read_bytes()).decode("ascii")
        hidden = "" if first else "hidden"
        images.append(f'<figure {hidden}><button class="shot" aria-label="放大{name}">'
                      f'<img alt="{name}实拍" src="data:image/png;base64,{data}"></button>'
                      f'<figcaption>{tip}</figcaption></figure>')
    if not images:
        return ""
    return ('<section id="gallery" aria-label="客户端实拍"><div class="tabs">' + "".join(buttons)
            + '</div><div aria-live="polite">' + "".join(images)
            + '</div><small>点击画面查看原图 · 左右方向键切图</small></section>')


def tasks(lang):
    for i, goal in enumerate(GOALS):
        name, _, action, tip = [escape(lang[f"frontier.veilmatics.{i}.{j}"]) for j in range(4)]
        yield (f'<details><summary><span>{i+1:02}</span>{name}<b>{goal}</b></summary>'
               f'<p>{action}</p><p>{tip}</p></details>')


def recipes(lang):
    for key, tip in TIPS.items():
        recipe = json.loads((RES / f"data/veilmatics/recipe/{key}.json").read_text(encoding="utf-8"))
        product = recipe["result"]
        title = escape(lang["block." + product["id"].replace(":", ".")])
        ingredients = {k: ITEMS[v.split(":")[1]] for k, v in recipe["key"].items()}
        cells = "".join(f'<span>{ingredients.get(c, "")}</span>' for row in recipe["pattern"] for c in row)
        yield (f'<article><h3>{title} <b>× {product["count"]}</b></h3>'
               f'<div class="craft">{cells}</div><p>{tip}</p></article>')


PAGE = """<!doctype html>
<html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>虚境 · 从营地到月钢 | 开拓手册</title>
<style>
:root{color-scheme:dark;--gold:#ffca86;--mint:#8ee7ce;--line:#30555e;--panel:#0c2330}
*{box-sizing:border-box}body{margin:auto;padding:0 clamp(14px,4vw,58px) 48px;max-width:1290px;background:radial-gradient(ellipse at 82% 0,#173d47 0,transparent 620px),#06121d;color:#e9f5ef;font:16px/1.7 system-ui,sans-serif}
a,button{color:inherit;font:inherit}button,summary{cursor:pointer}a{text-decoration:none}button{border:1px solid var(--line);background:#0c2430;padding:5px 13px}
a:hover,summary:hover,button:hover{color:var(--gold)}:focus-visible{outline:2px solid var(--gold);outline-offset:3px}
header,nav,.tabs,summary,footer{display:flex;align-items:center;gap:12px;flex-wrap:wrap}
header,footer{justify-content:space-between;border-bottom:1px solid var(--line);padding:17px 0;font-size:14px}
strong,b,kbd{color:var(--gold)}strong{letter-spacing:.13em}nav{gap:18px}
main{display:grid;grid-template-columns:1fr 2.1fr;gap:4%;align-items:center;margin:42px 0}
h1,h2,h3,p,figure{margin:0}h1{font-size:clamp(34px,4.25vw,58px);line-height:1.22;letter-spacing:.025em;margin:15px 0 20px}
h1 em{font-style:normal;color:var(--mint)}h2{font-size:24px;padding:25px 0 14px;border-top:1px solid var(--line);margin-top:34px}
h2 span,summary span,small{font:13px/1.6 ui-monospace,monospace;color:var(--mint);letter-spacing:.06em}
h2 span{margin-right:14px}p,figcaption{color:#bed3d6;margin-top:8px}p{overflow-wrap:anywhere}
.lead a{display:inline-block;background:#ffc589;color:#231a16;padding:9px 20px;margin-top:22px;font-weight:700}
.tabs{display:grid;grid-template-columns:repeat(6,minmax(0,1fr));gap:5px;margin-bottom:9px;font-size:14px}.tabs button{flex:auto;padding:5px 8px}
[aria-pressed=true]{border-color:#7fe1ca;background:#174846;color:#dffbef}
.shot{display:block;width:100%;padding:0;cursor:zoom-in}img{display:block;width:100%}figcaption{font-size:15px}
#gallery small{color:#90aeb7}.grid{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:12px}
article,details{background:var(--panel);border:1px solid #234550;padding:18px}h3{font-size:18px}
article p,details p{font-size:15px}.tasks{grid-template-columns:repeat(2,minmax(0,1fr));align-items:start;margin-top:15px}
summary{list-style:none;gap:9px;font-weight:600}summary::-webkit-details-marker{display:none}summary b,h3 b{margin-left:auto;font-size:14px;font-weight:500}
summary:after{content:'+';color:var(--mint)}details[open] summary:after{content:'−'}details{padding:12px 16px}
details[open]{border-color:#59948d}details p+p{color:var(--mint)}
kbd{border:1px solid #537784;border-bottom-width:2px;padding:1px 5px;background:#081924;font-size:14px}
.craft{display:grid;grid-template-columns:repeat(3,1fr);gap:3px;margin:13px 0 8px}
.craft span{background:#153844;color:#def2eb;text-align:center;font-size:14px;line-height:31px;min-height:31px}
.craft span:empty{background:#071924}footer{margin-top:34px;color:var(--mint)}
dialog{width:96vw;max-width:none;height:94vh;max-height:none;background:#06121d;padding:8px;border:1px solid var(--line)}
dialog::backdrop{background:#000c}dialog div{height:calc(100% - 48px);overflow:auto;margin-top:8px}dialog img{width:auto;max-width:none}
@media(max-width:930px){main{grid-template-columns:1fr;gap:21px;margin:24px 0}.grid:not(.tasks){grid-template-columns:repeat(2,minmax(0,1fr))}h1 br{display:none}.lead a{display:none}}
@media(max-width:680px){.grid,.grid:not(.tasks){grid-template-columns:1fr;gap:8px}h2{font-size:21px}summary{font-size:15px;gap:6px}details{padding:12px 9px}nav{gap:13px}h1{font-size:30px;margin:7px 0}.tabs{grid-template-columns:repeat(4,minmax(0,1fr))}.tabs button{padding:5px 1px}header{gap:7px}p{font-size:15px}}
@media(max-width:345px){.tabs{grid-template-columns:repeat(3,minmax(0,1fr))}}
</style>
<header id="top"><strong>VEILMATICS　虚境</strong><nav><a href="#start">安装建档</a><a href="#goals">12 项目标</a><a href="#line">生产线</a><a href="#keys">操作</a></nav></header>
<main><div class="lead"><small>开拓手册　 /　 ALPHA.6</small><h1>从营地<br><em>到月钢</em></h1>
<p>砍下棚里的第一根原木，借水力把铁锭冲成板。等到夜幕降临，让月光灌注机炼出第一块魔钢。</p>
<a href="#goals">查找当前目标 ↓</a></div>@GALLERY@</main>
<h2 id="start"><span>01</span>安装与建档</h2><div class="grid">
<article><h3>准备独立实例</h3><p>用 Java 25 启动 Minecraft Java 版 26.4，安装 NeoForge 26.4.0.31-beta。将 Veilmatics-0.1.0-alpha.6.jar 放入实例的 mods 目录，启动游戏。</p></article>
<article><h3>选择「工业原野」</h3><p>点「创建新的世界」，保留默认工业原野和生存模式。后台准备数据时可以改名称和种子，留空随机生成。点「创建世界」后等待加载。</p></article>
<article><h3>其他世界类型</h3><p>点世界类型可切换到「虚境自然」，保留原版地形生成与开拓任务。「原版标准」沿用原版出生点和规则。数据包等选项在「原版高级设置」。</p></article>
</div>
<p><strong>工业原野</strong> 按种子生成平原、森林、河谷和山丘，不生成原版主世界建筑与地牢。单人开拓世界有据点、矿点和订单，死亡保留物品，关闭生物破坏与无限水源。</p>
<p><strong>新建专服</strong> 在首次生成世界前，将 server.properties 的 <code>level-type</code> 设为 <code>veilmatics:industrial</code>，用 <code>level-seed</code> 指定种子或留空。请使用新的世界目录。专服使用工业地形，单人营地和手册任务不随预设启用。</p>
<h2 id="goals"><span>02</span>12 项开拓目标</h2>
<p>单人进入工业原野或虚境自然后按 <kbd>K</kbd> 看进度。矿点方位随世界变化，按手册目标坐标寻找。点下方任一目标展开做法。前期建议多采些铁，整条线至少准备 39 份粗铁。</p>
<div class="grid tasks">@TASKS@</div>
<h2 id="line"><span>03</span>从南向北铺线</h2>
<div class="grid"><article><h3>南端 · 送料</h3><p>灰格放木桶。最南桶只放铁锭，青色混凝土两格各铺一段朝北的传送带，将铁锭送进压机南邻的桶。</p></article>
<article><h3>中段 · 水力冲板</h3><p>黄格放压机，压机出口朝北。东侧接轴和水车。先收 8 张板，拿出 2 张做灌注机，余下放回共用桶。</p></article>
<article><h3>北端 · 露天灌注</h3><p>共用桶北边的紫格放灌注机，再往北放木桶收钢。每板炼一钢。用一块钢右击压机，每板用时从 2.5 秒缩短至 1.25 秒。</p></article></div>
<h2><span>04</span>工作台配方</h2>
<p>按图摆放，深色空格留空。轴是传动轴，带是基础传送带，碎片取自成熟紫水晶簇。木桶左右两列放木板，中列上下放木台阶。</p>
<div class="grid" style="margin-top:15px">@RECIPES@</div>
<h2 id="keys"><span>05</span>默认操作</h2><div class="grid">
<article><h3>跟随与采矿</h3><p><kbd>V</kbd> 切换原版与作坊视角。作坊中用 <kbd>H</kbd> 切换攻击与建造，建造时左键拆、右键放。采矿或安装侧轴时可切到原版。</p></article>
<article><h3>镜头与选取</h3><p><kbd>Z</kbd> / <kbd>X</kbd> 旋转镜头。滚轮缩放，Ctrl 加滚轮换快捷栏。跟随时 Ctrl 加左键锁定设备，空手右击查状态。</p></article>
<article><h3>批量施工</h3><p><kbd>B</kbd> 进入规划，WASD 移镜头。<kbd>G</kbd> 固定折点，<kbd>R</kbd> 换走向，Shift 加滚轮升降层。检查材料、距离和支撑后按 Enter 提交。</p></article></div>
<footer>VEILMATICS　 /　 0.1.0-alpha.6<a href="#top">回到顶部 ↑</a></footer>
<dialog aria-label="实拍原图"><button>关闭原图　Esc</button><div><img alt=""></div></dialog>
<script>
const tabs=[...document.querySelectorAll('.tabs button')], shots=[...document.querySelectorAll('figure')];
const modal=document.querySelector('dialog'), original=modal.querySelector('img');
let current=0;
function zoom(){
 const img=shots[current].querySelector('img');
 original.src=img.src; original.alt=img.alt;
 if(!modal.open)modal.showModal();
 const box=modal.querySelector('div');
 box.scrollLeft=(img.naturalWidth-box.clientWidth)/2;
 box.scrollTop=(img.naturalHeight-box.clientHeight)/2;
}
function select(i){
 current=(i+tabs.length)%tabs.length;
 tabs.forEach((t,k)=>{t.setAttribute('aria-pressed',k===current);shots[k].hidden=k!==current});
 if(modal.open)zoom();
}
tabs.forEach((t,k)=>{t.onclick=()=>select(k);shots[k].querySelector('button').onclick=zoom});
modal.querySelector('button').onclick=()=>modal.close();
document.addEventListener('keydown',e=>{
 if(!tabs.length||e.altKey||e.metaKey||e.ctrlKey||!['ArrowLeft','ArrowRight'].includes(e.key))return;
 if(!modal.open&&document.querySelector('#gallery').getBoundingClientRect().bottom<0)return;
 e.preventDefault(); select(current+(e.key==='ArrowRight'?1:-1));
});
</script></html>"""


def main():
    lang = json.loads((RES / "assets/veilmatics/lang/zh_cn.json").read_text(encoding="utf-8"))
    page = PAGE.replace("@TASKS@", "".join(tasks(lang))).replace("@RECIPES@", "".join(recipes(lang)))
    output = ROOT / "build/Veilmatics-Frontier.html"
    output.parent.mkdir(exist_ok=True)
    output.write_text(page.replace("@GALLERY@", gallery()), encoding="utf-8")
    print(output)


if __name__ == "__main__":
    main()
