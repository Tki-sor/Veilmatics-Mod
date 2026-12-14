<!-- arch-grower：本文件由 .arch/records.json 生成，请勿手改；用 arch verify / open / rescope / legacy 等命令维护 -->
# 已验证现实事实与硬约束 (Ground Truth)

## 作用域 · global

- [GT-01] 第一件交付物是 Minecraft 核心模组 Veilmatics，Mod ID 为 veilmatics。 -> 架构约束：基础产线由模组实现，编程可选，整合包负责引导与平衡。
  - 来源：docs/Veilmatics-Mod.md#1 · 日期：2026-12-14
- [GT-02] 暂缓离线模拟。 -> 架构约束：区块停止运行时暂停，恢复时不补产、不丢料。
  - 来源：魔导工业整合包规划.md#6 · 日期：2026-12-14
- [GT-03] 机器库存、温度和进度由服务端持有，客户端发送操作意图。 -> 架构约束：服务端校验并提交变更，客户端只渲染结果，专用服务器不加载客户端渲染类。
  - 来源：docs/Veilmatics-Mod.md#7 · 日期：2026-12-14
- [GT-04] 目标项目 Veilmatics 使用 Minecraft Java 版 26.4、NeoForge 与 Java 25，Mod ID 为 veilmatics。 -> 架构约束：按 26.4 专用接口接入。先完成可放置的机械设备和 M1 临时冷压，热加工在 M3 接替冷压。
  - 来源：docs/Veilmatics-Mod.md#8 · 日期：2026-12-15

## 作用域 · entry_input

- [GT-05] 当前开发先完成 2.5D 俯视建造，保留水力冲压作为操作测试场景。 -> 架构约束：跟随与规划共享朝向和缩放。施工层只影响客户端显示与选点，交互仍受角色距离和原版服务端校验约束。
  - 来源：docs/Prototype.md#controls · 日期：2026-12-15
- [GT-07] 离屏启动 26.4 客户端并进入本地世界，验证规划切层、镜头平移、旋转和恢复跟随。在 Y=4 放置再拆除金块，集成服务器确认 Y=3 支撑板保持不变。 -> 架构约束：单格施工按角色距离和视线判定。多格方块只校验主放置格，独立渲染的实体和粒子暂不随楼层剖切。
  - 来源：docs/Prototype.md#checks · 日期：2026-12-15

## 作用域 · feed, press, final_output

- [GT-06] GameTest 在 26.4 世界内验证水车与直轴驱动冷压，木桶进出料，断轴和出口堵塞均暂停，恢复后 8 锭产出 8 板。 -> 架构约束：本次验证只覆盖同层直连木桶和冷压，跨层输送、热坯和余热回收仍待实现。
  - 来源：src/gametest/java/io/github/tki_sor/veilmatics/gametest/PressGameTests.java · 日期：2026-12-15
