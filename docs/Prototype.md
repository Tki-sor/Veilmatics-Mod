# 斜俯视作坊试玩指南

Veilmatics 0.1.0-alpha.8 · Minecraft Java 版 26.4 · NeoForge 26.4.0.31-beta · Java 25

把模组 JAR 放进测试实例的 `mods` 目录。想体验从采集到扩产的流程，进入[虚境生存世界](Expedition.md)。想快速熟悉操作，可从主菜单进入[试玩作坊](Demo.md)。作坊使用可旋转、可调俯角的透视相机，世界、碰撞和重力都保持三维。详见[镜头、脚步与施工朝向](WorkshopSteering.md)。

<a id="modes"></a>

## 动手前先看物品栏

作坊视角下，底部九格对应玩家原有的快捷栏。按数字键或用鼠标点选格子，按 `H` 或点击模式按钮切换操作。按键可在控制设置里更改。

| 模式 | 适合做什么 |
| --- | --- |
| 建造 | 放置、拆除方块，检查机器或按 `B` 进入批量规划。点击生物时避免误伤 |
| 攻击 | 在跟随视角选中并攻击生物。点击地板不会挖掉脚下的生产线 |

从规划按 `H` 会暂停施工，保留已固定的路线。保持同一栏位和材料，按 `B` 回到规划，再次确认后继续。按 `V` 会清空计划，返回原版视角和原版物品栏。再次按 `V` 从跟随建造开始。当前版本的界面见[试玩实拍](Demo.md)。下文的分层、铺带和选中示例沿用早期版本截图。

<a id="pointer"></a>

## 只用鼠标铺第一条传送带

在跟随和规划模式中，移动系统指针可以直接选中世界或按钮，镜头不会跟着指针转。把鼠标停在按钮上查看功能和快捷键。打开背包、菜单时照常操作，关闭后回到作坊视角。

1. 在创造物品栏搜索「基础传送带」，把它放进快捷栏。关闭背包，左键点对应槽位。换槽会清空当前计划，建议先选好物品。
2. 确认底部显示「建造」，点左上角的视角按钮进入「规划」。在场地上按住中键左右拖动可旋转镜头，滚轮平滑缩放。按住 Shift 加中键拖动可平移，Shift 加滚轮选施工层。也可用左上角的升降按钮选层。
3. 点下方「设点」，再左键点一下地面。斜向移开指针，查看虚影和流向。点工具栏上的转向按钮切换先沿 X 轴或 Z 轴走，再在场地上点一下，固定终点。可以继续加折点。
4. 点「确认」建到最后一个固定点，或点「取消」清空路线。两者都会关闭连续设点。已确认的路线还没建完时，先点「编辑」，再点「撤销」才会删掉末点。取消时已经提交的一格仍可能放下；按原方向重画会跳过已建好的相同带段。

![鼠标悬停时显示模式和快捷键](screenshots/workshop-menu.png)

这些截图来自较早版本，界面以当前游戏为准。

**鼠标确认和快捷键的区别**　把鼠标移向工具栏时，未固定的预览段会收起。按钮只提交到最后一次点过的位置。想连同指针下的临时终点一起提交，直接按 Enter。也可以用 `G` 或 Ctrl + 右键单独固定一点。

<a id="controls"></a>

## 视角和操作

| 操作 | 跟随 | 规划 |
| --- | --- | --- |
| `H` | 切换建造和攻击 | 退出规划，切换到攻击 |
| `B` | 转入建造规划，锁定角色脚下所在的 Y 层 | 回到跟随建造，保留朝向与缩放 |
| `W A S D` | 按屏幕方向移动角色 | 平移镜头，角色不跟着走 |
| 中键拖动 | 旋转镜头 | 旋转镜头 |
| Shift + 中键拖动 | 同普通中键 | 平移镜头 |
| 滚轮 | 平滑缩放 | 平滑缩放 |
| Shift + 滚轮 | — | 升降施工层 |
| Ctrl + 滚轮 | 切换快捷栏 | 切换快捷栏 |
| `V` | 切回原版视角 | 退出规划并切回原版视角 |

按 `V` 可以再开启作坊视角。可在「选项 → 控制 → 按键绑定 → 作坊视角」修改按键。

左上角显示视角模式、高度、朝向和目标信息。默认俯角为 55°，中键上下拖动可调整俯角；滚轮可把镜头调到 6 至 32 格远。右上角「退出」和 `V` 都能切回原版视角，由游戏重新抓取鼠标。

规划时，射线先找当前层的方块轮廓。若这格是空气，则尝试命中下面的支撑面。角色够不到、视线被墙挡住时，镜头移近目标也无法隔墙或远程施工。

**规划模式的操作边界**

- 瞄准同层设备的侧面可以横向接轴。瞄准顶面准备在上一层放置时，先升一层。手持方块点击箱顶也可能触发跨层提示，空手即可开箱。
- 当前层的空格可以借下方的方块作支撑，左键不会直接拆掉下层地板。水桶、睡莲、船等会按角色视线重新选点的物品，请先按 `V` 回到原版视角使用。
- 跨层检查针对主放置格。门等多格方块可能额外占据上层。检查这类结构时，可升高施工层或按 `V` 查看原版视角。

<a id="target"></a>

## 持续选中与攻击

跟随模式下，按住 Ctrl 左键点击一个生物或方块，松开后把鼠标移走，观察金色轮廓。左上角显示生物名称、当前生命值和上限，锁定普通方块时显示名称和适用的朝向。电解槽等机器还会列出工况和实际接面，点击一行就能调整对应接口。[查看锁定分流器的画面](screenshots/workshop-split.png)。选择本身不会挥击或挖掘。按住 Ctrl 左键点击空白处即可取消。

锁定有接口的机器时，可以再按 Ctrl 左击同一台解除锁定。在规划视角下切到机器所在层以下，标记会暂时收起；切回该层即可恢复。详见[工厂巡检：改向、找断口与排障](FieldInspection.md)。

先按 `H` 切到攻击模式。指向生物时左键可以直接攻击，选中后点到身体边缘旁的空处或脚下地面也有 0.4 格的容差，不必先转动角色。直接指向另一只生物会优先操作新目标。目标走远或躲到墙后时无法命中。切到规划、打开菜单、换世界或目标消失时会清除生物选择。

跟随与规划模式都在当前方块和实体触及距离的基础上各加 1 格。按 `V` 退出后恢复原有距离。拉远镜头或平移到另一层不会继续增加触及范围。

![生物选中后的金色轮廓和脚下标记](screenshots/workshop-target.png)

原版单独处理的穿刺动作仍按角色朝向判定。船、矿车和展示框可以直接点击，持续选中功能用于生物和方块。生物描边遇到细小遮挡或其他实体挤在一起时，可能有少量边缘显示不准确。

<a id="batch"></a>

## 连续铺设与批量建造

主手拿方块，按 `B` 进入规划。瞄准现有设备时看高亮，准备放置时看虚影。先在空地试一段短线。

| 默认操作 | 效果 |
| --- | --- |
| `G` | 第一次标出起点，再按固定一个途经点，光标继续预览下一段 |
| `R` | 切换当前段先走 X 轴或 Z 轴，已经固定的折点和转向会保留 |
| Shift + 滚轮 | 保留已有点，改变当前施工层，预览上坡或下坡 |
| `[` / `]` | 减小或增大间距，范围为 1 至 8 格 |
| Backspace | 编辑时撤掉末尾的点。确认过的路线先返回编辑状态 |
| Enter | 设点并看到虚影后，确认到当前光标为止的路线。再次按下可重试未完成的部分 |
| Delete | 清空计划，停止后续放置。已经放好的方块会保留 |

**批量排设备**　从脚边一排有地板的空格开始。手持机械冲压机，按 `G` 后沿直线移开四格。间距 1 时预览五台设备，间距 2 时只放第 1、3、5 格，空位可以留给接线。间距按路径步数计算，末尾不足一个间距时不会补放。

**连续跨层**　换普通建筑方块，把间距调回 1。先在下层按 `G` 标出起点，在转角再按一次 `G`，按住 Shift 滚轮升高两层，继续向前移动光标。高差会分摊到路径里，转折处以共用面的方格连接。可以先规划悬空路线，实际施工要有可用的支撑和可触及的放置面。

每条路径最多经过 128 个格子，含起点。折返会计入长度，普通方块的同一施工位置只放一次。超限时请缩短路线或分段施工。

<a id="ramps"></a>

### 一条传送带连续上坡、下坡

1. 在平坦地面选中基础传送带，按 `B` 进入规划。用 `G` 或「设点」标出起点。
2. 沿直线移开几格，按住 Shift 向上滚一层。检查斜坡虚影和出口方向，再固定高处的点。每升降一层至少需要一个水平步长，坡顶要留出净空。
3. 在高处延长一段平带并设点。继续向前，按住 Shift 向下滚一层，再设回到地面的终点。要转向时，把转角放在水平段。用 `R` 调换先走的轴。
4. 确认所有固定点后开工。相邻斜坡的高端可用作后续放置的支撑。若提示待支撑或超距，走到能看清坡端的位置，必要时补上支撑，回到规划后重试。

![一条带上的连续升降预览](screenshots/workshop-plan.png)

一条带始终逐格相连。原地垂直爬升、同格回折、转弯处同时变高都无法铺设，遇到这些情况可以拉长直段，或把拐点移到平地。要向下垂直送料，可以选用重力滑道。

单独放一段时，正常点击地面铺平带。要手放斜坡，潜行并点支撑顶面靠边的位置。观察虚影，以较低一格为斜坡所在位置。连续施工根据两端高差选坡，不必逐块潜行操作。

### 如何读虚影

| 画面 | 含义 |
| --- | --- |
| 金色设备高亮 | 指针选中的现有设备 |
| 青绿色虚影 | 有材料、可触及，当前有可用的放置面 |
| 淡紫色虚影 | 等待前面的方块成为支撑，开工时还会再次检查 |
| 天蓝色虚影 | 已发起这一次放置，正在等待服务器确认 |
| 红色虚影 | 受阻。检查占用、支撑、设备朝向、视线或服务器限制 |
| 黄色或橙色虚影 | 距离太远或物料不足，工具栏分别统计数量 |
| 灰蓝色虚影 | 已有匹配的方块，重试时跳过 |

**确认后怎样补建**　按 Enter 后施工目标固定。每次只向游戏提交一格，收到服务器确认后再判断下一格。被拒的格子会保留，其他能放的格子可以继续。缺料时补回同一手持栏位，距离不足时按 `B` 回到人物身边走近，再按 `B` 查看原计划，核对后按 Enter 重试。施工暂停时不会自动补建。改拿其他方块、按 Delete 或退出作坊视角会结束计划。

**设备方向**　冲压机虚影上的箭头表示出口，线上箭头表示路线走向。旋转镜头导致已确认的冲压机朝向改变时，先转回再按 Enter，或按 Backspace 回到编辑。水平传动轴和水车需要能看见的同轴支撑面，不能用地面顶面代替。批量施工支持作坊设备及一部分常用建筑方块，复杂交互方块仍需手动放置。

### 批量放置实拍（alpha.2 界面）

第一条路线用四台朝北的冲压机测试批量摆放。服务器拒绝其中一格后，其他三台留在原位。再次确认时，服务器只收到了缺口处的一次放置。

![冲压机预览和箭头](screenshots/batch-row.png)

[查看设备高亮](screenshots/batch-hover.png) · [查看被拒的一格](screenshots/batch-denied.png) · [查看补建结果](screenshots/batch-built.png)

第二条路线从 Y=4 通往 Y=5。先铺底层，再借新铺的方块抬高一格，最后继续向侧面接到上层。这里用金块便于辨认每格的实际位置。

![跨层路径预览](screenshots/batch-rise.png)

[查看完成后的台阶和悬空段](screenshots/batch-bridge.png)

## 试一次两层施工

1. 在空地围出一间小屋，站在屋外留有视线的一侧。挑两块不同颜色的方块，分别标出地面和屋顶。
2. 按 `B`，观察左上角的施工层高度。按住 Shift 滚动，直到屋顶消失。切层需要重新生成部分区段的网格，可能短暂显示上一层。
3. 指向底层的方块顶面，再移到它的侧面。切换四个朝向，核对指针与坐标。向外平移镜头，确认距离过远时无法施工。
4. 按 `B` 回到角色，观察屋顶是否恢复。再按 `V` 检查原版转头、快捷栏和交互。

剖切仅改变客户端对地形、流体和方块实体的显示，不拆除楼板，不改光照计算。生物、掉落物、粒子以及独立绘制的自定义几何可能仍然可见。规划不会暂停世界。

### 切层实拍（alpha.1 界面）

**Y=4**　上方横梁和高柱被隐藏，金块放在准星指向的施工格。

![在施工层放置金块](screenshots/planning.png)

**Y=8**　拆掉金块后上移四层并平移镜头。横梁恢复显示，橙色准星表示当前格无法交互。

![上移四层后观察横梁](screenshots/upper-layer.png)

**回到跟随**　镜头返回角色身边，楼层限制解除。

![回到人物跟随视角](screenshots/follow.png)

<a id="press"></a>

## 用冲压线检查朝向

创造物品栏中搜索「虚境」。准备机械冲压机、传动轴、水车、两个木桶和 8 个普通铁锭。用木桶可以避免相邻箱子自动连接。

1. 按住中键水平拖动，直到左上角显示朝南，再放置冲压机，机器正面会朝北。在北侧紧贴放输出桶，南侧放输入桶。
2. 站到能看见机器东侧的位置，点东侧面水平接一根传动轴。沿同一方向点轴端放水车。轴和轮都要沿东西方向，点地面会放成竖轴。支持一条直线上 1 至 8 根轴。
3. 在水车北侧或南侧做浅水槽，让流动水经过轮缘。直接贴水源方块不会提供动力。
4. 将 8 个普通铁锭放入南侧桶，查看北侧桶的产出。加工时断轴，检查进度是否暂停。恢复后堵住输出，确认机器会等待空位。清空出口，最终应得到 8 张铁板。

当前冲压配方用普通铁锭。热坯、蓝图和引热纹的设计见[完整玩法规格](Veilmatics-Mod.md)。

<a id="logistics"></a>

## 传送带、重力滑道与分流器

先在创造模式准备两个木桶、一个重力滑道和几段基础传送带。把传送带铺在同一层，检查预览中的流向。让最后一段正对输出桶，第一段上方放滑道，再在滑道正上方放输入桶。往上面的桶放入几个铁锭，观察楼下收料。

![传送带爬升后回到地面，右侧分流器向三条支路送料](screenshots/workshop-line.png)

要让楼上的传送带接到楼下，可以[规划连续下坡](#ramps)，也可以把上层带末端对准同层滑道，滑道正下方再接下层带。传送带也可以从正后方的箱子或木桶取料。带面有低对比度的导向纹，青绿色小灯表示这一段有货。每段最多暂存一件物品，出口满时先停在带上，腾出下游空位后继续前进。

**如何控制转弯**　同一条线上的每一格指向下一格，终点沿用最后一段的走向。基础传送带间距固定为一格。规划时根据虚影检查流向，建成后可以指向带段查看方向。

**用分流器给多条线送料**　在分流器背面接入上游带，在前、左、右三个方向接出料带或收料桶。未设置样品时，分流器轮流把物品交给可用出口。试着填满一个收料桶，其他方向仍可继续收料。所有出口都堵住时，物品留在设备中等待空位。

**按物品分拣**　主手留空、副手拿样品，潜行右击分流器。样品不消耗，同类只走前方，其余只走两侧。指定出口堵住时不会换到另一类出口。主手留空右击查看。分流器空了才能换样或清样。如果货到了出口却送不走，把普通剪刀放在副手，主手留空，站着右击取回这件货。双手留空、潜行右击可清掉样品。可用[月晶匣与铁板](Midgame.md#sorting)试一条混料线。

| 设备 | 工作台配方 | 产量 |
| --- | --- | --- |
| 基础传送带 | 上排三块木板，下排依次放传动轴、铜锭、传动轴 | 6 段 |
| 重力滑道 | 左右两列各从上到下放铜锭、木板、铜锭，中间一列留空 | 4 个 |
| 传送带分流器 | 上排中央放铜锭，下排依次放传送带、传动轴、传送带 | 1 台 |

三种物流设备均可独立运转，回收设备需用石镐或更好的镐。若要给冲压机送料，先将输出桶放在冲压机进料侧。

## 构建与自动检查

在仓库根目录使用 Java 25 和随附的 Gradle Wrapper。第一次构建需要下载开发依赖。Windows 用户把 `./gradlew` 换成 `gradlew.bat`。

| 命令 | 用途 |
| --- | --- |
| `./gradlew build` | 编译、运行单元测试，生成 `build/libs/Veilmatics-0.1.0-alpha.8.jar` |
| `./gradlew runClient` | 启动开发客户端 |
| `./gradlew runGameTestServer` | 在 `build/gametest` 下运行独立游戏测试，检查断轴、积压、复工、传送和物料总量 |
| `python3 tools/check_resources.py` | 核对模型、贴图引用、方块状态、配方、掉落和中英文翻译 |
| `python3 tools/export_demo.py` | 导出 alpha.5 的试玩作坊离线导览 |
| `python3 tools/export_workshop4.py` | 导出 alpha.4 的目标选择、上下坡和物流实拍导览 |
| `python3 tools/export_controls.py` | 导出 alpha.3 的工具栏与平带示例 |
| `python3 tools/export_workshop.py` | 导出 alpha.2 的六张批量施工截图和说明 |

<a id="checks"></a>

## 原有建造与物流验证（alpha.4）

本轮快捷栏、模式切换和作坊产线的验证见[试玩记录](Demo.md#checks)。

- 在 Minecraft 26.4 开发客户端的独立本地世界中，通过测试代码切换视角、平移、旋转和升降施工层。当前实拍采用离屏渲染、官方简体中文与原版字体，分辨率 1280×720，界面缩放为 2。测试用的自动化代码、存档和游戏资源不随模组分发。
- 在本地创造世界中，方块与实体触及距离均从 5 格变为 6 格，返回原版后均恢复到 5 格。选中生物或分流器后移开光标，轮廓仍在。锁定生物后，光标直射命中地面、与目标碰撞箱相差约 0.2 格，触发普通攻击后目标生命值由 7 变为 6。
- 三个固定点分别位于 Y=10、11、10。预览中有六格可放、一格待支撑。确认后七个带段均已落地，依次为两段平带、上坡、平带、下坡、两段平带。
- 把中间固定点再抬高一格，确认后同样完成了全部七格，包含连续两格上坡和连续两格下坡。[查看跨两层成品](screenshots/workshop-double.png)。
- 六组 Java 检查覆盖镜头、拾取、工具栏布局、路径计算、放置确认和冷压。独立 GameTest 运行了七个物流场景、一个触及距离场景、一个水力冲压场景和一个原版自检。物流场景涵盖坡带、分流、实际放置、拆除和积压恢复。
- 在客户端检查了 16×16 新带面、斜坡接缝、分流器和在途物品的显示。系统指针由窗口绘制，游戏截图中通常看不到鼠标箭头。
- alpha.4 未测专服。后续已核对[本机开发服重启时的货物和压机进度](Veilmatics-Mod.md#本机开发服重启验证)。独立安装服、多人建造、长时间帧率和实体键鼠手感仍需实测。

## 实现入口

| 关注点 | 入口 |
| --- | --- |
| 相机、按键和角色移动 | [CameraController](../src/main/java/io/github/tki_sor/veilmatics/client/CameraController.java) · [ClientEntry](../src/main/java/io/github/tki_sor/veilmatics/client/ClientEntry.java) · [方向测试](../src/test/java/io/github/tki_sor/veilmatics/client/CameraControllerTest.java) |
| 模式和底部物品栏 | [WorkshopMode](../src/main/java/io/github/tki_sor/veilmatics/client/WorkshopMode.java) · [HudMixin](../src/main/java/io/github/tki_sor/veilmatics/client/mixin/HudMixin.java) · [WorkshopHotbar](../src/main/java/io/github/tki_sor/veilmatics/client/WorkshopHotbar.java) |
| 试玩入口和任务 | [DemoLaunch](../src/main/java/io/github/tki_sor/veilmatics/client/DemoLaunch.java) · [DemoSession](../src/main/java/io/github/tki_sor/veilmatics/server/DemoSession.java) · [DemoWorkshop](../src/main/java/io/github/tki_sor/veilmatics/server/DemoWorkshop.java) · [DemoQuest](../src/main/java/io/github/tki_sor/veilmatics/client/DemoQuest.java) · [作坊测试](../src/gametest/java/io/github/tki_sor/veilmatics/gametest/WorkshopGameTests.java) |
| 光标投影、施工层与距离 | [WorkshopPicking](../src/main/java/io/github/tki_sor/veilmatics/client/WorkshopPicking.java) · [WorkshopPickingTest](../src/test/java/io/github/tki_sor/veilmatics/client/WorkshopPickingTest.java) |
| 系统指针和工具栏 | [MouseMixin](../src/main/java/io/github/tki_sor/veilmatics/client/mixin/MouseMixin.java) · [MinecraftMouseMixin](../src/main/java/io/github/tki_sor/veilmatics/client/mixin/MinecraftMouseMixin.java) · [WorkshopDock](../src/main/java/io/github/tki_sor/veilmatics/client/WorkshopDock.java) |
| 路径、折点和设备间距 | [BuildRoute](../src/main/java/io/github/tki_sor/veilmatics/client/BuildRoute.java) · [路径测试](../src/test/java/io/github/tki_sor/veilmatics/client/BuildRouteTest.java) |
| 预览、确认和施工 | [WorkshopPlan](../src/main/java/io/github/tki_sor/veilmatics/client/WorkshopPlan.java) · [PlanPlacement](../src/main/java/io/github/tki_sor/veilmatics/client/PlanPlacement.java) · [PlacementAck](../src/main/java/io/github/tki_sor/veilmatics/client/PlacementAck.java) |
| 选中目标与距离加成 | [WorkshopTarget](../src/main/java/io/github/tki_sor/veilmatics/client/WorkshopTarget.java) · [WorkshopReach](../src/main/java/io/github/tki_sor/veilmatics/server/WorkshopReach.java) |
| 设备高亮和虚影 | [WorkshopOverlay](../src/main/java/io/github/tki_sor/veilmatics/client/WorkshopOverlay.java) |
| 分层渲染和屏幕提示 | [WorkshopCutaway](../src/main/java/io/github/tki_sor/veilmatics/client/WorkshopCutaway.java) · [WorkshopHud](../src/main/java/io/github/tki_sor/veilmatics/client/WorkshopHud.java) |
| 客户端注入范围 | [Mixin 清单](../src/main/resources/veilmatics.mixins.json) |
| 传送带与滑道 | [BeltRoute](../src/main/java/io/github/tki_sor/veilmatics/client/BeltRoute.java) · [TransportBlock](../src/main/java/io/github/tki_sor/veilmatics/server/TransportBlock.java) · [TransportBlockEntity](../src/main/java/io/github/tki_sor/veilmatics/server/TransportBlockEntity.java) · [TransportRenderer](../src/main/java/io/github/tki_sor/veilmatics/client/TransportRenderer.java) · [物流测试](../src/gametest/java/io/github/tki_sor/veilmatics/gametest/ConveyorGameTests.java) |
| 水力与冲压 | [服务端交接](../src/main/java/io/github/tki_sor/veilmatics/server/MechanicalPressBlock.java) · [冲压规则](../src/main/java/io/github/tki_sor/veilmatics/simulation/press/PressRule.java) · [游戏内测试](../src/gametest/java/io/github/tki_sor/veilmatics/gametest/PressGameTests.java) |
