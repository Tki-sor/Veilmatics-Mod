"""Bundle the four controls screenshots into an offline player guide."""
from base64 import b64encode
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
VIEWS = [
    ("overview", "跟随与指针", "跟随模式下，镜头随角色移动。把指针移到机械冲压机上，设备会亮起金色轮廓，左上角会显示名称和出口朝向。点「规划」后，按住鼠标中键拖动即可平移镜头。"),
    ("toolbar", "工具条说明", "把指针停在「确认」上查看提示。图中左上角显示 8 格都可施工，点击即可建到最后一个固定点。想修改路线，编辑时点「撤销」退回上一个点，点「取消」清空计划。已放好的方块会保留。"),
    ("route", "传送带设点", "换槽会清空计划，先在快捷栏选好基础传送带。进入「规划」，点「设点」，左键点起点，再斜向移开指针。看青绿色虚影上的箭头，按 R 切换转弯方式，左键固定终点。同一条带须在同层连续铺设，不能折返或交叉。"),
    ("logistics", "传送带与滑道", "钻石从右侧木桶经重力滑道落到下层，沿黄色箭头向左运到收料桶。搭建时，先让传送带末端对准收料桶，再在第一段正上方放滑道，最后把供料桶放在滑道上。"),
]


def main():
    buttons = []
    for key, title, description in VIEWS:
        path = ROOT / "docs/screenshots" / f"controls-{key}.png"
        data = b64encode(path.read_bytes()).decode("ascii")
        buttons.append(
            f'<button data-note="{description}" aria-pressed="false">'
            f'<img alt="" src="data:image/png;base64,{data}">{title}</button>'
        )
    template = Path(__file__).with_name("dashboard") / "controls.html"
    output = ROOT / "build/Veilmatics-Controls.html"
    output.parent.mkdir(exist_ok=True)
    output.write_text(template.read_text(encoding="utf-8").replace("<!--views-->", "\n".join(buttons)), encoding="utf-8")
    print(output)


if __name__ == "__main__":
    main()
