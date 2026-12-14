# 斜俯视作坊试玩指南

Veilmatics 0.1.0-alpha.1 · Minecraft Java 版 26.4 · NeoForge 26.4.0.31-beta · Java 25

把模组 JAR 放进测试实例的 `mods` 目录，开一个平坦的创造世界。建议先试镜头，再搭一条水力冷压线。当前使用固定俯角的透视相机，世界、碰撞和重力都保持三维。

<a id="controls"></a>

## 视角和操作

| 操作 | 跟随 | 规划 |
| --- | --- | --- |
| `B` | 锁定角色脚下所在的 Y 层，转入规划 | 回到角色身边，保留朝向与缩放 |
| `W A S D` | 按屏幕方向移动角色 | 平移镜头，角色不跟着走 |
| `Z` / `X` | 左转 / 右转 90° | 左转 / 右转 90° |
| 滚轮 | 拉近 / 拉远 | 拉近 / 拉远 |
| Shift + 滚轮 | — | 升降施工层 |
| Ctrl + 滚轮 | 切换快捷栏 | 切换快捷栏 |
| `V` | 切回原版视角 | 退出规划并切回原版视角 |

按 `V` 可以再开启作坊视角。可在「选项 → 控制 → 按键绑定 → 作坊视角」修改四个按键。原版创造模式用 `X` 加数字载入快捷栏，常用这个组合时建议把右转改到空闲键。

进入世界或切换模式后，左上角会显示 8 秒按键提示，随后保留模式、高度、朝向和目标信息。准星跟随鼠标。俯角固定为 55°，镜头距离可在 6 至 32 格之间调节。

规划时，射线先找当前层的方块轮廓。若这格是空气，则尝试命中下面的支撑面。角色够不到、视线被墙挡住时，镜头移近目标也无法隔墙或远程施工。

**规划模式的操作边界**

- 瞄准同层设备的侧面可以横向接轴。瞄准顶面准备在上一层放置时，先升一层。手持方块点击箱顶也可能触发跨层提示，空手即可开箱。
- 当前层的空格可以借下方的方块作支撑，左键不会直接拆掉下层地板。水桶、睡莲、船等会按角色视线重新选点的物品，请先按 `V` 回到原版视角使用。
- 跨层检查针对主放置格。门等多格方块可能额外占据上层。检查这类结构时，可升高施工层或按 `V` 查看原版视角。

## 试一次两层施工

1. 在空地围出一间小屋，站在屋外留有视线的一侧。挑两块不同颜色的方块，分别标出地面和屋顶。
2. 按 `B`，观察左上角的施工层高度。按住 Shift 滚动，直到屋顶消失。切层需要重新生成部分区段的网格，可能短暂显示上一层。
3. 指向底层的方块顶面，再移到它的侧面。切换四个朝向，核对准星与坐标。向外平移镜头，确认距离过远时无法施工。
4. 按 `B` 回到角色，观察屋顶是否恢复。再按 `V` 检查原版转头、快捷栏和交互。

剖切仅改变客户端对地形、流体和方块实体的显示，不拆除楼板，不改光照计算。生物、掉落物、粒子以及独立绘制的自定义几何可能仍然可见。规划不会暂停世界。

### 测试世界实拍

**Y=4**　上方横梁和高柱被隐藏，金块放在准星指向的施工格。

![在施工层放置金块](screenshots/planning.png)

**Y=8**　拆掉金块后上移四层并平移镜头。横梁恢复显示，橙色准星表示当前格无法交互。

![上移四层后观察横梁](screenshots/upper-layer.png)

**回到跟随**　镜头返回角色身边，楼层限制解除。

![回到人物跟随视角](screenshots/follow.png)

<a id="press"></a>

## 用冲压线检查朝向

创造物品栏中搜索「虚境」。准备机械冲压机、传动轴、水车、两个木桶和 8 个普通铁锭。用木桶可以避免相邻箱子自动连接。

1. 用 `Z` 或 `X` 旋转到左上角显示朝南，再放置冲压机，机器正面会朝北。在北侧紧贴放输出桶，南侧放输入桶。
2. 站到能看见机器东侧的位置，点东侧面水平接一根传动轴。沿同一方向点轴端放水车。轴和轮都要沿东西方向，点地面会放成竖轴。支持一条直线上 1 至 8 根轴。
3. 在水车北侧或南侧做浅水槽，让流动水经过轮缘。直接贴水源方块不会提供动力。
4. 将 8 个普通铁锭放入南侧桶，查看北侧桶的产出。加工时断轴，检查进度是否暂停。恢复后堵住输出，确认机器会等待空位。清空出口，最终应得到 8 张铁板。

当前只实现上述冷压测试流程。热坯、输送带、蓝图和引热纹的设计见[完整玩法规格](Veilmatics-Mod.md)。

## 构建与自动检查

在仓库根目录使用 Java 25 和随附的 Gradle Wrapper。第一次构建需要下载开发依赖。Windows 用户把 `./gradlew` 换成 `gradlew.bat`。

| 命令 | 用途 |
| --- | --- |
| `./gradlew build` | 编译、运行单元测试，生成 `build/libs/Veilmatics-0.1.0-alpha.1.jar` |
| `./gradlew runClient` | 启动开发客户端 |
| `./gradlew runGameTestServer` | 在 `build/gametest` 下运行独立游戏测试，检查断轴、积压、复工和物料总量 |
| `python3 tools/check_resources.py` | 核对模型、方块状态、配方、掉落和中英文翻译 |

<a id="checks"></a>

## 本次验证范围

- 在 Minecraft 26.4 开发客户端的独立本地世界中，通过测试代码切换视角、平移、旋转和升降施工层。使用离屏渲染和内置资源，截图均来自该客户端。测试用的自动化代码、存档和游戏资源不随模组分发。
- 在创造模式下调用游戏交互接口，服务端确认 Y=3 的云杉木板不能从 Y=4 规划层被误拆。同一位置可以在 Y=4 放入金块，再拆掉金块，支撑面始终保留。
- 另一次测试直接触发游戏的鼠标和按键回调。移动鼠标并在同一游戏刻点击时，金块放到了新位置 `(2, 4, 0)`，原位置 `(-2, 4, 0)` 保持为空气。左键能拆除新金块。B、V、X、Z 分别验证切换模式、退出与恢复、转向及回转。
- 三组 Java 测试覆盖方向与模式切换、光标射线和斜视选块、冲压规则。GameTestServer 通过原版用例和水力冲压用例。资源检查覆盖 32 个双语键、40 个冲压机状态和 10 种掉落结果。
- 普通专用服务器联机、多人建造、存档重载、长时间帧率和实际键鼠手感仍需实测。

## 实现入口

| 关注点 | 入口 |
| --- | --- |
| 相机、按键和角色移动 | [CameraController](../src/main/java/io/github/tki_sor/veilmatics/client/CameraController.java) · [ClientEntry](../src/main/java/io/github/tki_sor/veilmatics/client/ClientEntry.java) · [方向测试](../src/test/java/io/github/tki_sor/veilmatics/client/CameraControllerTest.java) |
| 光标投影、施工层与距离 | [WorkshopPicking](../src/main/java/io/github/tki_sor/veilmatics/client/WorkshopPicking.java) · [WorkshopPickingTest](../src/test/java/io/github/tki_sor/veilmatics/client/WorkshopPickingTest.java) |
| 分层渲染和屏幕提示 | [WorkshopCutaway](../src/main/java/io/github/tki_sor/veilmatics/client/WorkshopCutaway.java) · [WorkshopHud](../src/main/java/io/github/tki_sor/veilmatics/client/WorkshopHud.java) |
| 客户端注入范围 | [Mixin 清单](../src/main/resources/veilmatics.mixins.json) |
| 水力与冲压 | [服务端交接](../src/main/java/io/github/tki_sor/veilmatics/server/MechanicalPressBlock.java) · [冲压规则](../src/main/java/io/github/tki_sor/veilmatics/simulation/press/PressRule.java) · [游戏内测试](../src/gametest/java/io/github/tki_sor/veilmatics/gametest/PressGameTests.java) |
