"""Bundle the six original workshop captures into a standalone viewer."""
from base64 import b64encode
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
VIEWS = [
    ("hover", "设备高亮", "跟随模式下，把光标移到设备上。橙色轮廓标出当前目标。按 B 切换到规划模式。"),
    ("row", "整排预览", "手持设备，按 G 标出起点，再沿直线移动光标。用 [ 和 ] 把间距调到 2 格，图中四台设备均已就绪。"),
    ("denied", "服务器拒绝一格", "按 Enter 后，四台设备已建好三台。服务器拒绝了从左数第三格，红色虚影标出待补建的位置。"),
    ("built", "补建后", "排除阻碍后再按 Enter 重试。第三格的缺口已补齐，四台设备全部建好。"),
    ("rise", "上坡预览", "按 G 标出起点，用 Shift + 滚轮升层。这条路线有 6 格，绿色的 3 格已就绪，紫色的 3 格要等前面的方块提供支撑。"),
    ("bridge", "跨层完成", "按 Enter 施工后，同一路线上的 6 格金块已全部放好。用 Z 或 X 旋转视角，检查上下层的连接。"),
]


def main():
    buttons = []
    for key, title, description in VIEWS:
        path = ROOT / "docs/screenshots" / f"batch-{key}.png"
        data = b64encode(path.read_bytes()).decode("ascii")
        buttons.append(
            f'<button data-note="{description}" aria-pressed="false">'
            f'<img alt="" src="data:image/png;base64,{data}">{title}</button>'
        )
    template = Path(__file__).with_name("dashboard") / "workshop.html"
    output = ROOT / "build/Veilmatics-2.5D.html"
    output.parent.mkdir(exist_ok=True)
    output.write_text(template.read_text(encoding="utf-8").replace("<!--views-->", "\n".join(buttons)), encoding="utf-8")
    print(output)


if __name__ == "__main__":
    main()
