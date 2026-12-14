# 虚境 · Veilmatics

**Veilmatics 是一款开发中的 Minecraft Java 版魔导工业 Mod。** 在斜俯视镜头下用鼠标选择设备、规划线路和调整楼层。可以先用重力滑道把楼上的材料送到楼下，再接一条会转弯的水平传送带。

| 运行环境 | 版本 |
| --- | --- |
| Minecraft Java 版 | 26.4 |
| NeoForge | 26.4.0.31-beta |
| JDK | 25 |
| Veilmatics · `veilmatics` | 0.1.0-alpha.3 |

下载源码后在仓库根目录运行 `./gradlew build`，Windows 使用 `gradlew.bat build`。把 `build/libs/Veilmatics-0.1.0-alpha.3.jar` 放入对应 NeoForge 测试实例的 `mods` 目录。开发环境可用 `./gradlew runClient` 启动。

**[用鼠标建造](docs/Prototype.md#pointer)**　进入作坊视角后，鼠标可以自由移动。点左上角「规划」，从快捷栏选中基础传送带，点「设点」，在地面左键点出起点和终点。看好转弯方向后，点「确认」。按住中键拖动画面，滚轮缩放，按 `V` 回到原版。

![在作坊内预览一条转弯传送带](docs/screenshots/controls-route.png)

[查看功能提示](docs/screenshots/controls-toolbar.png) · [查看跨层运料](docs/screenshots/controls-logistics.png) · [完整试玩指南](docs/Prototype.md)

运行 `python3 tools/export_controls.py` 生成 `build/Veilmatics-Controls.html`，可以在手机上离线查看四个游戏场景并放大细节。

**[试着铺一排设备](docs/Prototype.md#batch)**　主手拿机械冲压机，按 `B` 进入规划，`G` 定起点。移开鼠标，按 `]` 把间距调到 2，检查每两台之间留出的空格。按 Enter 开工，Delete 取消剩余计划。

早期批量施工实拍可通过 `python3 tools/export_workshop.py` 导出到 `build/Veilmatics-2.5D.html`。[间距预览](docs/screenshots/batch-row.png) · [一格受阻](docs/screenshots/batch-denied.png) · [补建完成](docs/screenshots/batch-built.png) · [跨层完成](docs/screenshots/batch-bridge.png)

目前用普通铁锭冷压出铁板。基础传送带沿箭头水平运料，重力滑道负责向下送料。见[物流搭建和配方](docs/Prototype.md#logistics)。向上运输、蓝图复制、可扩建炉体和引热符文仍在规划中。

## 从这里开始

- [Mod 类依赖图](docs/mod-architecture.svg)展示 6 个包和 26 个核心类型。[运行时图](docs/mod-runtime.svg)展示请求、状态同步和机器计算的数据流。另有[手机长图](docs/mod-architecture.png)与[架构说明](docs/Mod-Architecture.md)。
- [核心接口手册](docs/Mod-API.md)列出字段类型、方法签名和调用约束。可从 [WorldAdapter](docs/Mod-API.md#worldadapter) 查看世界读写边界，或从 [PressRule](docs/Mod-API.md#pressrule) 查看冲压如何结算。
- [Mod 功能与实现规格](docs/Veilmatics-Mod.md)列出玩家能摆放的方块、第一条产线、设备规则、客户端和服务端分工，以及进游戏后的验收步骤。
- [整合包规划 v0.2](魔导工业整合包规划.md)说明生存体验、科技进度、开发阶段和暂缓内容。
- [历史讨论稿 v0.1](docs/Veilmatics-v0.1.md)保留早期的详细设想，方便查阅。

本仓库开发同名整合包的核心模组。第一条机械线由 Veilmatics 自己实现，基础玩法无需玩家编写脚本。

## 整合包玩法图与原型看板

[玩法全图](docs/gameplay.svg) · [手机长图](docs/gameplay.png)

开局可同时准备机械动力、热坯和月晶。钢坯与充能晶体在灌注时汇合，新材料再用于改造旧厂。后期可以根据缺料、积压或缺电分别扩建矿区、运输网和电厂。图中紫色虚线表示可选发展，绿色回线表示回流与改造。

下载 [dashboard.html](.arch/dashboard.html) 后用浏览器离线查看。默认打开整合包玩法图，点节点可查看操作、来源和去向。顶部「代码图」打开 Mod 代码架构，支持用 `#code` 直达。切换到「原型看板」可查看[热冲压产线](docs/dashboard-mobile.png)的设备规则和验证状态。「验收」列出 M0 至 M4 的游戏内测试，「待办」可跳回相关节点。宽屏保留可缩放的架构图。

在「类依赖图」点类名，可查看调用约束、关键字段、主要方法、直接依赖和被依赖者。「类型索引」支持搜索包名、类名、字段和方法，例如 `pending` 或 `tryCommit`。「运行时」展示数据传输方向。编辑 [mod-types.json](docs/mod-types.json) 和 [手册导读](docs/Mod-API-intro.md) 后重新导出，看板和核心接口手册会一同更新。

玩法图的节点和连线维护在 `tools/gameplay.py`。更新玩法、架构数据或 Mod 规格后，从仓库根目录运行 `python3 -B tools/export_dashboard.py` 生成交互看板和玩法 SVG。类依赖图和运行时图从上述两份 SVG 嵌入，PNG 为预览快照。若无法自动定位导出工具，将 `ARCH_CLI` 设为 `arch_cli.py` 的路径。单独运行 `export-ui` 会覆盖自定义视图。
