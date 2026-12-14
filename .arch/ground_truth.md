<!-- arch-grower：本文件由 .arch/records.json 生成，请勿手改；用 arch verify / open / rescope / legacy 等命令维护 -->
# 已验证现实事实与硬约束 (Ground Truth)

## 作用域 · global

- [GT-01] 第一件交付物是 Minecraft 核心模组 Veilmatics，Mod ID 为 veilmatics。 -> 架构约束：基础产线由模组实现，编程可选，整合包负责引导与平衡。
  - 来源：docs/Veilmatics-Mod.md#1 · 日期：2026-12-14
- [GT-02] 暂缓离线模拟。 -> 架构约束：区块停止运行时暂停，恢复时不补产、不丢料。
  - 来源：魔导工业整合包规划.md#6 · 日期：2026-12-14
- [GT-03] 机器库存、温度和进度由服务端持有，客户端发送操作意图。 -> 架构约束：服务端校验并提交变更，客户端只渲染结果，专用服务器不加载客户端渲染类。
  - 来源：docs/Veilmatics-Mod.md#7 · 日期：2026-12-14
