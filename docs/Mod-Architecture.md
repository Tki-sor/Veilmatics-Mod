# 虚境 · Mod 代码架构

[类依赖图](mod-architecture.svg) · [手机长图](mod-architecture.png) · [类型索引](../.arch/dashboard.html#code-index) · [运行时图](mod-runtime.svg) · [功能规格](Veilmatics-Mod.md)

**当前交付一个 `veilmatics` Mod。** 工程使用 Minecraft 26.4、NeoForge 26.4.0.31-beta 和 Java 25。优先完善斜俯视建造和施工层交互，用水力冲压验证摆放与接线。下文的六个包和 26 个类型描述后续设计，当前代码范围与验证情况见[原型说明](Prototype.md)。

在[交互看板](../.arch/dashboard.html#code)点一个类，查看包名、职责、字段、方法、调用约束以及正反向依赖。图中只画关键边。[核心接口手册](Mod-API.md)和看板共用 [mod-types.json](mod-types.json)，共 26 个命名类型、60 条直接依赖。统计包含消息和状态值，省略 JDK、游戏库、加载器与内部辅助类型。

| 要查的行为 | 关键类型 |
| --- | --- |
| 提交蓝图与防止重复扣料 | [BuildController](Mod-API.md#buildcontroller)、[BuildHandler](Mod-API.md#buildhandler)、[WorldAdapter](Mod-API.md#worldadapter) |
| 合并物料、动力和工艺条件 | [WorkshopRules](Mod-API.md#workshoprules)、[PressRule](Mod-API.md#pressrule)、[StepPlan](Mod-API.md#stepplan) |
| 提交成功后更新画面 | [ViewPublisher](Mod-API.md#viewpublisher)、[MachineView](Mod-API.md#machineview)、[MachineRenderer](Mod-API.md#machinerenderer) |
| 卸载时保留待出成品 | [MachineBlockEntity](Mod-API.md#machineblockentity)、[MachineState](Mod-API.md#machinestate)、[StateCodec](Mod-API.md#statecodec) |

![六个包与主要类型的静态依赖关系](mod-architecture.svg)

## 1. 依赖方向与状态归属

**类依赖图的箭头由使用方指向依赖项**。蓝色实线表示调用或注册，紫色虚线表示使用某个值类型。同名框在不同视图中代表同一个类。例如，`ViewPublisher` 和 `MachineRenderer` 都引用 `MachineView`，两端无需导入对方的实现。

**[运行时图](mod-runtime.svg)的箭头表示实际数据流。** 例如机器状态从服务端发往客户端，施工请求反向传输。单人游戏沿用同一套服务端规则。

### 包之间允许的直接依赖

| 包 | 直接依赖的项目包 | 核心类型 |
| --- | --- | --- |
| `bootstrap` | `network`、`server` | `Veilmatics`、`ContentRegistry` |
| `client` | `network` | `ClientEntry`、`BuildController`、`MachineRenderer` |
| `network` | 无 | `BuildRequest`、`BuildReply`、`MachineView` |
| `server` | `network`、`simulation`、`storage` | `BuildHandler`、`WorkshopTick`、`WorldAdapter`、`MachineBlockEntity`、`ViewPublisher` |
| `simulation` | 无 | `WorkshopRules`、6 个规则与结构检查类、5 个模型值类型，见下表 |
| `storage` | `simulation.model` | `StateCodec` |

### 工艺内核

| 相对 `simulation` 的位置 | 核心类型 | 协作方式 |
| --- | --- | --- |
| 包根 | `WorkshopRules` | 统一分配动力、物料与目标容量，返回一个不可变计划 |
| `transport` | `TransferRule` | 预留来源数量和出口空间，防止两台设备取走同一件物料 |
| `mechanical` | `ShaftRule` | 根据本刻有效连接计算可用功率，结果交给调度规则 |
| `thermal` | `FurnaceShape`、`HeatingRule` | 结构变化时重新判定炉膛，生产时复用判定值计算温升 |
| `press` | `PressRule` | 接收功率值和坯料状态，判断推进、暂停或等待交付 |
| `glyph` | `GlyphRule` | 热量转移与魔力消耗同时成立或一起取消 |
| `model` | `TickInput`、`StepPlan`、`ProcessSpec`、`MachineState`、`Batch` | 分别表示输入快照、变更计划、配方条件、机器状态和物料批次 |

`simulation.model` 不引用任何具体规则。各规则只依赖值类型，由 `WorkshopRules` 负责组合。例如 `PressRule` 只接收已分配的功率值，将来换用其他动力来源时可继续沿用冲压逻辑。

### 世界与状态边界

| 建议包 | 边界与依赖 | 数据归属 |
| --- | --- | --- |
| `bootstrap` | 在公共入口注册内容、配方类型和消息，单独接入客户端入口 | 注册标识与资源，公共入口不能在类加载时引用客户端渲染类型 |
| `client` | 从输入生成 `network.BuildRequest`，根据 `network.MachineView` 渲染 | 镜头、选区、施工虚影、动画插值都只在本地 |
| `network` | 定义操作请求、失败反馈和显示数据格式，传输层按所选加载器接入 | 只带必要的值，不传世界、机器对象或可变库存引用 |
| `server` | `WorkshopTick` 驱动工艺计算，`WorldAdapter` 负责读取和提交 | 服务端方块实体持有真实库存、进度、批次和配置。连接索引只作缓存 |
| `simulation` | 用输入值、上一步状态和已解析的配方算出 `StepPlan` | 临时计算结果没有写世界的权限，规则测试可用普通 Java 值运行 |
| `storage` | `StateCodec` 按版本保存和恢复状态值，由服务端接入区块生命周期 | 存档记录已提交的状态，不保存客户端缓存、未执行的计划或临时连接图 |

资源按 `assets/veilmatics` 与 `data/veilmatics` 分开。前者放模型、贴图、语言资源，后者放配方、标签和掉落。整合包可改配方参数，机器交接和扣料规则留在 Mod 内。

<a id="2"></a>

## 2. 俯视建造

### alpha.8 的菜单和设置导航

`DemoLaunch` 把主菜单布局交给 `FrontierTitle`。菜单项的选中提示和背景缆车单独绘制，原控件继续处理激活、键盘焦点和无障碍朗读。主菜单移除 Realms 入口和附属角标，保留多人游戏。

`FrontierPause` 把单人保存退出或联机断开排在文字菜单末尾，沿用原版按钮的回调和举报草稿处理。暂停菜单移除提交漏洞和外部反馈入口，保留玩家管理。键盘导航和鼠标点击都应跳过已移除的控件。

主菜单和 `FrontierPause` 都从原版设置入口打开分类。`SettingsTabs` 连接游戏、显示、声音、按键和辅助五页。主分类之间切换时保留最初的调用页，切换次数不会增加返回层级。分辨率确认、按键录入、资源包重载等操作仍使用各自的原版实现。子页面完成后回到所属页面。

语言选择在「游戏」分类中展开，保留顶部导航。列表搜索和选中项属于当前页面的临时状态。应用语言时才修改游戏选项并请求重载。辅助选项分布在对应的显示、声音和按键页面，集中页与分类页共用原版选项，避免维护两套值。

设置页使用 `SettingsList` 对齐内容区。`FrontierControls` 绘制按钮、开关和滑杆。修改页宽或界面缩放时，应同时检查控件位置、点击范围、滚动裁剪和键盘选中位置。

「显示」的三个分区按钮定位到同一选项列表。选项值由游戏自身保存。高对比度沿用原版控件皮肤。[设置说明和实拍](Expedition.md#settings)列出常用入口。

### alpha.6 的新世界和生存进度

`FrontierWarmup` 利用主菜单载入时的空闲时间准备注册表。`FrontierCreateScreen` 接收名称、种子和世界选项。表单出现后，`FrontierPreparation` 为本次创建准备数据包。提交时才使用最终选项，新档创建、重进和教学入口分别处理。普通世界和既有存档不写入营地。选择高级设置时交回游戏原有流程。

`IndustrialGenerator` 和 `IndustrialFeatures` 使用种子与世界坐标决定地形和资源。单人开拓世界额外由 `FrontierSession` 识别新建会话，`FrontierCamp` 安置工作区和初期矿点。`FrontierOrders` 记录目标完成情况，客户端 `Fieldbook` 显示手册和提示。创造教学关继续使用下述独立入口。

### alpha.5 的输入与试玩

作坊视角下，`WorkshopMode` 管理建造和攻击，`CameraController` 管理跟随和规划。进入规划时统一切到建造。切换到攻击时，停止当前挖掘与施工，镜头回到跟随。按键和屏幕模式按钮走同一切换逻辑。离开作坊视角会清理计划并恢复原版输入。

`HudMixin` 在作坊视角接管 `Hud.extractItemHotbar`。`WorkshopHotbar` 复用游戏的槽位渲染，`WorkshopDock` 定义绘制与点击区域。原版玩家物品栏仍是九格内容、选中槽和副手的唯一来源。

单人试玩使用独立入口。`DemoLaunch` 请求新建平坦世界，`DemoSession` 识别新建请求及已有试玩存档，`DemoWorkshop` 仅在新建时布置院落。集成服务器运行既有的物流和冲压逻辑。`DemoQuest` 观察真实出料和训练目标，保存进度，向界面提供只读状态。专用服务器不需要加载客户端的菜单、任务卡和 HUD。可从[实拍与验收](Demo.md)查看流程。

### 后续蓝图设计

`entry_input` 由 `BuildController` 生成 `BuildRequest`，`BuildHandler` 取得真实玩家身份，校验后调用 `WorldAdapter.place`，通过 `BuildReply` 返回结果。蓝图传递方块、相对位置、朝向和允许复制的配置。服务端重新检查权限、施工距离、区块、占位和建材，再扣料放置。失败时回传受阻位置和原因。库存、温度、加工进度与外部符文绑定都不能从预览带入世界。

施工成功后只让受影响的连接和多方块结构重新校验。专用服务器启动时不加载镜头与渲染类。M0 先验证方块装载、放置、朝向与重进世界，M2 再验证楼层遮挡和蓝图复制。

<a id="3"></a>

## 3. 跨层供料

`feed` 由 `TransferRule.reserve` 写入本刻共享的 `StepPlan.Builder`，`WorldAdapter.tryCommit` 负责复核与交接。箱子、滑道、带段、炉口和机器各自持有所在位置的物料。一件物料同一时刻只有一个归属。带段记录顺序和位置，客户端只画移动。

服务端按确定顺序处理交接。接收端不可用时不取料。同一来源或同一出口出现竞争时，复核剩余物料和容量，只允许成功的数量变更归属。跨区块边界不强制加载。M2 验证下游满、边界卸载和重载，核对上游、在途和下游件数总和。

<a id="4"></a>

## 4. 自由炉体与加热

`core_transform` 由 `WorldAdapter` 采集炉墙和接口信息。`FurnaceShape.check` 在结构变化时区分完整、缺口和部分区块不可见。缺口提示维修位置，暂时不可见时暂停相关工序，重载后复核。正常生产时 `HeatingRule` 复用校验结果。

规则以有效炉膛、燃料、批次温度和配方为输入。扩大炉膛只增加可容纳的批次，供热功率仍约束实际产出。M3 用同一批铁锭比较单炉扩建与双炉并联，记录燃料和等料时间。普通合堆不换热。

<a id="5"></a>

## 5. 水力冲压

当前由 `MechanicalPressBlock` 在服务端计划刻检查轴、水流和相邻容器，交给 `PressRule` 推进冲压。铁锭直接冷压成铁板，断轴时保留在制品和进度。M3 若接入热坯，只有新工艺检查温度，旧线仍可冷压。

### 后续调度设计

`StepPlan` 描述预期的来源状态、目标容量、物料变化和新进度。世界适配层在服务端线程复核再写入，过期计划丢弃重算。一次完成只生成一件成品。出口被占用时，已制成的板留在机器输出位，后续只重试交付。

M1 以 8 个铁锭试验断轴、存档重进、两人竞争取料和堵塞恢复。清空出口后应累计得到 8 张板，无重复扣料或产出。

### 一次冲压如何执行

| 顺序 | 调用与结果 | 冲突或异常 |
| --- | --- | --- |
| 1 | `WorkshopTick` 调用 `WorldAdapter.capture(workshopId, gameTime)`，快照可用时得到 `TickInput` | 邻接区块未加载时禁用相应交接 |
| 2 | `WorkshopRules.plan(input)` 组织规则，用 `ShaftRule` 的功率值驱动 `PressRule` | 同一刻的各笔操作共享预留记录，新产物下刻才参与下一道加工 |
| 3 | `WorldAdapter.tryCommit(plan)` 先复核涉及的状态版本和实际槽位，再替换方块实体的状态 | 若玩家已拿走原料，整笔相关变更作废，不扣能、不增加产量，下刻重新采样 |
| 4 | `ViewPublisher` 把成功提交的状态转换为 `MachineView` | 画面丢帧或重连时重新同步，不能重放生产动作 |

自动保存和区块卸载由世界生命周期触发。每刻只更新已提交的内存状态，不要求每刻写盘。

<a id="6"></a>

## 6. 铁板入库与余热利用

`final_output` 由 `TransferRule` 交接成品，`GlyphRule` 计算可选的余热回收。`MachineBlockEntity` 委托 `StateCodec` 读写已提交的 `MachineState`。普通冲压可独立完成。取热点和受热点都有物料、温差足够且魔力可用时，才一起提交热源降温、冷料升温与魔力消耗。冷端所得热量不能超过热端释放量。M4 比较无符文、压前取热和压后取热。

提交后生成只读视图，首次观察给完整显示状态，后续只同步变化。存档保留库存、在途位置、批次温度、剩余燃料、加工进度、待出成品、晶体余量和符文配对。区块停止运行时暂停，恢复后重查连接，不按现实时间补产、补耗或补算冷却。

## 7. 后续怎么扩展

| 需要出现时 | 优先复用的边界 |
| --- | --- |
| 蒸汽、电力和化工 | 工艺规则增加新的供能或介质条件，服务器仍负责世界读写和状态提交 |
| 实验与自动灌注 | 复用样品交接、配方、进度保存和停机原因，新增实验记录和晶体补给 |
| 分级工业计算机 | 本地温控和分流先用原有机器状态。后续控制器读取授权视图，发出受校验的控制请求 |
| 可选 NekoJS 集成 | 通过独立接入层复用读数和控制权限，脚本无法直接取得库存写权限，基础线无脚本也能运行 |

实际包名以 [Java 源码](../src/main/java/io/github/tki_sor/veilmatics) 为准。客户端镜头与鼠标拾取集中在 `client`，设备注册在 `bootstrap`，冲压机与世界交互在 `server`，单步冲压规则在 `simulation.press`。

## 现有实现 · 多层规划

| 变化来源 | 负责的类型 | 处理结果 |
| --- | --- | --- |
| 系统指针和窗口焦点 | `MouseMixin`、`MinecraftMouseMixin`、`CameraController` | 作坊视角使用系统指针。切回原版后交还鼠标控制 |
| 按钮、快捷栏和场地 | `WorkshopDock`、`ClientEntry` | 共用布局判定悬停与点击。操作按钮时只使用固定点，支持键盘确认到实时预览终点 |
| 鼠标、当前高度与相机方向 | `WorkshopPicking` | 当前层的格点。无支撑的空格仍可作为路径目标 |
| 已固定的点、活动端点、转向和间距 | `BuildRoute` | 逐面相邻的格点路径，按固定间距取施工位置。重复经过同一格只安排一次 |
| 连续传送带 | `BeltRoute` | 将折点间的高差分配到直段，在低处标明上坡或下坡。转弯格保持水平。拒绝相互占用或没有足够长度的线路 |
| 手持物、占位、距离、支撑面 | `PlanPlacement` | 每格的预期方块状态、施工条件和可用点击面 |
| 预览、确认、暂停、重试 | `WorkshopPlan` | 编辑时随光标刷新，提交后以已确认的位置为准。未完成处保留供重试 |
| 画面与提示 | `WorkshopOverlay`、`WorkshopHud` | 在世界里绘制设备、朝向、折线和状态颜色，在屏幕上汇总数量及当前可用操作 |
| 服务端应答 | `PlacementAck` | 跟踪本次原版交互的预测序号，收到确认后重新核对实际方块 |

传送带施工优先选择角色看得到且可以操作的远端格，减少先放的近处带段遮住转角的情况。这个顺序仅影响施工，物品流向仍由整条路径决定。坡段的高端可以为相邻的高层带提供支撑，反向施工时低处的带也可以先放。蓝图尚待开发。

## 现有实现 · 目标与触及距离

`WorkshopPicking` 根据屏幕位置生成相机射线，`WorkshopTarget` 单独保留跟随模式下点选的方块或生物。鼠标移动只改变悬停对象，点击才触发交互。攻击时直接命中的生物优先。对附近的已选目标，检查光标与碰撞箱的距离、遮挡和玩家实际触及范围。

`WorkshopReach` 接收模式切换，在服务端管理方块和实体两项临时属性修饰。各项加成固定为 1 格，离开作坊视角撤销，其他修饰仍由各自的来源管理。操控方式见[目标选择](Prototype.md#target)。

## 现有实现 · 跨层物流

`TransportBlock` 管理平带、斜坡、重力滑道、机械提升机和分流器的交互。带段的 `slope` 属性可取 `flat`、`up`、`down`，默认水平。上行段向前上方输出，下行段由后上方承接，斜坡都放在较低一格。坡顶需要净空。

`TransportBlockEntity` 保存单件在途物料、最早交付时间和进入方向。下游不可用时由原设备继续持有物料。装上月钢驱动器不改动这件货的计时，新货在该带段的最短停留时间从 8 刻降到 4 刻。提升机每节至少 12 刻，向下找底节的机械动力。

分流器默认在前、左、右三个可用出口间轮转。设置样品只保存物品 ID，同类走前方，其余走两侧，指定出口堵塞则等待。木桶和箱子可用作缓冲。

`TransportRenderer` 根据同步过来的物料和方向显示带面、拐角和滑道内的物品，随施工层一起剖切。渲染不写入库存。搭建步骤见[跨层送料](Prototype.md#logistics)，服务端场景见[物流测试](../src/gametest/java/io/github/tki_sor/veilmatics/gametest/ConveyorGameTests.java)。

`ConnectedBeltModel` 在编制区块网格时根据相邻带的入口选取连接面。斜面把带壳和灯光一起倾斜。转角用圆弧过渡物品位置。连接外观不作为存档状态，拆装后根据邻居重新计算。

## 现有实现 · 月光灌注与扩产

`MechanicalPressBlock` 升级后冷压时间减半。出料的铁板可以分给两个工位：

- `AlloyFurnaceBlock` 的进料、燃料、出板和淬火口按机台接口解析。旧的后进料、顶供煤、前出板仍可用；补水可接机内水箱，旧桶路可保留。普通炉热与加工进度由 `AlloyFurnaceRule` 计算。
- `MoonInfuserBlock` 用月能把铁板灌注成魔钢。露天机也能从后方收空匣、向前交付满匣。室内机缺月能时从左边取满匣、右边还空匣。`MoonResonatorBlock` 可以用水力或电力代替露天机充匣。

`SluiceBlock` 检查侧面的水流和下方容器，按三铁一铜产出金属粒。接法见[作坊序章](Midgame.md)，整线测试见 [MidgameGameTests](../src/gametest/java/io/github/tki_sor/veilmatics/gametest/MidgameGameTests.java)。

## 现有实现 · 工业篇

工厂按一次实际交付结算。原料可以在相邻容器，也可由传送带、滑道或邻机送入限定用途的暂存位。机器以 `MachinePorts` 解析各接口；下文所说的原料口、主产口等是角色，不是固定朝向。接法见[从木桶线换到直连](WorkshopHandoffs.md)。

1. `ElectricWorkshopBlock` 检查红石、配料和出口后分段取电。电解晶片一批消耗 250 mB 机内水，产出晶片和铜粒；普通装配一批交付两个空匣。终步再次核对交接条件，不能以丢掉副产物的方式放行主产物。暂存物由 `WorkshopHatch` 管理，不把全套库存广播给附近观察者。
2. `PowerCableBlock` 从负载端搜索可供电的路径，每条路径最多 16 段，每次最多检查 64 个导体，不强载区块。`PowerWindow` 按最近 10 刻实际送出的焦耳数限流，`EnergyBuffer` 记录已投入的功或可继续供给的余能。详见[电力检修](Power.md)。
3. `SteamGeneratorBlock` 在余能不足、实际交付时才开新炉。直排消耗 1 B 水和一份燃料，优先用内部水箱；用旧水桶时退回空桶。冷凝回路保留蚀刻晶片和引水，用冷却口的水或有散热余量的调蓄罐冷却。冷端失效会阻止下一炉点火，不会把已有余能清零。`CHARGE` 是粗略指示，不能代替实际焦耳数。
4. `MoonResonatorBlock` 蓄振到 40 步才交换空匣与满匣。水力每次走 1 步；装晶片后可用 4 kJ 电能走 5 步，余热桥也可替代这一段做功。再放魔导芯片可让水力优先。已有热量或水力承担的动作不再重复计电。
5. `FrontierOrders` 分开保存原有 16 个目标和工业篇 5 个目标的进度。总钢板数沿用旧计数。工位产量在交付时增加，不按库存反复扫描；做过或放过发电机、铜缆则分别查原版统计。装配后按充匣、换匣、出钢的顺序记账。最近 64 个换匣位置中的任一工位交付魔钢即可完成，随即清除位置记录；旧存档的单位置记录也能继续用。不追踪单件匣子。
6. `Fieldbook` 在单人开拓世界每 10 刻取得一份玩家进度快照，供手册和界面提示使用。手册按本章显示首个未完成目标。完成序章默认进入工业篇，仍可切回旧章看选做设备。工业篇完成后继续翻页可看配方和 `FieldbookLayout` 两层图。悬停显示物料与相对坐标，不向服务端发送施工命令。

`electric_workshop_chain` 保留了电解槽前桶与装配机顶桶共用的守恒测试。它对应[紧凑四工位](Industry.md#stack)的一种接法，不是唯一的摆法。旧档与早期验收见[工业篇验收记录](../魔导工业整合包规划.md#industry-checks)。

### 水从哪里来，显示到哪里

- `FluidLine` 只在本次请求里走访已加载且可工作的邻管，以入口为根构造有界的广度优先树。最多 64 段，超限不提交半张网。生产机优先于备用罐，调蓄罐放水只补机器低水位。相反方向的流量按口分开记录。
- `ProcessBuffer` 保存水量、热芯介质和保留水位。插入、抽取或生产扣水实际提交后才改变读数。机身和水平玻璃管共享 `ReserveGlass` 的液面，跨过管底、管顶或保留线时，即使只变了 1 mB 也要同步。
- 渲染端的 `StandingColumn` 只展示与开启的罐口相通、能达到该高度的静水。`SightGlass` 从已提交的交付画出短时流光；接头同面发生相反流向时不猜方向。管内画面不创建另一份可抽取的库存。详见[水路实测](WaterValidation.md)。
