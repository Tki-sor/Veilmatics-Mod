# 虚境 · Veilmatics

**Veilmatics 是一款开发中的 Minecraft Java 版魔导工业 Mod。** 当前原型优先验证 2.5D 建造。用斜俯视镜头跟随角色，切到规划模式查看不同楼层，再用水车、传动轴和冲压机试搭一条产线。

| 运行环境 | 版本 |
| --- | --- |
| Minecraft Java 版 | 26.4 |
| NeoForge | 26.4.0.31-beta |
| JDK | 25 |
| Veilmatics · `veilmatics` | 0.1.0-alpha.1 |

下载源码后在仓库根目录运行 `./gradlew build`，Windows 使用 `gradlew.bat build`。把 `build/libs/Veilmatics-0.1.0-alpha.1.jar` 放入对应 NeoForge 测试实例的 `mods` 目录。开发环境可用 `./gradlew runClient` 启动。

**[操作与试玩指南](docs/Prototype.md)**　进世界先试 `B` 切换跟随和规划，`Z` / `X` 旋转，滚轮缩放，规划时按住 Shift 滚动切层。`V` 可回到原版视角。建议先在空白创造世界试用。

![跟随视角中的水车、传动轴和冲压机](docs/screenshots/follow.png)

同一间作坊的实机截图可对照查看 [Y=4 施工层](docs/screenshots/planning.png) 和 [Y=8 上层](docs/screenshots/upper-layer.png)。

目前用普通铁锭冷压出铁板。蓝图复制、跨层输送、可扩建炉体和引热符文仍在规划中。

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
