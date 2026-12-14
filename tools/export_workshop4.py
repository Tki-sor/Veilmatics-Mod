"""Build the standalone alpha.4 workshop walkthrough from client captures."""
from base64 import b64encode
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
VIEWS = [
    ("line", "全景", "让原料分头走", "沿传送带看货物怎样上下坡。分流器从背面收料，轮流送往前、左、右三个可用出口。一个收料桶装满后，其他出口还能继续送料。"),
    ("plan", "规划", "看懂七格虚影", "手持基础传送带，按 B 进入规划，用 G 设点。沿直线移动，按住 Shift 滚动切层，在坡顶和落地处分别设点。图中 7 格有 6 格可放，紫色那格显示「待支撑」，可在下方补一块支撑。"),
    ("double", "双坡", "连续升两层，再下坡", "看前排这条带，从左往右连续爬升两层，经过平段再降回地面。每升降一层至少向前走一格。给坡顶留出净空，转弯放在平段。"),
    ("target", "锁定", "锁定场地里的牛", "跟随模式下，把指针移到牛身上，按住 Ctrl 点左键。移开指针，金色轮廓仍在，左上角显示名称和生命值。按住 Ctrl 左键点击空白处即可取消。"),
    ("menu", "提示", "把指针停在模式按钮上", "左上角的提示列出了操作和快捷键。按 B 切换跟随和规划，进入规划后按住中键拖动画面。忘了按钮的用途时，先把指针停在上面看说明。"),
]


def main():
    buttons = []
    for key, label, title, note in VIEWS:
        source = ROOT / "docs/screenshots" / f"workshop-{key}.png"
        data = b64encode(source.read_bytes()).decode("ascii")
        buttons.append(
            f'<button data-title="{title}" data-note="{note}" aria-pressed="false">'
            f'<img src="data:image/png;base64,{data}" alt="">{label}</button>'
        )
    template = Path(__file__).with_name("dashboard") / "workshop4.html"
    output = ROOT / "build/Veilmatics-Workshop.html"
    output.parent.mkdir(exist_ok=True)
    output.write_text(template.read_text(encoding="utf-8").replace(
        "<!--views-->", "\n".join(buttons)), encoding="utf-8")
    print(output)


if __name__ == "__main__":
    main()
