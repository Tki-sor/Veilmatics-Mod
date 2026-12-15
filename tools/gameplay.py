"""Player progression is a network of capabilities, separate from the Mod prototype."""
from dataclasses import dataclass
from html import escape
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent / "dashboard"


@dataclass(frozen=True)
class Node:
    x: int
    y: int
    w: int
    color: str
    title: str
    sub: str
    action: str
    choice: str


# Layout in a phone-width viewBox. Wider nodes collect several inputs.
NODES = {
    "site": Node(195, 211, 320, "navy", "选址与勘探", "找水流、矿源和建材，留出扩建空间",
        "地表采样、找到水流，再用木石和铁铜做起步设备。用俯视规划标出进料层、炉区和出料口。第一套机器不消耗铁板。",
        "可以先找矿，也可以先找晶体样品。简易井保障基础用水，水车仍需可用水流。基础材料有低速可持续来源。"),
    "wheel": Node(69, 298, 108, "blue", "水力传动", "水车 · 传动轴",
        "把水车架在水流上，引出传动轴接到冲压机侧面。轴接通后观察压头是否动作。",
        "轴停转就检查水流和连接。轴在转而压头不落，检查后桶有没有铁锭、前桶能否收货。冷压不看温度。"),
    "heat": Node(195, 298, 108, "amber", "热坯供料", "滑道 · 带 · 炉",
        "规划中的热加工路线。用滑道和输送带把铁锭送入中空加热炉。现有合金炉只把铁板炼成钢板，不给压机预热。",
        "热坯途中变暗时先缩短运输距离。若炉前积料、压头空等，再考虑增加供热或扩大炉膛。"),
    "moon": Node(321, 298, 108, "purple", "月晶采能", "候选魔力来源",
        "在野外寻找晶体，观察月光下的充能现象，收集一批可重复补充的样品。月晶是当前的示例材料。",
        "先做机械线也能出铁板。提前探索可为引热试验准备魔力，或把样品留给后续储能实验。"),
    "press": Node(132, 388, 234, "amber", "热冲压作坊", "热坯与轴动力汇合，压出铁板",
        "把热坯送入有动力的冲压机，让铁板进入成品箱。首批板材可用于分流器、扩建件和新一组设备。",
        "供热有余量就加长炉膛，不能停产就用蓝图并联第二座炉，燃料紧张就试引热纹。三种方法可组合。对比相同时间的产量、燃耗和占地。"),
    "glyph": Node(321, 388, 108, "purple", "引热纹", "可选 · 预热",
        "候选工艺。用一对刻纹铜片把压制后铁板的余热送回炉前冷锭。第一批仍要点火，晶体耗尽后普通炉子继续工作。",
        "若从冲压前取热，坯料可能降到加工温度以下。移动取热端，比较改造前后的等料时间和燃料用量。"),
    "steel": Node(132, 478, 234, "amber", "蒸汽与初级冶金", "锅炉驱动加工，批量生产钢坯",
        "把矿源接到破碎分选和初级冶炼。用锅炉、供水与管道把作坊扩成能批量生产钢坯和机械部件的车间。",
        "钢坯可以送去手工灌注，部件可以先用来改善供能与供料。两边可以交替扩建，观察蒸汽和供水是否够用。"),
    "charge": Node(321, 478, 108, "purple", "月晶储能", "采集与使用分开",
        "单独收集充好能的月晶，保存一批备用。记录环境和充能条件，为把灌注搬进室内做准备。",
        "可以一边建钢厂一边采能。首条连续产线需要能重复补充晶体，不能依赖一次性的开局赠品。"),
    "power": Node(69, 568, 108, "blue", "基础电力", "发电机 · 线缆",
        "接通小型发电机和线缆，把部分设备从传动轴旁移开。检查用电负载与线路容量，供电不足时观察设备降速。",
        "可以把机械设备留在河边，先用电改善远处工位的布局。自动化需要可靠供能，具体设备用何种动力由配方决定。"),
    "ritual": Node(258, 568, 234, "purple", "手工灌注", "钢坯与充能月晶制成首份样品",
        "这条手工路线仍在规划中，设想用法阵给钢坯灌注。现有配方用月光灌注机把铁板加工成月光魔钢。",
        "先保留一个能成功的手工做法作为对照。拿到第一块成品后，还要弄清哪些条件必须持续满足。"),
    "local": Node(69, 658, 108, "blue", "本地控制 Ⅰ", "温控 · 分流",
        "配置机械控制器或符文逻辑阵列。让料箱满时停料、库存下降后恢复，控制器也能负责局部温控。",
        "首版用内置条件与动作即可。机械控制可以提前使用，图中展示它和基础供能如何配合，不强制先通电。"),
    "lab": Node(258, 658, 234, "purple", "对照实验", "充能月晶入室，验证白天能否灌注",
        "分别在夜间、白天室内测试充能样品，尽量只改变一个条件。让基础实验设备按队列重复，缺料时暂停、补料后继续。",
        "若白天也能成功，就把采能和使用排在不同时段。若失败，先排除晶体耗尽和供料变化，再调整法阵。"),
    "auto": Node(195, 749, 312, "navy", "自动灌注线", "连续送入钢坯与晶体，自动收取魔法材料",
        "连接钢坯供应、晶体补给、灌注、收料与启停控制。观察一个完整补给周期，确认没有人在机器旁逐批操作也能持续生产。",
        "当前可用月晶匣把采能和生产分开。朝出料方向看，灌注机左桶进满匣，右桶收空匣。每个满匣能加工 8 张铁板。"),
    "retro": Node(195, 837, 312, "green", "用新材料改造旧厂", "首版目标  ·  测出产量、能耗或占地的改善",
        "选一条熟悉的旧线，换入魔法部件或改造工序。在同样的原料、时间和供能条件下，对比改造前后的表现。",
        "生产出的材料要解决实际问题。改善一个瓶颈后可回到作坊继续优化，也可以拓展矿区、物流或电网。"),
    "mine": Node(69, 977, 108, "amber", "矿区扩建", "采矿 · 分选",
        "把高品位但有限的矿床接上采运设施。矿源逐渐枯竭时，将新矿区接到现有加工网络。",
        "在远距离运输原矿和就地分选之间权衡。高品位资源用于扩产，持续来源用于维持基础供给。"),
    "rail": Node(195, 977, 108, "green", "运输网络", "铁路 · 机器人",
        "厂内按距离和吞吐选传送带、提升机、多车道或机器人。跨厂区的大宗运输可交给铁路。",
        "旧带线可以留作末端配送。用模块蓝图和机器人复制装卸区，先处理积压最严重的一段。"),
    "plant": Node(321, 977, 108, "blue", "模块化电厂", "锅炉 · 汽轮机",
        "按负载组合锅炉、汽轮机、发电机和冷凝回路。自然能源可作为补充，供水和管道会影响发电规模。",
        "稳定负载可增加持续出力，短时尖峰可以优先储能。先比较发电、输送和实际需求。"),
    "chem": Node(69, 1067, 108, "amber", "冶金与化工", "反应 · 分离",
        "让冶金产物和流体进入反应、分离工序，用管道和储罐连接厂区。把可利用的副产物送回原料端。",
        "可回收部分材料以减少新矿需求。普通副产物也允许丢弃，首版没有污染惩罚。"),
    "store": Node(195, 1067, 108, "green", "立体仓库", "货架 · 堆垛机",
        "用多层货架大幅提高单位面积储量，通过出入库口、搬运设备和装卸节奏保证吞吐。",
        "库容不足就加层，货物排队就增加出入口或搬运能力。小型厂房可继续用普通箱子直供。"),
    "grid": Node(321, 1067, 108, "blue", "电网与储能", "调峰 · 优先级",
        "按线路容量、距离和负载布置配电与储能。电力不足时让关键工序优先工作。",
        "储量够但瞬间带不动设备时检查放电功率。若全天都缺电，回到发电端扩建。"),
    "city": Node(195, 1159, 312, "navy", "多厂区互供", "矿区、加工厂和魔导车间共享供给",
        "让一座工厂的产物进入另一座工厂，利用跨区输送、缓存和能源网络把各厂节奏协调起来。按需求扩充专业厂区。",
        "例如矿区分选，钢厂集中成形，灌注车间按订单取料。图中三列可独立扩建，不要求先造齐大型建筑。"),
    "plc": Node(102, 1251, 172, "blue", "产线联控 Ⅱ", "库存联动 · 故障定位",
        "电子计算机或可编程控制器接管多机协调。库存低时开第二座炉，保留旧控制器的温控与停料规则。",
        "可以使用默认配置，也可以从这一级选用 NekoJS 自定义监控、调度和 JSX 面板。编程不影响主线通关。"),
    "measure": Node(288, 1251, 172, "purple", "法阵测量", "测放能节律 · 缩小符文",
        "回到早期灌注仪式，用测量仪记录晶体的放能节律。尝试把符文缩小到基板，保留一套原法阵和样品用于对照。",
        "法阵可以继续生产。研究侧可独立调整节律、输入和驱动方式，再把实验数据交给计算设备。"),
    "compute": Node(102, 1341, 172, "blue", "魔导计算 Ⅲ", "分析工艺与法阵数据",
        "升级为魔导计算机或超级计算机，分析实验数据并比较复杂工艺。多个高级任务按优先级分配共享算力。",
        "低优先级研究可以等待，本地温控和分流应持续执行。可将计算结果用于改造老厂或复现实验。"),
    "mimic": Node(288, 1341, 172, "purple", "工业复现", "可控电源 · 魔力转换",
        "用可控电源与魔力转换设备复现放能节律。拿同一批钢坯与早期仪式比较结果，让旧法术成为可复用工艺。",
        "保留传统法阵和工业驱动两种选择，按厂区条件选择用哪一种。"),
    "unity": Node(195, 1434, 312, "navy", "大统一 · 魔导工业城", "统一调度能源，旧设备经接入点继续运行",
        "让统一网络把能源转换成旧厂需要的形式。新产线可以选择法阵或工业设备驱动，老作坊照常出料。",
        "回到旧电网和产线重新分配负载。总供能、传输能力、转换容量和损耗仍然存在。大统一后可以继续扩产。"),
    "water": Node(69, 1576, 108, "future", "水利与环境", "水坝 · 水库",
        "候选方向。以落差、设施规模和可用流量估算水电出力，再评估更复杂的水库及环境联动。",
        "可与现有电网衔接，基础供水和水车无需等待大型水利。"),
    "social": Node(195, 1576, 108, "future", "多人经济", "订单 · 技术交易",
        "候选方向。让不同团队以订单、材料和技术资料建立分工。",
        "单人玩家能独立完成核心路线。多人协作、交易与市场不设为必需条件。"),
    "space": Node(321, 1576, 108, "future", "星际工业", "跨星球供给",
        "候选方向。把多厂区的供给和调度问题扩展到星际工业，评估不同环境下的能源与运输。",
        "是否引入星际物流和行星工程，取决于核心玩法的规模与性能验证。"),
    "frontier": Node(195, 1666, 356, "future", "前沿科研与行星工程", "Ⅳ 量子与集群  ·  Ⅴ 行星级计算  ·  维度与创世",
        "候选方向。Ⅳ 级量子计算机和分布式集群处理前沿研究与跨厂区调度，Ⅴ 级计算设施支持行星级工程或模拟任务。",
        "维度与创世仍是远期设想。这里展示可能的发展方向，未决定具体解锁关系或最终通关条件。"),
}

# Directed edges are planning relationships, not a list of enforced recipe unlocks.
# Points terminate just outside the target, so the arrowhead stays visible.
EDGES = [
    ("site", "wheel", "沿河建造", "path", "M119 239 V246 Q119 253 112 253 H76 Q69 253 69 260 V268"),
    ("site", "heat", "备好铁锭与燃料", "path", "M195 239 V268"),
    ("site", "moon", "采集样品", "path", "M271 239 V246 Q271 253 278 253 H314 Q321 253 321 260 V268"),
    ("wheel", "press", "机械动力", "path", "M69 326 V358"),
    ("heat", "press", "足温铁坯", "path", "M195 326 V358"),
    ("moon", "glyph", "提供魔力", "option", "M321 326 V358"),
    ("glyph", "press", "余热返回进料端", "loop", "M267 388 H251"),
    ("moon", "charge", "预先充能", "path", "M375 298 Q383 298 383 307 V469 Q383 478 377 478"),
    ("press", "steel", "铁板与扩建件", "path", "M132 416 V448"),
    ("steel", "power", "批量部件", "path", "M69 506 V538"),
    ("steel", "ritual", "钢坯", "path", "M195 506 V538"),
    ("charge", "ritual", "充能月晶", "path", "M321 506 V538"),
    ("power", "local", "用电设备接入控制", "option", "M69 596 V628"),
    ("ritual", "lab", "样品和对照组", "path", "M258 596 V628"),
    ("local", "auto", "供料与启停", "path", "M69 686 V693 Q69 701 77 701 H109 Q117 701 117 709 V719"),
    ("lab", "auto", "可重复的灌注条件", "path", "M258 686 V719"),
    ("auto", "retro", "连续产出的魔法材料", "path", "M195 777 V807"),
    ("retro", "press", "原位升级", "loop", "M39 837 H17 Q6 837 6 826 V440 Q6 431 15 431 H49 Q58 431 58 422 V418"),
    ("retro", "mine", "原料不足", "option", "M153 865 V919 Q153 929 143 929 H79 Q69 929 69 939 V947"),
    ("retro", "rail", "运输积压", "option", "M195 865 V947"),
    ("retro", "plant", "供能不足", "option", "M237 865 V919 Q237 929 247 929 H311 Q321 929 321 939 V947"),
    ("mine", "chem", "矿物深加工", "path", "M69 1005 V1037"),
    ("rail", "store", "集中转运", "path", "M195 1005 V1037"),
    ("plant", "grid", "配电与调峰", "path", "M321 1005 V1037"),
    ("chem", "mine", "回收料补充矿源", "loop", "M15 1067 Q6 1067 6 1058 V1025 Q6 1016 15 1016 H32 Q41 1016 41 1007"),
    ("chem", "city", "工艺原料", "path", "M69 1095 V1129"),
    ("store", "city", "库存缓冲", "path", "M195 1095 V1129"),
    ("grid", "city", "供能保障", "path", "M321 1095 V1129"),
    ("city", "plc", "联动多台设备", "path", "M102 1187 V1221"),
    ("city", "measure", "稳定的试验线", "path", "M288 1187 V1221"),
    ("plc", "compute", "扩大协调与分析范围", "path", "M102 1279 V1311"),
    ("measure", "mimic", "放能数据", "path", "M288 1279 V1311"),
    ("compute", "mimic", "分析工艺参数", "path", "M188 1341 H200"),
    ("compute", "unity", "能源调度与研究", "path", "M102 1369 V1404"),
    ("mimic", "unity", "可控驱动", "path", "M288 1369 V1404"),
    ("unity", "grid", "兼容旧网", "loop", "M351 1434 H372 Q384 1434 384 1422 V1118 Q384 1108 374 1108 H361 Q352 1108 352 1097"),
    ("unity", "water", "水电拓展", "option", "M153 1462 V1521 Q153 1529 145 1529 H77 Q69 1529 69 1537 V1546"),
    ("unity", "social", "协作拓展", "option", "M195 1462 V1546"),
    ("unity", "space", "工程拓展", "option", "M237 1462 V1521 Q237 1529 245 1529 H313 Q321 1529 321 1537 V1546"),
    ("space", "frontier", "远期设想", "option", "M321 1604 V1636"),
]

PALETTE = {
    "navy": ("#233252", "#233252", "#ffffff", "#dce5ff"),
    "amber": ("#fff1d9", "#efbe7a", "#853c0d", "#83481e"),
    "blue": ("#e4f0ff", "#9ec3f6", "#17498c", "#315f91"),
    "purple": ("#efe9ff", "#bca8f4", "#5932a3", "#604596"),
    "green": ("#daf6ee", "#85cfbb", "#006353", "#226958"),
    "future": ("#f2f3f8", "#abb4c8", "#424d68", "#58647d"),
}
LINES = {"path": "#51678e", "option": "#8760cb", "loop": "#008570"}


def chart():
    result = ['''<svg xmlns="http://www.w3.org/2000/svg" id="route-map" viewBox="0 0 390 1740"
      width="390" height="1740" role="group" aria-label="虚境整合包玩法路线图"
      font-family="PingFang SC, Microsoft YaHei, Noto Sans CJK SC, sans-serif" fill="#202e4a">
    <defs>
      <pattern id="rp-dots" width="13" height="13" patternUnits="userSpaceOnUse">
        <circle cx="2" cy="2" r=".65" fill="#d5ddef"/>
      </pattern>
      <linearGradient id="rp-sky" x1="0" y1="0" x2="1" y2=".35">
        <stop stop-color="#182741"/><stop offset="1" stop-color="#3b347b"/>
      </linearGradient>
    </defs>
    <rect width="390" height="1740" fill="#f8faff"/>
    <rect width="390" height="1740" fill="url(#rp-dots)"/>
    <rect width="390" height="94" fill="url(#rp-sky)"/>
    <g fill="white">
      <text x="17" y="23" font-size="11.5" letter-spacing="1.5" font-weight="bold" fill="#b2caff">VEILMATICS   /   虚境</text>
      <text x="16" y="55" font-size="24" font-weight="bold">整合包玩法路线</text>
      <text x="17" y="78" font-size="12.5" fill="#dfe4ff">从水力作坊到魔导工业城  ·  v0.2 设计稿</text>
    </g>
    <!-- Small isometric factory at moonrise -->
    <g transform="translate(309 53)">
      <path d="M-51 9 0 -17 54 9 2 35Z" fill="#a3a4ff"/>
      <path d="M-51 9v6L2 41v-6Z" fill="#6868c8"/>
      <path d="M54 9v6L2 41v-6Z" fill="#514cb7"/>
      <path d="M-42 8 -4 -11 44 10 3 30Z" fill="#6662bd"/>
      <path d="M-34 11V-8L-8 5V24Z" fill="#778bf0"/>
      <path d="M-8 5 15 -7V12L-8 24Z" fill="#444b9e"/>
      <path d="M-34 -8 -11 -20 15 -7 -8 5Z" fill="#b1c8ff"/>
      <path d="M-27 -7v-26l9 4v26Z" fill="#96a8ff"/>
      <path d="M-18 -29 -10 -33v26l-8 4Z" fill="#565fc0"/>
      <path d="M-27 -33 -19 -37 -10 -33 -18 -29Z" fill="#dfeaff"/>
      <path d="M-29 0v6l5 2.5v-6Zm9 4.5v6l5 2.5V7Z" fill="#ffdc82"/>
      <path d="M7 13v-37l15 8v37Z" fill="#8d8cea"/>
      <path d="M22 -16 37 -24V13L22 21Z" fill="#5251a8"/>
      <path d="M7 -24 22 -32 37 -24 22 -16Z" fill="#d9d9ff"/>
      <path d="M11 -14l7 4M11 -6l7 4M11 2l7 4M26 -11l7 -4M26 -3l7 -4M26 5l7 -4" stroke="#90f4ed" stroke-width="3"/>
      <path d="M54 -44a12 12 0 1 0 9 16 12 12 0 0 1-9-16" fill="#ffde99"/>
      <path d="m-47 -30 1.6 5 5 1.5-5 1.5-1.6 5-1.6-5-5-1.5 5-1.5ZM13 -46l1 3 3 1-3 1-1 3-1-3-3-1 3-1Z" fill="#fff"/>
    </g>''']
    for kind, color in LINES.items():
        result.append(f'<defs><marker id="rp-{kind}" viewBox="0 0 8 8" refX="7" refY="4" markerWidth="8" markerHeight="8" markerUnits="userSpaceOnUse" orient="auto"><path d="M0 0L8 4 0 8Z" fill="{color}"/></marker></defs>')
    for x, (kind, label) in zip((16, 144, 268), (("path", "工艺衔接"), ("option", "可选发展"), ("loop", "回流改造"))):
        dash = 'stroke-dasharray="4 3"' if kind == 'option' else ''
        result.append(f'<path d="M{x} 115h26" stroke="{LINES[kind]}" stroke-width="2" {dash} marker-end="url(#rp-{kind})"/><text x="{x+34}" y="119" font-size="12.5">{label}</text>')
    for y, name, sub in [(157, "01   作坊与魔法", "首版目标"), (904, "02   工业协作", "按瓶颈扩建"), (1504, "03   长期候选", "未定解锁顺序")]:
        result.append(f'<text x="15" y="{y}" font-size="16" font-weight="bold">{name}</text><text x="375" y="{y}" font-size="12.5" fill="#546583" text-anchor="end">{sub}</text>')
    for source, target, _, kind, path in EDGES:
        dash = 'stroke-dasharray="4 4"' if kind == 'option' else ''
        result.append(f'<path data-from="{source}" data-to="{target}" d="{path}" fill="none" stroke="{LINES[kind]}" stroke-width="2" {dash} marker-end="url(#rp-{kind})"/>')
    for key, n in NODES.items():
        fill, stroke, title, sub = PALETTE[n.color]
        dash = 'stroke-dasharray="4 3"' if n.color == "future" else ""
        size = 16 if n.w > 200 else 14.5
        result.append(f'''<g data-place="{key}" transform="translate({n.x} {n.y})" text-anchor="middle" aria-label="{escape(n.title)}">
          <rect x="{-n.w/2}" y="-26" width="{n.w}" height="56" rx="11" fill="#243361" opacity=".07"/>
          <rect x="{-n.w/2}" y="-28" width="{n.w}" height="56" rx="11" fill="{fill}" stroke="{stroke}" stroke-width="1.2" {dash}/>
          <text y="-4" font-size="{size}" font-weight="bold" fill="{title}">{escape(n.title)}</text>
          <text y="15" font-size="12" fill="{sub}">{escape(n.sub)}</text>
        </g>''')
    result.append('''<text x="195" y="1723" text-anchor="middle" font-size="12" fill="#51617e">可并行推进  ·  连线表示工艺关系，具体配方待试玩确定</text></svg>''')
    return "\n".join(result)


def render():
    svg = chart()
    payload = {k: [n.title, n.action, n.choice] for k, n in NODES.items()}
    data = json.dumps([payload, [edge[:4] for edge in EDGES]], ensure_ascii=False).replace("<", r"\u003c")
    html = (HERE / "gameplay.html").read_text(encoding="utf-8")
    return svg, html.replace("<!--chart-->", svg).replace("<!--data-->", data)
