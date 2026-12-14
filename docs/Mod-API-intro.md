[架构说明](Mod-Architecture.md) · [手机看板](../.arch/dashboard.html#code-index)

本手册描述一个 Mod、六个包的目标接口。当前开发基线为 Minecraft 26.4、NeoForge 26.4.0.31-beta 和 Java 25。已接入的类及其验证范围见[原型说明](Prototype.md)，其余签名仍是设计草案。

- **读法**　按 Java 记法列出字段和主要签名，省略方法体、常规构造器与 record 自动访问器。record 的字段行表示组件。嵌套类型和辅助方法只隶属所在类型，不额外计入顶层依赖图。各集合和二进制数组跨边界时复制或冻结。
- **接入边界**　`WorldAdapter` 是服务端操作世界的接口。游戏侧实现和测试替身遵守同一复核条件。注册、客户端回调、请求发送和视图发送使用小范围的嵌套接口。无状态规则直接通过具体类调用。
- **数据单位**　`long pos` 表示当前维度内打包的方块位置。时间取有效游戏刻。功率、能量和温度用一致的整数刻度，具体比例由配方平衡决定。跨区块只使用已加载的一侧可确认的信息。
- **施工示例**　`BuildController.request` 发送冻结的选择。连接对应的 `BuildHandler.handle` 校验身份和请求号，调用 `WorldAdapter.place`，将结果转成 `BuildReply`。同一连接里同号同内容的重试只返回缓存回执。
- **生产示例**　`WorkshopTick.tick` 读取 `TickInput`。由 `WorkshopRules.plan` 分配功率和物料，`PressRule.advance` 更新本次草稿。只有 `WorldAdapter.tryCommit` 成功才替换状态并发布变化。旧版本、已拆换设备和不可用的出口不能触发重复交付。
- **恢复示例**　`MachineBlockEntity.save` 只写已提交状态。重载时由 `StateCodec.decode` 验证数据，机器重新检查邻接关系。若卸载前有待出成品，恢复后先交付，不再冲压。临时计划、观察缓存和运行期实例号均不恢复。
