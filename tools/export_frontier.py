"""Build the offline field guide. Use compact WebP images when Pillow supports them."""
from base64 import b64encode
from html import escape
from io import BytesIO
import json
from pathlib import Path

try:
    from PIL import Image, features
except ImportError:
    Image = None

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources"
SHOTS = {
    "main": ("主菜单", "选「创建新的世界」开始开拓。想先学铺带，进「试玩作坊」另开教学存档。"),
    "create": ("新建世界", "默认世界为「工业原野」。种子留空时随机生成，填入相同种子可重现地貌与出生点。"),
    "pause": ("暂停", "按 Esc 打开菜单。单人选「保存并退出」，下次从「游戏存档」继续。联机时选「断开连接」。"),
    "settings": ("设置", "主菜单和暂停菜单都能进入「设置」。在「游戏」页调视场角、换语言或打开资源包。顶部可直接切换分类，按 Esc 回到原来的菜单。"),
    "language": ("语言", "在「设置 → 游戏」点地球图标，输入语言名称、地区或代码筛选。选中后点「应用」切换语言。点「取消」或按 Esc 保留原设置。"),
    "video": ("显示", "在「屏幕」调界面尺寸和亮度，在「画质」调视距。「偏好」里可以开关高对比度、视角摇晃和自动保存指示器。"),
    "audio": ("声音", "先调主音量，再逐项调整音效。这里也能开关隐藏式字幕和复述功能。听不到声音时，检查输出设备。"),
    "controls": ("按键", "在这里调整自动跳跃、疾跑和复述功能快捷键。点「按键绑定」改键，录入时按 Esc 清除当前绑定，点「重置」可恢复。"),
    "access": ("辅助", "想集中调整字幕、复述功能、高对比度和文本背景，可直接进「设置 → 辅助」。高对比度模式使用原版控件外观。"),
    "camp": ("出生据点", "先找青白棚。棚下的工作台和双炉是第一条产线的起点。"),
    "guide": ("开拓手册", "按 K 查看当前目标、矿点与营地坐标。向东走 X 增大，向南走 Z 增大。"),
    "industry": ("月钢产线", "先接通水力，再检查压机的进出料桶。灌注机上方留空，夜间收集月能。"),
    "belt": ("传送带", "检查箭头与接收端。转弯处保持平坦，上下坡各留足水平距离。"),
}
GOALS = ("原木 4", "铁矿 16", "铜矿 4", "铁锭 15", "铜锭 5", "铺带 2", "铁板 8", "晶簇 1",
         "魔钢 4", "改造 1", "增产 24 板", "累计 16 魔钢", "钢板 4", "改带 2", "充匣 2", "取匣 2")
TIPS = {
    "shaft": "点压机东侧，沿同一轴线接 1 至 8 根轴。",
    "belt": "从后方取料。青色混凝土两格各铺一段，箭头都朝北。",
    "mechanical_press": "站在黄格北边面朝南放置。压机出口朝北，南侧供铁锭。",
    "water_wheel": "点轴的东端安装。让流水经过轮缘，静止水源无法驱动。",
    "moon_infuser": "站在紫格北边面朝南放置。露天夜间储能，白天可用余量。",
    "shaft_from_plates": "有铁板后换这组配方，一次可得八根轴。",
    "chute": "从上方或同层带接货，正下方放传送带或木桶。",
    "splitter": "后方进料，默认前、左、右轮流输出。主手留空，副手拿样品，潜行右击筛选：同类直行，其余走两侧，堵住时等待，不串线。双手留空潜行右击清除。",
    "sluice": "侧面紧贴流水，下方放桶。每 20 秒出一粒，三铁一铜循环。",
    "alloy_furnace": "后桶放铁板，顶桶放煤或木炭，前桶收钢板。一份燃料够炼四张。",
    "moon_drive": "手持右击已铺好的带。每格最少停留 4 刻。拆带会返还驱动器。",
    "moon_cell": "露天灌注机从后桶取空匣，前桶收满匣。每个满匣能灌注八张铁板。",
    "mechanical_lift": "选做。竖直叠 1–4 节，底节侧面接轴和流水驱动的水车。下方进料，顶部出料。",
    "moon_resonator": "选做。侧接轴和流水驱动的水车，后桶放空匣，前桶收满匣。室内白天也能充能。",
}
ITEMS = dict(iron_ingot="铁锭", copper_ingot="铜锭", planks="木板", shaft="轴", iron_plate="铁板",
             cobblestone="圆石", amethyst_shard="碎片", barrel="木桶", moon_steel="魔钢", belt="带",
             furnace="熔炉", steel_plate="钢板", moon_drive="驱动器", chute="滑道")


def encode_shot(key):
    path = ROOT / "docs/screenshots" / f"frontier-{key}.png"
    if Image is None or not features.check("webp"):
        return "data:image/png;base64," + b64encode(path.read_bytes()).decode("ascii")
    # Retain crisp, full-size menu lettering. Reduce the three detailed landscape views.
    landscape = key in {"camp", "industry", "belt"}
    with Image.open(path) as capture:
        if landscape:
            capture.thumbnail((1280, 800), Image.Resampling.LANCZOS)
        output = BytesIO()
        capture.save(output, "WEBP", quality=84, lossless=not landscape and key not in {"guide", "pause"})
    return "data:image/webp;base64," + b64encode(output.getvalue()).decode("ascii")


def gallery():
    buttons, images = [], []
    for key, (name, tip) in SHOTS.items():
        buttons.append(f'<button aria-controls="shot-{key}">{name}</button>')
        images.append(f'<figure id="shot-{key}"><img alt="{name}实拍" src="{encode_shot(key)}">'
                      f'<figcaption><b>{name}</b>{tip}</figcaption></figure>')
    return ('<section id="gallery" aria-label="游戏实拍"><div class="tabs" hidden>' + "".join(buttons)
            + '</div><div class="photos" aria-live="polite">' + "".join(images)
            + '</div><small hidden>点图放大局部，拖动画面查看细节。</small></section>')


def tasks(lang):
    # The in-game Fieldbook substitutes the player's key bindings here.
    def label(i, j):
        text = lang[f"frontier.veilmatics.{i}.{j}"]
        for index, key in enumerate(("V", "H", "鼠标右键"), start=1):
            text = text.replace(f"%{index}$s", key)
        return escape(text)

    for i, goal in enumerate(GOALS):
        name, action, tip = (label(i, j) for j in (0, 2, 3))
        yield (f'<details open><summary><span>{i+1:02}</span>{name}<b>{goal}</b></summary>'
               f'<p>{action}</p><p>{tip}</p></details>')


def recipes(lang):
    for key, tip in TIPS.items():
        recipe = json.loads((RES / f"data/veilmatics/recipe/{key}.json").read_text(encoding="utf-8"))
        product = recipe["result"]
        name = product["id"].replace(":", ".")
        title = escape(lang.get("block." + name) or lang["item." + name])
        ingredients = {k: ITEMS[v.split(":")[1]] for k, v in recipe["key"].items()}
        rows = ["".join(f'<td>{ingredients[c] if c != " " else "空"}</td>' for c in row)
                for row in recipe["pattern"]]
        cells = "".join(f'<tr>{row}</tr>' for row in rows)
        yield (f'<article id="recipe-{key}"><h3>{title} <b>× {product["count"]}</b></h3>'
               f'<table class="craft" aria-label="{title}配方">{cells}</table><p>{tip}</p></article>')


PAGE = """<!doctype html>
<html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>虚境 · 从营地到月钢 | 开拓手册</title>
<style>
:root{color-scheme:light;--paper:#f7ebd1;--ink:#242124;--rule:#ac9674;--oxide:#913718;--green:#26594c}
*{box-sizing:border-box}body{margin:auto;padding:0 clamp(14px,4vw,54px) 40px;max-width:1230px;background:var(--paper);color:var(--ink);font:16px/1.7 system-ui,sans-serif}
h1,h2,h3,p,figure{margin:0}h1,h2,h3,header strong{font-family:"Songti SC","Noto Serif CJK SC",serif}
a,button{color:inherit;font:inherit}button,summary{cursor:pointer}a{text-underline-offset:.25em}a:hover,summary:hover{color:var(--oxide)}
:focus-visible{outline:3px solid var(--oxide);outline-offset:3px}button{border:0;background:none;padding:6px 8px}
header,nav,summary,footer{display:flex;align-items:center;gap:12px;flex-wrap:wrap}
header,footer{justify-content:space-between;border-bottom:4px double var(--ink);padding:12px 0;font-size:15px}
header strong{font-size:18px}strong,b{color:var(--oxide)}nav{gap:20px}nav a{padding:5px 0}
.lead{margin:24px 0}.lead small,footer,h2 span,summary span{font:14px/1.6 ui-monospace,monospace;color:var(--oxide)}
h1{font-size:clamp(32px,5vw,58px);line-height:1.24;margin:8px 0 13px}
h2{font-size:24px;line-height:1.4;border-top:2px solid var(--ink);margin:34px 0 14px;padding-top:12px;scroll-margin-top:12px}
h2 span{margin-right:14px}h3{font-size:18px}p,figcaption{margin-top:8px;overflow-wrap:anywhere}
main{margin:28px 0}main>*{min-width:0}figure{margin-bottom:18px}figcaption b{margin-right:10px}
img,.shot{display:block;width:100%}.shot{padding:0;cursor:zoom-in}
#gallery img{border:3px solid var(--ink)}#gallery small{color:var(--green)}
.tabs{display:flex;flex-wrap:wrap;border-block:1px solid var(--ink);margin-bottom:10px}
.tabs button{flex:1 0 14%;font-size:15px;padding:6px 1px;min-height:42px}
.tabs button:hover{background:#e3ceac}.tabs [aria-pressed=true],.tabs [aria-pressed=true]:hover{background:var(--ink);color:#ffa552;font-weight:700}
[hidden],dialog:not([open]){display:none}.live figure{margin:0}
.grid{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:20px 30px}
.tasks{grid-template-columns:repeat(2,minmax(0,1fr));row-gap:0;align-items:start;margin-top:15px}
article,details{break-inside:avoid}details{border-top:1px solid var(--rule)}details[open]{padding-bottom:12px}
summary{list-style:none;gap:9px;font-weight:600;padding:10px 0}summary::-webkit-details-marker{display:none}
summary b,h3 b{margin-left:auto;font:15px/1.5 ui-monospace,monospace}
summary:after{content:'+';color:var(--green)}details[open] summary:after{content:'−'}
details p{margin-top:0}details p+p{color:var(--green);margin-top:4px}
kbd{font:15px ui-monospace,monospace;border:1px solid var(--rule);border-bottom-width:2px;padding:1px 5px}
.craft{width:100%;table-layout:fixed;border-collapse:collapse;margin:8px 0}
.craft td{background:#ebdab8;border:1px solid var(--rule);text-align:center;font-size:15px;height:34px}
footer{margin-top:34px;border-top:4px double var(--ink);border-bottom:0}
dialog{width:96vw;max-width:none;height:94vh;height:94dvh;max-height:none;background:var(--ink);color:var(--paper);padding:8px;border:0}
dialog::backdrop{background:#000c}dialog div{height:calc(100% - 50px);overflow:auto;margin-top:8px}
dialog img{width:auto;max-width:none;margin:auto}dialog button:focus-visible{outline-color:#ffa552}
@media(min-width:931px){
 .live main,.photos{display:grid;grid-template-columns:1fr 1fr;gap:24px}
 .live main{grid-template-columns:1fr 2fr;align-items:center;gap:4%}.live .photos{display:block}
 .live h1{max-width:3.25em}
}
@media(max-width:930px){.grid:not(.tasks){grid-template-columns:repeat(2,minmax(0,1fr))}}
@media(max-width:680px){
 .grid,.grid:not(.tasks){grid-template-columns:1fr}h2{font-size:22px}summary{font-size:15px;gap:6px}
 nav{justify-content:space-between;gap:6px;width:100%}nav a{padding:6px 2px}
 header{gap:3px;padding-bottom:6px}.lead,main{margin:14px 0}h1{margin:5px 0}
 .tabs button{flex-basis:25%;min-height:40px}
 .tabs button:nth-child(n+5):nth-child(-n+9){flex-basis:20%}
}
</style>
<header id="top"><strong>虚境　VEILMATICS</strong><nav aria-label="目录"><a href="#start">建档</a><a href="#goals">目标</a><a href="#line">产线</a><a href="#recipes">配方</a><a href="#keys">操作</a></nav></header>
<main><div class="lead"><small>开拓手册　@VERSION@</small><h1>从营地到月钢</h1>
<p>第一夜收四块魔钢，给合金炉留两张铁板。再用月晶匣把月能带进厂房，让灌注机白天也能开工。</p>
<small>图集为早期 12 项版本实拍。当前目标和配方见下方。</small>
</div>@GALLERY@</main>
<h2 id="start"><span>01</span>安装与建档</h2><div class="grid">
<article><h3>准备独立实例</h3><p>用 Java 25 启动 Minecraft Java 版 26.4，安装 NeoForge 26.4.0.31-beta。将 Veilmatics-@VERSION@.jar 放入实例的 mods 目录，启动游戏。</p></article>
<article><h3>选择「工业原野」</h3><p>点「创建新的世界」，保留默认工业原野和生存模式。后台准备数据时可以改名称和种子，留空随机生成。点「创建世界」后等待加载。</p></article>
<article><h3>其他世界类型</h3><p>点世界类型可切换到「虚境自然」，保留原版地形生成与开拓任务。「原版标准」沿用原版出生点和规则。数据包等选项在「原版高级设置」。</p></article>
</div>
<p><strong>工业原野</strong> 按种子生成平原、森林、河谷和山丘，不生成原版主世界建筑与地牢。单人开拓世界有据点、矿点和订单，死亡保留物品，关闭生物破坏与无限水源。</p>
<p><strong>新建专服</strong> 在首次生成世界前，将 server.properties 的 <code>level-type</code> 设为 <code>veilmatics:industrial</code>，用 <code>level-seed</code> 指定种子或留空。请使用新的世界目录。专服使用工业地形，单人营地和手册任务不随预设启用。</p>
<h2 id="goals"><span>02</span>@GOAL_COUNT@ 项开拓目标</h2>
<p>单人进入工业原野或虚境自然后按 <kbd>K</kbd> 看进度。下文的页码、图示和坐标指游戏内手册，按键为默认值。离线可直接查<a href="#recipes">工作台配方</a>。</p>
<p>双机路线备 39 份粗铁、11 份粗铜和 3 个紫水晶碎片。第一夜收齐 4 块魔钢后就能做第 13–16 项，不必等第 12 项完成。</p>
<div class="grid tasks">@TASKS@</div>
<h2 id="line"><span>03</span>从南向北铺线</h2>
<div class="grid"><article><h3>南端 · 送料</h3><p>灰格放木桶。最南桶只放铁锭，青色混凝土两格各铺一段朝北的传送带，将铁锭送进压机南邻的桶。</p></article>
<article><h3>中段 · 水力冲板</h3><p>黄格放压机，出口朝北。东侧接轴和水车。头 8 张铁板用 2 张做灌注机，留 2 张造炉，只给共用桶放回 4 张。</p></article>
<article><h3>北端 · 露天灌注</h3><p>共用桶北边的紫格放灌注机，再往北放木桶收魔钢。用一块魔钢右击压机。先拆走灌注机，再冲 24 张铁板，免得它继续取板。</p></article>
<article><h3>分料 · 先炼钢板</h3><p>用预留的两张造<a href="#recipe-alloy_furnace">合金炉</a>。新压的 24 张中，4 张入炉，2 张造室内灌注机，17 张留给试产，余 1 张备用。</p></article>
<article><h3>改造 · 带速和储能</h3><p>用 1 张钢板做四个<a href="#recipe-moon_drive">月钢驱动器</a>，改装两段带。用 2 张钢板做一对<a href="#recipe-moon_cell">月晶匣</a>。装回露天机，夜间充满两匣。</p></article>
<article><h3>白班 · 回收空匣</h3><p>室内机朝北，初始月能为零。西桶放两满匣、南桶放 17 张铁板，等北桶收齐 16 块魔钢。东桶应有两个空匣，南桶还剩一张铁板。换匣记账早于成品交付。</p></article></div>
<h2 id="recipes"><span>04</span>工作台配方</h2>
<p>按图摆放，标「空」的格子和多余的行留空。轴是传动轴，带是基础传送带，碎片取自成熟紫水晶簇。木桶左右两列放木板，中列上下放木台阶。</p>
<div class="grid" style="margin-top:15px">@RECIPES@</div>
<h2 id="keys"><span>05</span>默认操作</h2><div class="grid">
<article><h3>跟随与采矿</h3><p><kbd>V</kbd> 切换原版与作坊视角。作坊中用 <kbd>H</kbd> 切换攻击与建造，建造时左键拆、右键放。采矿或安装侧轴时可切到原版。</p></article>
<article><h3>镜头与选取</h3><p><kbd>Z</kbd> / <kbd>X</kbd> 旋转镜头。滚轮缩放，Ctrl 加滚轮换快捷栏。跟随时 Ctrl 加左键锁定设备，空手右击查状态。</p></article>
<article><h3>批量施工</h3><p><kbd>B</kbd> 进入规划，WASD 移镜头。<kbd>G</kbd> 固定折点，<kbd>R</kbd> 换走向，Shift 加滚轮升降层。检查材料、距离和支撑后按 Enter 提交。</p></article></div>
<footer>VEILMATICS　@VERSION@<a href="#top">回到顶部 ↑</a></footer>
<dialog aria-label="放大实拍"><button>关闭　Esc</button><button data-step="-1">上一张</button><button data-step="1">下一张</button><div tabindex="0"><img alt=""></div></dialog>
<script>
const gallery=document.querySelector('#gallery'), modal=document.querySelector('dialog');
if(typeof modal.showModal==='function'){
 const tabs=gallery.querySelectorAll('.tabs button'), shots=gallery.querySelectorAll('figure');
 const original=modal.querySelector('img'), box=modal.querySelector('div');
 let current=0;
 function zoom(event){
  const img=shots[current].querySelector('img');
  const bounds=img.getBoundingClientRect();
  const x=event?.detail ? (event.clientX-bounds.left)/bounds.width : .5;
  const y=event?.detail ? (event.clientY-bounds.top)/bounds.height : .5;
  original.src=img.src; original.alt=img.alt;
  if(!modal.open)modal.showModal();
  box.scrollLeft=x*img.naturalWidth-box.clientWidth/2;
  box.scrollTop=y*img.naturalHeight-box.clientHeight/2;
 }
 function select(i){
  current=(i+tabs.length)%tabs.length;
  tabs.forEach((t,k)=>{t.setAttribute('aria-pressed',k===current);shots[k].hidden=k!==current});
  if(modal.open)zoom();
 }
 tabs.forEach((tab,i)=>{
  tab.onclick=()=>select(i);
  const img=shots[i].querySelector('img'), button=document.createElement('button');
  button.className='shot'; button.setAttribute('aria-label','放大'+img.alt);
  button.onclick=zoom; img.replaceWith(button); button.append(img);
 });
 modal.querySelector('button').onclick=()=>modal.close();
 modal.querySelectorAll('[data-step]').forEach(button=>{
  button.onclick=()=>select(current+Number(button.dataset.step));
 });
 modal.onclose=()=>shots[current].querySelector('button').focus({preventScroll:true});
 document.addEventListener('keydown',e=>{
  if(e.altKey||e.metaKey||e.ctrlKey||!['ArrowLeft','ArrowRight'].includes(e.key))return;
  if(!modal.open&&!gallery.contains(e.target))return;
  e.preventDefault(); select(current+(e.key==='ArrowRight'?1:-1));
  if(!modal.open)tabs[current].focus();
 });
 select(0);
 gallery.querySelector('.tabs').hidden=false;
 gallery.querySelector('small').hidden=false;
 document.querySelectorAll('details').forEach(item=>item.open=false);
 document.documentElement.classList.add('live');
}
</script></html>"""


def main():
    lang = json.loads((RES / "assets/veilmatics/lang/zh_cn.json").read_text(encoding="utf-8"))
    properties = (ROOT / "gradle.properties").read_text(encoding="utf-8").splitlines()
    version = next(line.split("=", 1)[1].strip() for line in properties if line.startswith("mod_version="))
    page = PAGE.replace("@VERSION@", escape(version)).replace("@GOAL_COUNT@", str(len(GOALS)))
    page = page.replace("@TASKS@", "".join(tasks(lang))).replace("@RECIPES@", "".join(recipes(lang)))
    output = ROOT / "build/Veilmatics-Frontier.html"
    output.parent.mkdir(exist_ok=True)
    output.write_text(page.replace("@GALLERY@", gallery()), encoding="utf-8")
    print(output)


if __name__ == "__main__":
    main()
