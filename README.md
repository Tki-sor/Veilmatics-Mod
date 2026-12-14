# 虚境 · Veilmatics

**Veilmatics 是一款开发中的 Minecraft Java 版魔导工业 Mod。** 玩家可以从斜上方规划立体厂房，在世界里搭出能运转的机械，用符文改变加工过程，再把手工仪式变成可以复制的生产线。

例如，冲压机一直在等热料。你可以拆开炉墙扩建炉膛，复制一座小炉并联供料，也可以把取热符文贴在冲压机的出口，用成品的余热预热下一批铁坯。把符文移到入口，铁坯可能反而冷到压不动。设备的位置、连接和加工顺序都会改变结果。

**当前状态**　模组设计与原型规划阶段。Mod ID 为 `veilmatics`，目标为 Minecraft 26.4 附近版本。具体版本和加载器尚未定案，仓库还没有可运行的模组 JAR。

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
