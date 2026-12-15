"""Export a standalone desktop + phone dashboard from the project root."""
from base64 import b64encode
import json
import os
import re
import subprocess
import sys
import tempfile
from html import escape
from pathlib import Path

from gameplay import render
from mod_api import TypeCatalog

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "tools/dashboard"
OUTPUT = ROOT / ".arch/dashboard.html"
SPEC = ROOT / "docs/Veilmatics-Mod.md"
CODE_MAP = ROOT / "docs/mod-architecture.svg"
RUNTIME_MAP = ROOT / "docs/mod-runtime.svg"
TYPE_INDEX = ROOT / "docs/mod-types.json"
API_INTRO = ROOT / "docs/Mod-API-intro.md"
API_DOC = ROOT / "docs/Mod-API.md"


def export():
    cli = os.environ.get("ARCH_CLI")
    if not cli:
        candidates = list((Path.home() / ".codex/skills").glob("**/scripts/arch_cli.py"))
        if len(candidates) != 1:
            sys.exit("请设置 ARCH_CLI 环境变量，指向 arch_cli.py。")
        cli = candidates[0]
    with tempfile.TemporaryDirectory() as folder:
        target = Path(folder) / "desktop.html"
        subprocess.run([sys.executable, "-B", cli, "export-ui", "--out", target],
                       check=True, cwd=ROOT)
        return target.read_text(encoding="utf-8")


def icon(name):
    return f'<svg aria-hidden="true" viewBox="0 0 32 32"><use href="#vm-{name}"/></svg>'


def milestones():
    rows = []
    for line in SPEC.read_text(encoding="utf-8").splitlines():
        if not re.match(r"^\|\s*[MI]\d+\s*·", line):
            continue
        title, action, test = map(str.strip, escape(line.strip("|")).split("|"))
        code, title = map(str.strip, title.split("·", 1))
        rows.append(f"""<article><h2><b>{code}</b>{title}</h2><p>{action}</p>
            <div class="vm-check"><strong>验收条件</strong>{test}</div></article>""")
    if not rows:
        raise ValueError("未找到 Mod 规格中的验收表。")
    return "".join(rows)


def mobile(data):
    nodes = {n["id"]: n for n in data["graph"]["nodes"]}
    order = list(dict.fromkeys([*data["topo_order"], *nodes]))
    edges = data["graph"]["edges"]
    todos = [t for t in data["records"]["open_items"] if t["status"] == "open"]
    artwork = {"entry_input": "build", "feed": "belt", "core_transform": "heat",
               "press": "press", "final_output": "output", "industry": "heat"}
    phases = {"planned": "未实现", "building": "实现中", "built": "已实现"}
    checks = {"none": "未验证", "unit": "单测", "api": "接口实测", "device": "真机实测"}
    designs = {"solid": "已确定", "hole": "待定", "fog": "储备", "super_node": "子系统"}

    def task(item):
        label = "阻塞" if item["blocking"] else "待跟进"
        return f'<div class="vm-task"><strong>{label} · {escape(item["id"])}</strong>{escape(item["question"])}</div>'

    def jump(key):
        return f'<a href="#{escape(key)}">{escape(nodes[key]["label"])} {icon("arrow")}</a>'

    cards = []
    built = building = 0
    for i, key in enumerate(order):
        n = nodes[key]
        state = data["node_state"].get(key, n)
        impl = state.get("impl", "planned")
        built += impl == "built"
        building += impl == "building"
        verification = state.get("verify", {})
        status = designs.get(n["status"], n["status"])
        mark = checks.get(verification.get("level"), "未验证")
        refs = "<br>".join(escape(r) for r in state.get("refs", []))
        related = "".join(task(t) for t in todos if key in t["scope"])
        kind = artwork.get(key, "build")
        out = [e for e in edges if e["from"] == key]
        following = order[i + 1] if i + 1 < len(order) else None
        connections = "".join(f'<div>{escape(e["contract"])} {jump(e["to"])}</div>'
                              for e in out if e["to"] != following and e["to"] in nodes)
        flow = "".join(f'<div class="vm-link">{icon("down")}{escape(e["contract"])}</div>'
                       for e in out if e["to"] == following)
        cards.append(f"""
        <div class="vm-step" data-key="{escape(key)}">
          <details>
            <summary>
              <span class="vm-icon vm-{kind}">{icon(kind)}</span>
              <span class="vm-name"><small>{i+1:02}　{escape(n["stage"])}</small>{escape(n["label"])}</span>
              <span class="vm-phase" data-phase="{escape(impl)}">{phases.get(impl, "未知")}</span>
              {icon("expand")}
            </summary>
            <div class="vm-info">
              <p>{escape(n["spec"])}</p>
              <small>设计{escape(status)}　·　{mark} {escape(verification.get("date", ""))}</small>
              {connections}{related}
              <div class="vm-ref">{refs}</div>
            </div>
          </details>{flow}
        </div>""")
    tasks = "".join(f'<article>{task(t)}{"".join(jump(k) for k in t["scope"] if k in nodes)}</article>'
                    for t in todos) or "<article>暂时没有待办</article>"
    facts = []
    for fact in data["records"]["facts"]:
        line = re.sub(r"^- \[.*?\] ", "", fact["line"]).split("（来源")[0]
        facts.append("<p>" + escape(line.replace(" -> 架构约束：", "")) + "</p>")
    return f"""
    <main id="vm">
      {(ASSETS / "icons.svg").read_text(encoding="utf-8")}
      <header>
        {icon("logo")}<strong>Veilmatics</strong>
        <button id="vm-find" aria-label="搜索产线" aria-expanded="false" aria-controls="vm-search">{icon("lens")}</button>
        <button id="vm-theme" aria-label="切换明暗主题">{icon("moon")}{icon("sun")}</button>
      </header>
      <div id="vm-search" hidden>
        <input type="search" placeholder="搜索节点、物料或规格" aria-label="搜索节点、物料或规格" enterkeyhint="search">
        <button>取消</button>
      </div>
      <div class="vm-heading"><h1>工业路线</h1><span>实现中 <b>{building}</b> · 完成 <b>{built}/{len(nodes)}</b></span></div>
      <nav aria-label="看板视图">
        <button aria-controls="vm-flow" aria-pressed="true">产线</button>
        <button aria-controls="vm-tests" aria-pressed="false">验收</button>
        <button aria-controls="vm-tasks" aria-pressed="false">待办 <b>{len(todos)}</b></button>
      </nav>
      <section id="vm-flow" aria-label="产线">
        <div id="vm-results" role="status"></div>
        {"".join(cards)}
      </section>
      <section id="vm-tests" aria-label="验收"><h2>游戏内验收</h2>{milestones()}</section>
      <section id="vm-tasks" aria-label="待办"><h2>待办</h2>{tasks}
        <article><h2>项目约定</h2>{"".join(facts)}</article>
      </section>
      <footer>更新于 {escape(data["generated_at"])}</footer>
    </main>"""


def load_catalog():
    return TypeCatalog(json.loads(TYPE_INDEX.read_text(encoding="utf-8")))


def build(page, gameplay, catalog=None):
    tag = '<script id="arch-data" type="application/json">'
    data = json.loads(page.split(tag, 1)[1].split("</script>", 1)[0])
    css = (ASSETS / "mobile.css").read_text(encoding="utf-8")
    js = (ASSETS / "mobile.js").read_text(encoding="utf-8")
    gameplay = gameplay.replace("<!--code-map-->", CODE_MAP.read_text(encoding="utf-8"))
    gameplay = gameplay.replace("<!--runtime-map-->", b64encode(RUNTIME_MAP.read_bytes()).decode("ascii"))
    gameplay = gameplay.replace("<!--type-index-->", (catalog or load_catalog()).html())
    for anchor, content in [
        ("</head>", f"<style>\n{css}</style>\n</head>"),
        ("<body>", "<body>\n" + mobile(data)),
        ("</body>", f"<script>\n{js}</script>\n{gameplay}\n</body>"),
    ]:
        if page.count(anchor) != 1:
            raise ValueError(f"看板模板已变更，找不到唯一的 {anchor}")
        page = page.replace(anchor, content)
    return re.sub(r"(?m)^[ \t]+$", "", page)


if __name__ == "__main__":
    svg, gameplay = render()
    catalog = load_catalog()
    api = catalog.markdown(API_INTRO.read_text(encoding="utf-8"))
    page = build(export(), gameplay, catalog)
    API_DOC.write_text(api, encoding="utf-8")
    (ROOT / "docs/gameplay.svg").write_text(svg, encoding="utf-8")
    OUTPUT.write_text(page, encoding="utf-8")
    print(f"已更新 {OUTPUT} 和 {API_DOC}")
