# 虚境 · Veilmatics

**Veilmatics 是一款开发中的 Minecraft Java 版魔导工业 Mod。** 你可以在斜俯视镜头下架设跨层传送带，用水流驱动冲压机，再把原料分到几条加工线。

![虚境主界面](docs/screenshots/frontier-main.png)

| 运行环境 | 版本 |
| --- | --- |
| Minecraft Java 版 | 26.4 |
| NeoForge | 26.4.0.31-beta |
| JDK | 25 |
| Veilmatics · `veilmatics` | 0.1.0-alpha.8 |

下载源码后在仓库根目录运行 `./gradlew build`，Windows 使用 `gradlew.bat build`。把 `build/libs/Veilmatics-0.1.0-alpha.8.jar` 放入对应 NeoForge 测试实例的 `mods` 目录。开发环境可用 `./gradlew runClient` 启动。

**从旧版升级时**，请先备份存档，移走旧 JAR。不同构建都可能显示 alpha.8。要试新电气线，请在单人开拓世界按 `K`，确认手册能切换到「工业篇」。只有 16 项的是作坊序章，早期截图里还只有 12 项。

## 从一处营地建起工厂

从主菜单选择「创建新的世界」，进入[虚境生存世界](docs/Expedition.md)。按 `K` 查看开拓手册和矿点坐标。先在营地周围寻找矿源，冶炼铁锭和铜锭，再用水力冲压出铁板。将铁板用于月光灌注，试着用产出的魔钢改造产线。

**第一夜先做 4 块魔钢。** 想把灌注机搬进室内，先留 2 张铁板造合金炉。跟着[作坊序章](docs/Midgame.md)制造钢板、改装传送带，再接一条自动回收月晶匣的生产线。白天在屋里放入 17 张铁板，看看两个满匣能加工几张。

**接着让旧厂用上电。** 打开[工业篇五项任务](docs/Industry.md)，用蒸汽发电机和铜缆给电解槽供电。第一片蚀刻晶片造装配机，第二片用来自动装出两个空匣。把匣子送回旧厂，充能、换匣，等同一台灌注机交付魔钢。完成后按 `K` 翻到[四工位回匣图](docs/Industry.md#loop)，试着用一批铜缆接通整间厂房。

**想挑一条能自己验货的产线？** 试试[双槽分水、混矿湿选和结锭](docs/FactoryViews.md)。先停掉一台电解槽，看三通另一边能否继续送水。再投粗铁、粗铜各 5 份，看两条带如何凑出各 4 锭，最后那几粒为什么要晚一步才到。文中附格位、接线、用水用电和实机读数。

![开拓营地](docs/screenshots/frontier-camp.png)

[新建世界](docs/screenshots/frontier-create.png) · [开拓手册](docs/screenshots/frontier-guide.png) · [物流连接](docs/screenshots/frontier-belt.png)

## 在游戏里调整设置

按 `Esc` 进入[暂停菜单](docs/screenshots/frontier-pause.png)，打开「设置」。点顶部标签就能在[游戏](docs/screenshots/frontier-settings.png)、[显示](docs/screenshots/frontier-video.png)、[声音](docs/screenshots/frontier-audio.png)、[按键](docs/screenshots/frontier-controls.png)和[辅助](docs/screenshots/frontier-access.png)之间切换。调完按一次 `Esc` 回到暂停菜单。

在「游戏」页点地球图标，可以直接[搜索和切换语言](docs/screenshots/frontier-language.png)。高对比度在「显示 → 偏好」，字幕和复述功能在「声音」，相关快捷键在「按键」。需要同时调整多项时，可以直接打开「辅助」。

单人时选「保存并退出」返回主菜单。下次在「游戏存档」中打开同一个世界，即可继续建设。联机时菜单末项为「断开连接」。

![暂停菜单](docs/screenshots/frontier-pause.png)

在仓库根目录运行 `python3 tools/export_frontier.py`，可生成手机离线导览 `build/Veilmatics-Frontier.html`。

## 短教学 · 试玩作坊

从主菜单进入[试玩作坊](docs/Demo.md)。场地、材料和水力设备都已备好。补上一段传送带，观察铁锭如何变成 8 张铁板，再按 `H` 切换到攻击模式，试着选中训练目标。

![试玩作坊中的水力冲压线、传送带缺口和建造快捷栏](docs/screenshots/demo-build.png)

每次进入试玩作坊都会新建独立的创造存档。想接着玩，从存档列表打开之前的世界。用 `J` 收起任务卡，通关后还可以留在院子里扩建。教学关的 alpha.5 手机离线导览可用 `python3 tools/export_demo.py` 生成，打开 `build/Veilmatics-Demo.html` 即可查看。

## 自由建造和探索

**[走路、看厂和铺带](docs/Controls.md)**　跟随时按屏幕方向走，人物转身不会带着镜头转。按住中键拖动可以转动和调整俯角。想直接切换镜头，在「设置 → 辅助」打开「减少动态效果」。

**[吊轨下只选地面一层](docs/BuildAndRead.md)**　把一组设备转 90°，绕开立柱，接上来料和供电。投一枚铁锭，跟着它走到收货箱。

**[选中目标](docs/Prototype.md#target)**　在跟随视角按住 Ctrl 并左键点击生物或方块，移开鼠标后仍能看到目标轮廓。按 `H` 或点物品栏旁的模式按钮切换攻击与建造。作坊视角下方块和生物的触及距离各增加 1 格，按 `V` 回到原版。

**[跨层建造](docs/Prototype.md#ramps)**　从快捷栏选中基础传送带，按 `B` 进入规划。点底部「设点」，在地面点出起点。沿直线移开几格，按住 Shift 滚动切层，再点一下固定终点。看到合适的坡度后点「确认」。按住中键拖动旋转视角，Shift 加中键拖动平移，滚轮平滑缩放。

[上下坡带和三向分流器](docs/screenshots/workshop-line.png) · [施工虚影](docs/screenshots/workshop-plan.png) · [目标轮廓](docs/screenshots/demo-combat.png) · [工具提示](docs/screenshots/workshop-menu.png) · [完整试玩指南](docs/Prototype.md)

运行 `python3 tools/export_workshop4.py` 生成 `build/Veilmatics-Workshop.html`，可以在手机上离线查看 alpha.4 的实拍场景。

**[试着铺一排设备](docs/Prototype.md#batch)**　主手拿机械冲压机，按 `B` 进入规划，`G` 定起点。移开鼠标，按 `]` 把间距调到 2，检查每两台之间留出的空格。按 Enter 开工，Delete 取消剩余计划。

早期批量施工实拍可通过 `python3 tools/export_workshop.py` 导出到 `build/Veilmatics-2.5D.html`。[间距预览](docs/screenshots/batch-row.png) · [一格受阻](docs/screenshots/batch-denied.png) · [补建完成](docs/screenshots/batch-built.png) · [跨层完成](docs/screenshots/batch-bridge.png)

目前用普通铁锭冷压出铁板。斜坡传送带负责上下楼，重力滑道向下送货，[机械提升机](docs/Midgame.md#options)向上送货。分流器默认轮转，也能按样品分拣。见[物流搭建和配方](docs/Prototype.md#logistics)。从「试玩作坊」进入[雾松河谷](docs/Valley.md)，可以沿索道查看一批货的去向。按 `M` 框选地面生产单元，留下头顶的高架线，再旋转或并排安装第二组。

## 从这里开始

- [Mod 类依赖图](docs/mod-architecture.svg)展示 6 个包和 26 个核心类型。[运行时图](docs/mod-runtime.svg)展示请求、状态同步和机器计算的数据流。另有[手机长图](docs/mod-architecture.png)与[架构说明](docs/Mod-Architecture.md)。
- [核心接口手册](docs/Mod-API.md)列出字段类型、方法签名和调用约束。可从 [WorldAdapter](docs/Mod-API.md#worldadapter) 查看世界读写边界，或从 [PressRule](docs/Mod-API.md#pressrule) 查看冲压如何结算。
- [Mod 功能与实现规格](docs/Veilmatics-Mod.md)列出玩家能摆放的方块、第一条产线、设备规则、客户端和服务端分工，以及进游戏后的验收步骤。
- [整合包规划 v0.2](魔导工业整合包规划.md)说明生存体验、科技进度、开发阶段和暂缓内容。
- [历史讨论稿 v0.1](docs/Veilmatics-v0.1.md)保留早期的详细设想，方便查阅。

本仓库开发同名整合包的核心模组。第一条机械线由 Veilmatics 自己实现，基础玩法无需玩家编写脚本。

## 整合包玩法图与原型看板

[玩法全图](docs/gameplay.svg) · [手机长图](docs/gameplay.png)

图中的热坯、钢坯灌注和大型电厂是长期设想。当前生存路线从铁锭冷压起步，见[作坊配方](docs/Expedition.md#工作台速查)、[双机回匣](docs/Midgame.md)和[电解装配](docs/Industry.md)。图中紫色虚线表示可选发展，绿色回线表示回流与改造。

下载 [dashboard.html](.arch/dashboard.html) 后用浏览器离线查看。默认打开整合包玩法图，点节点可查看操作、来源和去向。顶部「代码图」打开 Mod 代码架构，支持用 `#code` 直达。切换到「原型看板」可查看作坊序章与工业篇的设备规则和验证状态。[早期截图](docs/dashboard-mobile.png)保留了热冲压设计。「验收」列出 M0 至 M4 与工业篇 I1、I2 的检查条件，「待办」可跳回相关节点。宽屏保留可缩放的架构图。

在「类依赖图」点类名，可查看调用约束、关键字段、主要方法、直接依赖和被依赖者。「类型索引」支持搜索包名、类名、字段和方法，例如 `pending` 或 `tryCommit`。「运行时」展示数据传输方向。编辑 [mod-types.json](docs/mod-types.json) 和 [手册导读](docs/Mod-API-intro.md) 后重新导出，看板和核心接口手册会一同更新。

玩法图的节点和连线维护在 `tools/gameplay.py`。更新玩法、架构数据或 Mod 规格后，从仓库根目录运行 `python3 -B tools/export_dashboard.py` 生成交互看板和玩法 SVG。类依赖图和运行时图从上述两份 SVG 嵌入，PNG 为预览快照。若无法自动定位导出工具，将 `ARCH_CLI` 设为 `arch_cli.py` 的路径。单独运行 `export-ui` 会覆盖自定义视图。
