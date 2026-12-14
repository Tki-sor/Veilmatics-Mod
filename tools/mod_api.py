"""Render the proposed Java types into the offline dashboard and Markdown."""
from html import escape


def sections(item):
    """Use the same member order and empty-state wording in both views."""
    title = "字段（记录组件）" if item["kind"] == "record" and item["fields"] else "字段"
    yield title, item["fields"], "无实例字段。"
    yield "主要方法", item["methods"], "无显式方法。"
    if item.get("nested"):
        yield "辅助类型", item["nested"], ""


def html_members(item):
    for title, entries, empty in sections(item):
        yield f"<b>{title}</b>"
        if not entries:
            yield f"<p>{empty}</p>"
            continue
        yield "<dl>"
        for signature, note in entries:
            yield f"<dt><code>{escape(signature)}</code></dt><dd>{escape(note)}</dd>"
        yield "</dl>"


def md_links(names):
    return " · ".join(f"[{name}](#{name.lower()})" for name in names) or "无"


def html_links(names):
    return "".join(f'<a href="#code-type-{escape(n)}">{escape(n)}</a>' for n in names) or "无"


class TypeCatalog:
    def __init__(self, data):
        self.modules = data["modules"]
        self.types = data["types"]
        self.groups = {module: [] for module in self.modules}
        self.users = {name: [] for name in self.types}
        for name, item in self.types.items():
            self.groups[item["module"].split(".")[0]].append(name)
            for dep in item["deps"]:
                self.users[dep].append(name)

    def html(self):
        parts = []
        for module, names in self.groups.items():
            parts.append(f'<section><h3>{escape(self.modules[module])} <small>{escape(module)}</small></h3>')
            for name in names:
                item = self.types[name]
                parts.append(f"""
                  <details data-name="{escape(name)}">
                    <summary><strong>{escape(name)}</strong><small>{escape(item["kind"])}</small></summary>
                    <p class="rp-fullname">{escape(item["module"])}.{escape(name)}</p>
                    <p>{escape(item["role"])}</p>
                    <blockquote><b>调用约束</b>{escape(item["contract"])}</blockquote>
                    {"".join(html_members(item))}
                    <b>直接依赖</b><div>{html_links(item["deps"])}</div>
                    <b>被依赖者</b><div>{html_links(self.users[name])}</div>
                  </details>""")
            parts.append("</section>")
        return "".join(parts)

    def markdown(self, intro):
        blocks = [
            "# Veilmatics · 核心类型与接口",
            intro.strip(),
            "本页由[类型清单](mod-types.json)和[设计说明](Mod-API-intro.md)生成。"
            "类型全名省略根包名，依赖只列出本项目的核心类型。",
            "**按模块查找**",
        ]
        for i, (module, names) in enumerate(self.groups.items(), 1):
            blocks.append(f"**[{i}. {module} · {self.modules[module]}](#{i}-{module})**　{md_links(names)}")
        for i, (module, names) in enumerate(self.groups.items(), 1):
            blocks.append(f"## {i}. {module}")
            for name in names:
                item = self.types[name]
                blocks.extend([
                    f"### {name}",
                    f'`{item["kind"]}`　`{item["module"]}.{name}`',
                    item["role"],
                    f'**调用约束**　{item["contract"]}',
                ])
                for title, entries, empty in sections(item):
                    blocks.append(f"**{title}**")
                    # Keep generic types and operators literal, without Markdown table delimiters.
                    blocks.append("\n".join(
                        f"- `{sig}`　{escape(note, quote=False)}" for sig, note in entries
                    ) or empty)
                blocks.extend([
                    f'**直接依赖**　{md_links(item["deps"])}',
                    f'**被依赖者**　{md_links(self.users[name])}',
                ])
        return "\n\n".join(blocks) + "\n"
