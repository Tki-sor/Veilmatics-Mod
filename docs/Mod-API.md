# Veilmatics · 核心类型与接口

[架构说明](Mod-Architecture.md) · [手机看板](../.arch/dashboard.html#code-index)

本手册描述一个 Mod、六个包的目标接口。当前开发基线为 Minecraft 26.4、NeoForge 26.4.0.31-beta 和 Java 25。已接入的类及其验证范围见[原型说明](Prototype.md)，其余签名仍是设计草案。

- **读法**　按 Java 记法列出字段和主要签名，省略方法体、常规构造器与 record 自动访问器。record 的字段行表示组件。嵌套类型和辅助方法只隶属所在类型，不额外计入顶层依赖图。各集合和二进制数组跨边界时复制或冻结。
- **接入边界**　`WorldAdapter` 是服务端操作世界的接口。游戏侧实现和测试替身遵守同一复核条件。注册、客户端回调、请求发送和视图发送使用小范围的嵌套接口。无状态规则直接通过具体类调用。
- **数据单位**　`long pos` 表示当前维度内打包的方块位置。时间取有效游戏刻。功率、能量和温度用一致的整数刻度，具体比例由配方平衡决定。跨区块只使用已加载的一侧可确认的信息。
- **施工示例**　`BuildController.request` 发送冻结的选择。连接对应的 `BuildHandler.handle` 校验身份和请求号，调用 `WorldAdapter.place`，将结果转成 `BuildReply`。同一连接里同号同内容的重试只返回缓存回执。
- **生产示例**　`WorkshopTick.tick` 读取 `TickInput`。由 `WorkshopRules.plan` 分配功率和物料，`PressRule.advance` 更新本次草稿。只有 `WorldAdapter.tryCommit` 成功才替换状态并发布变化。旧版本、已拆换设备和不可用的出口不能触发重复交付。
- **恢复示例**　`MachineBlockEntity.save` 只写已提交状态。重载时由 `StateCodec.decode` 验证数据，机器重新检查邻接关系。若卸载前有待出成品，恢复后先交付，不再冲压。临时计划、观察缓存和运行期实例号均不恢复。

本页由[类型清单](mod-types.json)和[设计说明](Mod-API-intro.md)生成。类型全名省略根包名，依赖只列出本项目的核心类型。

**按模块查找**

**[1. bootstrap · 装载与注册](#1-bootstrap)**　[Veilmatics](#veilmatics) · [ContentRegistry](#contentregistry)

**[2. client · 操作与显示](#2-client)**　[ClientEntry](#cliententry) · [BuildController](#buildcontroller) · [MachineRenderer](#machinerenderer)

**[3. network · 消息契约](#3-network)**　[BuildRequest](#buildrequest) · [BuildReply](#buildreply) · [MachineView](#machineview)

**[4. server · 世界读写与调度](#4-server)**　[BuildHandler](#buildhandler) · [WorkshopTick](#workshoptick) · [WorldAdapter](#worldadapter) · [MachineBlockEntity](#machineblockentity) · [ViewPublisher](#viewpublisher)

**[5. simulation · 工艺规则与值类型](#5-simulation)**　[WorkshopRules](#workshoprules) · [TransferRule](#transferrule) · [ShaftRule](#shaftrule) · [FurnaceShape](#furnaceshape) · [HeatingRule](#heatingrule) · [PressRule](#pressrule) · [GlyphRule](#glyphrule) · [TickInput](#tickinput) · [StepPlan](#stepplan) · [ProcessSpec](#processspec) · [MachineState](#machinestate) · [Batch](#batch)

**[6. storage · 存档编解码](#6-storage)**　[StateCodec](#statecodec)

## 1. bootstrap

### Veilmatics

`final class`　`bootstrap.Veilmatics`

公共入口。注册消息与内容，绑定施工处理器和服务端刻回调。专用服务器加载时不解析任何客户端类。

**调用约束**　每个加载环境只初始化一次。仅装配公共内容、消息类型和服务端回调。此处不出现任何客户端类字面量。

**字段**

- `private final ContentRegistry content`　公共注册表，生命周期与 Mod 相同。
- `private boolean initialized`　成功绑定后的重复调用直接返回，注册失败终止本次装载。
- `private final Hooks hooks`　冻结注册前锁定的公共装配入口。

**主要方法**

- `public void init()`　先注册内容和三种消息，再注册施工与世界刻回调。
- `private void registerMessages()`　明确 BuildRequest 只上行，BuildReply 与 MachineView 只下行。

**辅助类型**

- `interface Hooks { void register(Class<?> type, Direction direction); void bindServer(); }`　加载器实现注册钩子。bindServer 按连接装配 BuildHandler，按维度装配 WorkshopTick，断开和卸载时释放。
- `enum Direction { TO_SERVER, TO_CLIENT }`　只表示消息接收方。

**直接依赖**　[ContentRegistry](#contentregistry) · [BuildRequest](#buildrequest) · [BuildReply](#buildreply) · [MachineView](#machineview) · [BuildHandler](#buildhandler) · [WorkshopTick](#workshoptick)

**被依赖者**　无

### ContentRegistry

`final class`　`bootstrap.ContentRegistry`

集中注册物品、方块、方块实体和配方类型。配方数值由数据包提供。

**调用约束**　在注册阶段声明稳定的 veilmatics 资源 ID。每个 ID 只注册一次。数据包重载不重复创建方块。

**字段**

- `private static final String NAMESPACE = "veilmatics"`　命名空间固定，存档中使用完整 ID。
- `private final RegistrySink sink`　游戏注册接口，由公共入口注入。

**主要方法**

- `public void registerContent()`　按方块、物品、方块实体和配方类型的依赖顺序声明内容。
- `private void registerMachines()`　将冲压机等设备的方块 ID 绑定到方块实体工厂。
- `private void registerRecipeTypes()`　注册加热与冲压配方的类型和读取方式，数值来自数据包。

**辅助类型**

- `interface RegistrySink { void machine(String id, MachineFactory factory); void recipeType(String id); }`　只列机器和配方入口，注册时不创建具体世界对象。
- `interface MachineFactory { MachineBlockEntity create(long pos); }`　方块实体按位置实例化，平台所需的上下文由加载器适配层捕获。

**直接依赖**　[MachineBlockEntity](#machineblockentity)

**被依赖者**　[Veilmatics](#veilmatics)

## 2. client

### ClientEntry

`final class`　`client.ClientEntry`

由客户端侧单独装载，注册输入、相机、界面、渲染和消息接收回调。

**调用约束**　由客户端专属入口初始化。网络回调切回客户端线程后再修改界面状态，离开世界时清空当前会话。

**字段**

- `private final BuildController builds`　管理本地施工预览和请求。
- `private final MachineRenderer renderer`　持有当前世界的显示缓存。

**主要方法**

- `public void initClient(ClientHooks hooks)`　绑定按键、拾取、渲染和消息事件。
- `public void onBuildReply(BuildReply reply)`　转交 builds.accept，过期回执不覆盖当前蓝图。
- `public void onMachineView(MachineView view)`　转交 renderer.accept。发现缺口后等待完整视图。
- `public void onLeaveWorld()`　清理选区、在途请求和显示缓存。

**辅助类型**

- `interface ClientHooks { void bind(ClientEntry entry); }`　仅在客户端存在的加载器回调绑定点。

**直接依赖**　[BuildController](#buildcontroller) · [MachineRenderer](#machinerenderer) · [BuildReply](#buildreply) · [MachineView](#machineview)

**被依赖者**　无

### BuildController

`final class`　`client.BuildController`

维护选区、层高与蓝图虚影。发送施工意图，根据回执高亮失败位置，不扣除背包材料。

**调用约束**　本地一次只等待一个施工回执。预览可自由改变，只有回执可以确认施工。相同请求重试时沿用编号与原始内容。

**字段**

- `private int layer`　锁定的施工高度。
- `private long nextId`　本次连接内递增的请求号，从 1 开始。
- `private List<BuildRequest.Part> selection`　当前预览的相对方块和允许复制的配置。
- `private Optional<BuildRequest> pending`　提交时冻结的请求副本，断线即丢弃。
- `private final Outbox outbox`　只允许发出施工请求。

**主要方法**

- `public void preview(int layer, List<BuildRequest.Part> parts)`　复制选区并重新计算虚影，不修改世界。
- `public BuildRequest request(long origin, int quarterTurns)`　无在途请求时分配编号，先记录 pending，再经 outbox 发送。
- `public boolean accept(BuildReply reply)`　只接收待确认编号。失败时保留虚影并标示阻挡位置，成功时只移除所提交的预览。
- `public void clear()`　切换世界时清除预览和 pending。同一连接内不得复用编号。

**辅助类型**

- `interface Outbox { void send(BuildRequest request); }`　出站传输边界。重发只能使用原请求。

**直接依赖**　[BuildRequest](#buildrequest) · [BuildReply](#buildreply)

**被依赖者**　[ClientEntry](#cliententry)

### MachineRenderer

`final class`　`client.MachineRenderer`

按位置缓存当前观察会话的视图，按序应用增量。只用显示数据插值带面和压头，离开区块即清除缓存。

**调用约束**　客户端线程独占。渲染只读取显示值，不执行机器计算。完整视图可建立新基线，增量必须与当前基线相接。

**字段**

- `private final Map<Long, MachineView> cache`　以当前世界的方块位置索引完整视图。
- `private final Set<Long> awaitingFull`　缺少基线或发现版本缺口的位置，在全量到达前不合并后续增量。

**主要方法**

- `public boolean accept(MachineView view)`　拒绝过期会话或旧版本。基线不匹配时标记 awaitingFull，完整包到达后清除。
- `public void render(long pos, float partialTick)`　根据当前快照平滑绘制压头、带面和状态面板。
- `public void forget(long pos)`　停止观察时丢弃该位置的缓存与等待标记。
- `public void clear()`　切换世界时一次清除全部旧会话。

**直接依赖**　[MachineView](#machineview)

**被依赖者**　[ClientEntry](#cliententry)

## 3. network

### BuildRequest

`record`　`network.BuildRequest`

施工请求。传位置、朝向和白名单配置。玩家身份取自连接，材料消耗与权限由服务端计算。

**调用约束**　解码时先检查长度和数值范围，构造时深复制列表与每个配置。服务器拒绝未知方块、越界坐标和未授权配置。

**字段（记录组件）**

- `long requestId`　同一连接内唯一的正数，不作为身份凭据。
- `long origin`　世界中的施工原点，维度由真实连接确定。
- `int quarterTurns`　绕竖轴旋转的四分之一圈数，取 0 至 3。
- `List<Part> parts`　非空，数量受单次施工上限约束。禁止库存、温度和进度字段。

**主要方法**

- `public BuildRequest { /* 校验并复制组件 */ }`　紧凑构造器校验编号和旋转，复制每个部件。
- `public void validate(int maxParts, int maxOffset)`　检查部件数量、相对坐标、旋转溢出和重复位置。失败则不进入施工。

**辅助类型**

- `record Part(int dx, int dy, int dz, String blockId, Map<String, String> config)`　配置仅允许朝向、接口模式等白名单属性，键值长度在解码时限制。

**直接依赖**　无

**被依赖者**　[Veilmatics](#veilmatics) · [BuildController](#buildcontroller) · [BuildHandler](#buildhandler) · [WorldAdapter](#worldadapter)

### BuildReply

`record`　`network.BuildReply`

按请求编号返回施工结果、失败位置及原因。客户端据此更新预览。

**调用约束**　只反馈施工请求的处理结果。成功仅在放置与扣料均完成后返回，失败不允许客户端自行补放。

**字段（记录组件）**

- `long requestId`　回显请求编号。
- `Result result`　稳定的原因代码，由客户端本地化。
- `OptionalLong blockedPos`　仅在失败且允许披露位置时提供。

**主要方法**

- `public boolean success()`　仅 OK 返回 true。
- `public static BuildReply rejected(long id, Result reason, OptionalLong pos)`　拒绝用 OK 构造失败回执。

**辅助类型**

- `enum Result { OK, INVALID, DENIED, UNLOADED, OCCUPIED, MISSING_ITEMS, STALE }`　分别表示成功、参数错误、无权限、区块不可用、位置占用、缺料和过期请求。

**直接依赖**　无

**被依赖者**　[Veilmatics](#veilmatics) · [ClientEntry](#cliententry) · [BuildController](#buildcontroller) · [BuildHandler](#buildhandler)

### MachineView

`record`　`network.MachineView`

只携带可显示字段及其修订号。首次观察给全量，增量缺失时重新获取全量。不能用于恢复库存。

**调用约束**　同一观察会话内 revision 单调递增。增量只有在位置、会话和基线都一致时可合并。完整包覆盖旧显示值，禁止把视图当作存档恢复。

**字段（记录组件）**

- `long pos`　当前世界内的方块位置。
- `long epoch`　服务端为本次观察或设备替换分配的递增会话号。
- `long baseRevision`　完整视图为 -1，增量为所依赖的上一次显示版本。
- `long revision`　这次显示对应的已提交状态版本。
- `Map<Field, Long> fields`　只读数值表。增量缺键表示保持不变，清零必须显式发送 0。

**主要方法**

- `public boolean isFull()`　检查 baseRevision 是否为 -1。
- `public boolean appliesTo(MachineView base)`　只接受具有匹配基线且目标版本较新的增量。
- `public MachineView merge(MachineView delta)`　以当前完整视图合并合法增量，返回新完整视图。非法调用拒绝合并。

**辅助类型**

- `enum Field { PROGRESS, DURATION, TEMPERATURE, HAS_TEMPERATURE, STOP_REASON, OUTPUT_COUNT }`　显示字段白名单。单独标记温度是否存在，避免与零度混淆。

**直接依赖**　无

**被依赖者**　[Veilmatics](#veilmatics) · [ClientEntry](#cliententry) · [MachineRenderer](#machinerenderer) · [ViewPublisher](#viewpublisher)

## 4. server

### BuildHandler

`final class`　`server.BuildHandler`

在服务端线程绑定真实玩家，复核距离、权限、区块、占位及建材。通过世界适配器施工并使邻接缓存失效。

**调用约束**　每条玩家连接一个处理器，按接收顺序在服务端线程执行。会话内只允许一个在途编号。相同编号且内容相同返回原回执，过期编号或同号异文拒绝执行。

**字段**

- `private final UUID playerId`　由连接绑定。玩家换维度或断开时撤销旧世界的授权。
- `private WorldAdapter world`　当前世界适配器，处理前确认玩家仍处于目标维度。
- `private Optional<BuildRequest> lastRequest`　用于核对最近一次请求的编号与完整内容。
- `private Optional<BuildReply> lastReply`　与最近请求一起更新，成功和失败均可重放回执。
- `private long highestId`　记录当前连接已消费的最大请求号。切换维度时清除旧回执但保留编号。

**主要方法**

- `public BuildReply handle(BuildRequest request)`　检查编号及请求格式，校验玩家、距离和权限。调用 world.place 后缓存回执。
- `private BuildReply toReply(long id, WorldAdapter.Placement result)`　将世界侧结果映射为协议原因码，隐藏无权查看的坐标。
- `public void close()`　断开连接后清除缓存并停用处理器。
- `public void changeWorld(WorldAdapter next)`　世界切换时废弃旧维度未处理的操作，保留请求编号高水位，禁止旧回执在新世界触发放置。

**直接依赖**　[BuildRequest](#buildrequest) · [BuildReply](#buildreply) · [WorldAdapter](#worldadapter)

**被依赖者**　[Veilmatics](#veilmatics)

### WorkshopTick

`final class`　`server.WorkshopTick`

每个有效游戏刻读取一次本地作坊输入，调用规则，提交成功才发布变更。失败的计划不跨刻复用。

**调用约束**　每个运行维度一个实例。每个游戏刻按稳定顺序处理互不重叠的作坊。一个设备每刻最多参与一次状态推进。禁止跨刻重用计划。

**字段**

- `private final WorldAdapter world`　读取当前维度、复核和提交的边界。
- `private final WorkshopRules rules`　纯 Java 计算入口。
- `private final ViewPublisher views`　只发布已提交状态。
- `private long lastGameTime`　上次处理的游戏刻，拒绝同刻重复回调。按世界实例初始化。

**主要方法**

- `public void tick(long gameTime)`　从 world.activeWorkshops() 枚举作坊，跳过未就绪输入。对每个快照调用 step，最后处理到期的完整视图。 用 world::readCommitted 作为只读查询。
- `private WorldAdapter.Commit step(TickInput input)`　先执行 rules.plan(input)，再将 StepPlan 交给 world.tryCommit。仅在结果为 APPLIED 时将 changed 交给 views.publish，冲突留待下刻重新采样。

**直接依赖**　[WorldAdapter](#worldadapter) · [WorkshopRules](#workshoprules) · [TickInput](#tickinput) · [StepPlan](#stepplan) · [ViewPublisher](#viewpublisher)

**被依赖者**　[Veilmatics](#veilmatics)

### WorldAdapter

`interface`　`server.WorldAdapter`

服务端世界的读写边界。读取已加载的方块、配方和外部箱子，复核来源、出口与状态版本，统一交接物料。结构变化时重做炉膛校验。

**调用约束**　本接口隔离游戏世界。生产环境实现在服务端线程工作，测试可换成内存替身。所有写操作先复核，无法保证联合交接的外部库存暂不接入。

**字段**

无实例字段。

**主要方法**

- `Placement place(UUID playerId, BuildRequest request)`　同一操作内重新校验玩家、范围、占位和材料。完整成功才扣料放置并使邻接缓存失效，否则不留下部分施工。
- `List<Long> activeWorkshops()`　返回本刻加载中的作坊编号，保证确定顺序且不重复调度共享设备。
- `Optional<TickInput> capture(long workshopId, long gameTime)`　采样已加载机器、接口、外部槽位和配方。遇到不可用区块不强制加载，无法建立一致快照时返回空。
- `Commit tryCommit(StepPlan plan)`　复核游戏刻、结构、配方、设备实例号、状态版本及所有读写槽位。冲突时整笔放弃。通过后一次应用交接和状态替换，返回实际变化集合。
- `Optional<MachineState> readCommitted(long pos)`　观察开始或需要完整视图时读取已提交状态。设备不可见或已卸载时为空。

**辅助类型**

- `record Placement(Status status, OptionalLong blockedPos)`　内部施工结果。Status 取 PLACED、INVALID、DENIED、UNLOADED、OCCUPIED 或 MISSING_ITEMS。
- `record Commit(Outcome outcome, Map<Long, MachineState> changed)`　Outcome 取 APPLIED、NO_CHANGE、CONFLICT 或 UNLOADED。只有 APPLIED 能携带变更。
- `final class Live implements WorldAdapter`　建议的加载器实现。私有成员包括 Map&lt;Long, MachineBlockEntity&gt; loaded、Map&lt;Long, FurnaceShape.Result&gt; shapes、Map&lt;String, ProcessSpec&gt; recipes。区块卸载即移除相应引用。

**直接依赖**　[BuildRequest](#buildrequest) · [MachineBlockEntity](#machineblockentity) · [ProcessSpec](#processspec) · [MachineState](#machinestate) · [FurnaceShape](#furnaceshape) · [TickInput](#tickinput) · [StepPlan](#stepplan)

**被依赖者**　[BuildHandler](#buildhandler) · [WorkshopTick](#workshoptick)

### MachineBlockEntity

`class`　`server.MachineBlockEntity`

承载本机已提交的库存、在制品、待出成品与版本。只在服务器更换权威状态，区块读写时委托编解码器。

**调用约束**　按位置保存唯一的已提交状态。服务端生产写入由适配器完成，区块读写由生命周期回调触发。读档失败时停机并保留原始数据。

**字段**

- `private final long pos`　当前世界中的设备位置。
- `private final StateCodec codec`　本机存档编解码器。
- `private MachineState committed`　已提交状态的不可变引用。
- `private Optional<byte[]> unreadable`　无法识别或损坏的存档副本。存在时禁止生产，禁止用空状态覆盖原始数据。
- `private final long instanceId`　本次装载的运行期标识，不写存档。

**主要方法**

- `public MachineState snapshot()`　返回已提交的不可变状态。隔离中的设备不能进入生产快照。
- `boolean matches(long expectedRevision)`　包内检查版本及读档状态。所有受影响设备预检通过后才开始应用。
- `void replace(MachineState next)`　包内提交阶段替换状态并标记需保存。写入阶段不触发外部回调。
- `public byte[] save()`　用 codec 编码 committed，隔离时返回原始副本。
- `public void load(byte[] data)`　解码并校验成功后再安装状态，失败则隔离。重建连接前不启动机器。

**直接依赖**　[MachineState](#machinestate) · [StateCodec](#statecodec)

**被依赖者**　[ContentRegistry](#contentregistry) · [WorldAdapter](#worldadapter)

### ViewPublisher

`final class`　`server.ViewPublisher`

提取已提交状态的可见部分，按观察者发送全量或增量。温度与进度来自服务端。

**调用约束**　按观察者和位置隔离同步基线。开始观察、重建设备和周期性校正时发送全量，平时只发送可见变化。订阅结束就释放相关缓存。

**字段**

- `private final Sink sink`　仅向有观察权限的连接发出只读视图。
- `private final Map<Watch, MachineView> lastSent`　该会话最后发出的完整基线，增量发出后也缓存合并后的完整视图。
- `private long nextEpoch`　本服务实例内单调分配的观察会话号。
- `private final int fullIntervalTicks`　全量校正周期，正整数，数值待压测。

**主要方法**

- `public void start(UUID viewer, long pos, MachineState state)`　确认订阅有效，分配 epoch 并发完整视图。
- `public void publish(Map<Long, MachineState> changed)`　逐个更新已订阅位置。可见值未变化时不发送，也不前移客户端基线。
- `private MachineView project(long pos, long epoch, MachineState state)`　只投影显示白名单，库存内部结构不会发往客户端。
- `public void refresh(long gameTime, LongFunction<Optional<MachineState>> readCommitted)`　到期时以 world::readCommitted 获取完整状态，恢复漏收增量的观察者。已卸载时停止同步。
- `public void stop(UUID viewer, long pos)`　删除观察基线。连接关闭时释放该玩家全部订阅。

**辅助类型**

- `record Watch(UUID viewer, long pos)`　发布器按世界隔离，该键在所属维度内唯一。
- `interface Sink { void send(UUID viewer, MachineView view); }`　出站边界。传输失败后废弃增量基线，下次发送全量。

**直接依赖**　[MachineState](#machinestate) · [MachineView](#machineview)

**被依赖者**　[WorkshopTick](#workshoptick)

## 5. simulation

### WorkshopRules

`final class`　`simulation.WorkshopRules`

为一次局部计算创建计划构造器，协调交接、供热、动力、冲压和可选引热。各规则共享本次预留记录，最后冻结为一个计划。

**调用约束**　仅由输入决定结果。原型顺序为引热、交接、加热与冲压。引热只更新热状态，不改变物料归属。交接只允许刻初批次移动一次，抵达物料和新成品下刻才可加工。

**字段**

- `private final TransferRule transfer`　解析并预留允许的交接。
- `private final ShaftRule shafts`　对各用能设备一次性分配轴功率。
- `private final HeatingRule heating`　计算温升与燃料。
- `private final PressRule press`　处理在制坯料和待出铁板。
- `private final Optional<GlyphRule> glyph`　未启用或没有有效配对时不参与结算。

**主要方法**

- `public StepPlan plan(TickInput input)`　创建一次性 StepPlan.Builder，先分配功率，再按稳定顺序调用规则，最后 build。没有变化也返回可识别的空计划。
- `private void planMachines(TickInput input, Map<Long, Long> power, StepPlan.Builder draft)`　逐台分派炉体与冲压工作。未获分配的设备功率按零处理。

**直接依赖**　[TickInput](#tickinput) · [StepPlan](#stepplan) · [TransferRule](#transferrule) · [ShaftRule](#shaftrule) · [HeatingRule](#heatingrule) · [PressRule](#pressrule) · [GlyphRule](#glyphrule)

**被依赖者**　[WorkshopTick](#workshoptick)

### TransferRule

`final class`　`simulation.transport.TransferRule`

按稳定顺序为滑道、带段和机器预留来源数量及目标容量。下游满或暂停时保留原处物料。

**调用约束**　无状态。只对刻初已经存在的物料发起转移。待出成品先于普通进料，下游无空间时不从来源扣料。

**字段**

无实例字段。

**主要方法**

- `public void reserve(TickInput input, StepPlan.Builder draft)`　枚举可用连接，按优先级和位置排序，处理可转移数量。
- `private boolean tryMove(TickInput input, TickInput.Link link, StepPlan.Builder draft)`　同时预留源与目标。两端任一不可用、容量不足或来源已被预留时返回 false。

**直接依赖**　[TickInput](#tickinput) · [StepPlan](#stepplan)

**被依赖者**　[WorkshopRules](#workshoprules)

### ShaftRule

`final class`　`simulation.mechanical.ShaftRule`

按有效连接和可用机械功率计算本刻分配。轴断开时相应输出为零。由调度规则把此值传给冲压规则。

**调用约束**　无状态。只使用当前连接与供给，每个轴网分配总量不得超过可用功率。断开的设备分配零。

**字段**

无实例字段。

**主要方法**

- `public Map<Long, Long> availablePower(TickInput input)`　按轴网汇总供应和需求，返回不可变的设备位置到分配功率映射。
- `private long allocate(long requested, long remaining)`　在非负需求和剩余预算中取较小值，同一预算只能消费一次。

**直接依赖**　[TickInput](#tickinput)

**被依赖者**　[WorkshopRules](#workshoprules)

### FurnaceShape

`final class`　`simulation.thermal.FurnaceShape`

接收普通结构采样值，区分炉膛完整、墙体缺口和区块暂不可见。返回形状及容量，由服务端缓存。

**调用约束**　无状态。只读由服务端采集的结构单元。全部必要位置可见后才能判定为缺口。炉墙、接口或区块可见性变化时重新检查。

**字段**

无实例字段。

**主要方法**

- `public Result check(List<Cell> cells)`　检查矩形炉膛、外壳闭合、内部连通与进出料口。返回有效容积或异常位置。
- `private int countInterior(List<Cell> cells)`　仅对完整结构统计可用炉膛格数，不把外壳计入并行容量。

**辅助类型**

- `record Cell(long pos, Kind kind)`　Kind 取 WALL、INLET、OUTLET、CONTROLLER、AIR、OTHER 或 UNKNOWN，UNKNOWN 表示尚不可见。
- `enum Status { VALID, BROKEN, INCOMPLETE }`　分别为可运行、缺口或结构冲突、采样不完整。
- `record Result(Status status, int capacity, OptionalLong problemPos)`　非 VALID 时可用容量为零。服务端按结构版本缓存。

**直接依赖**　无

**被依赖者**　[WorldAdapter](#worldadapter)

### HeatingRule

`final class`　`simulation.thermal.HeatingRule`

根据炉体容量、有效供热、燃料和配方计算每批温升，同时写入计划中的燃料消耗。

**调用约束**　无状态。升温受燃料、有效炉膛与配方限制。将批次温升和实际燃料消耗绑定提交，热源不足时只采用实际可供热量。

**字段**

无实例字段。

**主要方法**

- `public void heat(long pos, TickInput input, StepPlan.Builder draft)`　对炉内处于有效格、未被其他规则预留的批次分配本刻供热。结构不可用则保留在制品。
- `private long energyFor(Batch batch, ProcessSpec recipe, long remainingHeat)`　取目标温度所缺热量、单批吸热上限和剩余热量中的最小非负值。
- `private Batch heated(Batch batch, long energy)`　返回新热状态。溢出或缺少热状态时拒绝生成非法结果。

**直接依赖**　[TickInput](#tickinput) · [StepPlan](#stepplan) · [ProcessSpec](#processspec) · [Batch](#batch)

**被依赖者**　[WorkshopRules](#workshoprules)

### PressRule

`final class`　`simulation.press.PressRule`

依据热坯温度、已分配功率和输出位推进冲压。断轴保留进度，有待出成品时不再加工同一件坯料。

**调用约束**　无状态。待出成品只能交接，不能再次冲压。断轴或缺温时保留坯料与已完成进度。刚完成的板进入本机待出位，下刻起才能向外转移。

**字段**

无实例字段。

**主要方法**

- `public void advance(long pos, TickInput input, long power, StepPlan.Builder draft)`　先检查待出位、在制品与配方，再按本刻功率推进。完成时在同一状态替换中清除在制品、生成板并归零进度。
- `private boolean canAdvance(Batch work, ProcessSpec recipe, long power)`　匹配物料、温度和最低功率。正式热压拒绝未记录温度的坯料。
- `private Batch finish(Batch work, ProcessSpec recipe)`　按已匹配的配方生成一个带剩余热量的成品值，不直接写箱子。

**直接依赖**　[TickInput](#tickinput) · [StepPlan](#stepplan) · [ProcessSpec](#processspec) · [Batch](#batch)

**被依赖者**　[WorkshopRules](#workshoprules)

### GlyphRule

`final class`　`simulation.glyph.GlyphRule`

可选的引热工艺。把热端降温、冷端升温、晶体扣能写进同一计划，任一端不可用时均不扣费。

**调用约束**　无状态。只有热、冷两端物料有效、温差足够且晶体足额时才换热。热端减少、冷端增加与魔力消耗必须一起成立，同一批次每刻最多参与一次。

**字段**

无实例字段。

**主要方法**

- `public void exchange(TickInput input, StepPlan.Builder draft)`　按配对编号检查两端与晶体，成功后联合预留双方的热变化及扣能。物流可将已换热的原批次送往下游。不可用或冲突时不扣费，也不阻塞普通物流。
- `private long transferableHeat(Batch hot, Batch cold, long limit)`　按正温差、热容量和本刻上限计算可转移热量，向下取整，避免两端温度倒置。
- `private long manaCost(long transferredHeat, long manaPerUse)`　未成功传热时返回零。成功时使用已生效的配对参数。

**直接依赖**　[TickInput](#tickinput) · [StepPlan](#stepplan) · [Batch](#batch)

**被依赖者**　[WorkshopRules](#workshoprules)

### TickInput

`record`　`simulation.model.TickInput`

当前局部作坊的只读输入，包括状态快照、邻接、可用动力、结构结果和生效配方。禁止持有世界与库存的可变引用。

**调用约束**　每个快照只用于一个维度、一个作坊和一个有效游戏刻。集合深复制，包含确定性遍历顺序。仅含普通数据，不能持有世界对象、区块引用或可变库存。

**字段（记录组件）**

- `long workshopId`　同一维度内的局部作坊标识。
- `long gameTime`　当前游戏刻，其他游戏刻不能复用本次输入。
- `long topologyRevision`　连接、接口、结构或区块可见性变化时更新。
- `long recipeRevision`　生效配方集合的版本，用于提交前检查。
- `Map<Long, MachineState> states`　已加载机器位置到已提交状态的不可变映射。
- `List<Link> links`　物料和轴网连接。无效边不可转移。
- `Map<Long, Long> supply`　按动力源记录的非负供给。
- `Map<Long, Integer> furnaceCapacity`　各炉可用容积。未完成校验与已知缺口通过停机原因区分。
- `Map<Long, ProcessSpec> recipes`　当前每台设备选中的配方参数。
- `List<ExternalSlot> externalSlots`　原版箱子等外部端点的不可变槽位读数。
- `Map<Long, Long> instances`　本次实际加载的设备实例编号，随装载或替换更新。

**主要方法**

- `public Optional<MachineState> stateAt(long pos)`　只查询本次快照。缺失不代表空气，不能据此创建新设备。
- `public boolean canTransfer(Link link)`　校验连接存在、两端可用和方向一致。实际容量及竞争由预留表检查。
- `public List<Long> orderedPositions()`　按稳定位置顺序列出已加载设备，避免散列表迭代顺序改变结果。

**辅助类型**

- `record Link(long from, int outSlot, long to, int inSlot, Kind kind, boolean available)`　连接种类 Kind 至少区分物料和机械传动。
- `record ExternalSlot(long pos, int slot, String fingerprint, int count, int free)`　指纹覆盖物品及其组件，提交前再次比较物品、数量和真实可插入空间。

**直接依赖**　[MachineState](#machinestate) · [ProcessSpec](#processspec)

**被依赖者**　[WorkshopTick](#workshoptick) · [WorldAdapter](#worldadapter) · [WorkshopRules](#workshoprules) · [TransferRule](#transferrule) · [ShaftRule](#shaftrule) · [HeatingRule](#heatingrule) · [PressRule](#pressrule) · [GlyphRule](#glyphrule)

### StepPlan

`record`　`simulation.model.StepPlan`

记录预期版本、来源和出口条件、物料交接及下一状态。构造器只在本次计算内可变，最终计划不可变，不入存档。

**调用约束**　一次快照最多提交一次。构造阶段使用局部可变 Builder，冻结后不能再预留或改写。外部交接清单和机器下一状态各自只应用一次。

**字段（记录组件）**

- `long workshopId`　复核作坊归属。
- `long gameTime`　跨刻作废。
- `long topologyRevision`　拓扑改变则放弃计划。
- `long recipeRevision`　数据包重载后旧计划失效。
- `Map<Long, Long> expectedRevisions`　包括只读依赖机器在内的预期版本。
- `List<SlotCheck> slotChecks`　本次涉及的外部槽位先决条件。
- `List<Move> transfers`　交接记录。机器侧变化已含在 nextStates 中，适配器只据此写外部端点。
- `Map<Long, MachineState> nextStates`　只包含发生变化的机器，每台每刻最多一份，修订号只增一次。
- `Map<Long, Long> expectedInstances`　本次读到的设备实例编号。拆除后原位新建即使 revision 相同也不能复用旧计划。

**主要方法**

- `public boolean isEmpty()`　没有外部交接且没有状态变化时为 true。
- `public boolean isCurrent(long tick, long topology, long recipes)`　快速检查时效。仍须在世界中复核机器版本和槽位。
- `public static Builder begin(long workshopId, long tick, long topology, long recipes, Map<Long, MachineState> states, Map<Long, Long> instances, List<SlotCheck> checks)`　以快照值创建临时构造器，建立本刻的读取条件与可用余额。

**辅助类型**

- `record SlotCheck(long pos, int slot, String fingerprint, int count, int free)`　外部槽位预期内容。由调度规则从输入值投影，模型不反向依赖 TickInput。
- `record Move(long from, int source, long to, int target, int count)`　数量必须为正，物料身份来自经验证的来源。
- `public static final class Builder`　持有来源余额、出口预留、已处理批次与暂存下一状态，仅归本次 plan 调用所有。
- `public boolean tryMove(Move move)`　Builder 的方法。同时预留源数量和目标容量，移动已引热的输入时保留其新热状态。不能消费本刻新产物。拒绝时不改变任何余额。
- `public boolean tryUpdate(Map<Long, MachineState> replacements)`　Builder 的方法。按暂存状态合并一组相关变更，检测批次冲突和资源透支。引热两端及魔力必须全成功。
- `public MachineState current(long pos)`　Builder 的方法。读取叠加已有预留后的暂存值。规则只对刻初仍可用的输入动作。
- `public StepPlan build()`　Builder 的方法。检查非负余额、有效容量及版本，深复制并封存。再次调用拒绝。

**直接依赖**　[MachineState](#machinestate)

**被依赖者**　[WorkshopTick](#workshoptick) · [WorldAdapter](#worldadapter) · [WorkshopRules](#workshoprules) · [TransferRule](#transferrule) · [HeatingRule](#heatingrule) · [PressRule](#pressrule) · [GlyphRule](#glyphrule)

### ProcessSpec

`record`　`simulation.model.ProcessSpec`

从已解析数据包配方提取物料、温度、功率和时长条件。以数值和标识传入，不持有游戏配方对象。

**调用约束**　只保留经过验证的配方值。时间和计量上限在加载时校验。临时冷压测试用无温度门槛的独立配方，不修改正式热压规则。

**字段（记录组件）**

- `String id`　稳定的命名空间配方标识。
- `String inputId`　所需物料标识。
- `String outputId`　输出物料标识。
- `OptionalInt minTemperature`　最低冲压温度。缺省表示本配方不检查温度。
- `int targetTemperature`　加热目标，使用与热状态一致的内部温标。
- `long heatLimit`　单批每刻最大吸热量，非负。
- `long requiredPower`　推进所需的最低机械功率，非负。
- `int durationTicks`　完成一次加工所需的有效运行刻，至少 1。
- `String fingerprint`　由生效工艺参数生成的稳定摘要，防止重载后用不同配方接续旧进度。

**主要方法**

- `public ProcessSpec { /* 校验配方参数 */ }`　拒绝空 ID、负上限、溢出和零时长。按工艺种类校验相应字段。
- `public boolean accepts(String itemId, OptionalInt temperature)`　物料匹配且达到温度条件才接受。需要温度却无记录时返回 false。
- `public boolean hasPower(long power)`　比较实际分配功率和本工艺最低功率。

**直接依赖**　无

**被依赖者**　[WorldAdapter](#worldadapter) · [HeatingRule](#heatingrule) · [PressRule](#pressrule) · [TickInput](#tickinput)

### MachineState

`record`　`simulation.model.MachineState`

单机不可变状态值，包含库存、在制品、待出成品、进度、燃料、符文配置和修订号。新值通过服务端复核后才生效。

**调用约束**　唯一的权威副本由所属方块实体持有。每次已提交的变化只增加一次 revision。库存、在制品、待出成品和带上物料互斥计数。

**字段（记录组件）**

- `long revision`　非负状态版本，用于提交复核和视图同步。
- `Map<Integer, Batch> inventory`　本机已占用的槽位。空槽没有条目。
- `List<Transit> transit`　在途批次、带段内位置与顺序，卸载后原样恢复。
- `Map<Integer, Work> work`　按工位保存的在制品与有效进度。冲压机只有一个工位，炉膛可有多个。
- `Optional<Batch> pending`　已完成、尚未交接的成品。冲压机只设一个待出位，已满时不得重复加工。
- `long fuelRemaining`　本机未消耗的燃料能量，非负。
- `long manaRemaining`　已接入的可用晶体余量，非负。
- `Optional<GlyphLink> glyph`　符文实际配对和方向，蓝图不复制外部绑定。
- `Map<String, String> settings`　白名单配置，包含接口方向等本机选项。
- `StopReason stopReason`　等待输入、动力不足、缺温、出口满、结构异常等原因，重载后重新判断。

**主要方法**

- `public static MachineState empty()`　仅供新建机器使用。读档失败不能降级成空机器。
- `public MachineState withRevision(long next)`　提交计划冻结时推进版本。相同状态不产生无意义的版本变化。
- `public boolean canStart(int station)`　指定工位无在制品且待出位可用时才允许开始。供料、动力和配方另行校验。
- `public void validate()`　校验槽位、进度、能量范围与工作状态一致性，非法组合拒绝入库。

**辅助类型**

- `record Work(Batch input, String recipeId, String recipeFingerprint, int elapsedTicks, int durationTicks)`　加工中保留所选配方摘要。重载后配方不匹配时暂停，允许取回原坯。
- `record Transit(Batch batch, int offset, int lane)`　带内偏移为定点值，存档顺序由 transit 列表确定。
- `record GlyphLink(long pairId, long hotPos, long coldPos, long limit, long manaPerUse)`　同一维度内的配对标识、方向、单次上限和魔力消耗。
- `enum StopReason { RUNNING, NO_INPUT, NO_POWER, COLD, OUTPUT_FULL, BROKEN, UNLOADED, RECIPE_CHANGED }`　存档与网络使用稳定显式代码，不能依赖枚举声明顺序。

**直接依赖**　[Batch](#batch)

**被依赖者**　[WorldAdapter](#worldadapter) · [MachineBlockEntity](#machineblockentity) · [ViewPublisher](#viewpublisher) · [TickInput](#tickinput) · [StepPlan](#stepplan) · [StateCodec](#statecodec)

### Batch

`record`　`simulation.model.Batch`

物料批次。仅参与热工艺的物料记录温度，合堆时保留各批热状态，普通容器不触发换热。

**调用约束**　物料批次不可变，空槽由容器表示。普通物品没有热状态。只合并物料身份与单位热状态均相容的批次，不能靠合堆改变温度。

**字段（记录组件）**

- `String itemId`　原型使用的完整物料标识。未支持的带特殊组件物品不能进入裸 ID 工艺。
- `int count`　严格为正的件数。
- `Optional<Thermal> thermal`　参与热工艺时才存在，描述整批能量及热容量。

**主要方法**

- `public OptionalInt temperature()`　没有热状态时返回空，有状态时以整批能量除以热容量得到内部温度读数。
- `public Batch withEnergy(long energy)`　仅对已有热状态的批次返回新值，不得出现负值或算术溢出。
- `public Split split(int amount)`　仅允许 0 &lt; amount &lt; count。按件数分摊总能量，除法余数留给原批，拆分前后能量之和不变。
- `public boolean canMerge(Batch other)`　校验身份和单位热状态，合并容量及能量不得溢出。

**辅助类型**

- `record Thermal(long energy, long capacity)`　固定整数刻度。能量非负，热容量为正。原型同种材料单位热容量相同。
- `record Split(Batch taken, Batch remaining)`　两份批次件数、能量和热容量之和分别等于拆分前的值。

**直接依赖**　无

**被依赖者**　[HeatingRule](#heatingrule) · [PressRule](#pressrule) · [GlyphRule](#glyphrule) · [MachineState](#machinestate) · [StateCodec](#statecodec)

## 6. storage

### StateCodec

`final class`　`storage.StateCodec`

把已提交的机器状态及批次编码为带版本的存档，读入时校验字段。连接索引、画面缓存与临时计划均不保存。

**调用约束**　仅编码已提交的值。先限制输入长度和集合数量，再读取内容并验证业务范围。未知的较新版本、截断或损坏一律拒绝，调用方保留原数据。

**字段**

- `private static final int CURRENT_VERSION = 1`　建议的首个格式版本，独立于 Mod 版本。
- `private final int maxBytes`　单台机器允许的最大存档大小，按原型规模确定。
- `private final int maxEntries`　对库存、在途队列和配置数量施加的读取上限。

**主要方法**

- `public byte[] encode(MachineState state)`　验证并写入版本、机器状态和完整批次。跳过视图缓存、连接索引及临时计划。
- `public MachineState decode(byte[] data) throws InvalidSave`　按版本解码并校验。完整成功后才返回可安装状态。
- `private void writeBatch(DataOutput out, Batch batch) throws IOException`　保存标识、件数及热状态存在位，存在时保存能量和热容量。
- `private Batch readBatch(DataInput in) throws IOException, InvalidSave`　验证计数和热状态，再构造不可变批次。输入损坏时不吞掉异常。

**辅助类型**

- `static final class InvalidSave extends Exception`　带失败路径和版本信息，区分不支持的格式、越界字段与损坏数据。

**直接依赖**　[MachineState](#machinestate) · [Batch](#batch)

**被依赖者**　[MachineBlockEntity](#machineblockentity)
