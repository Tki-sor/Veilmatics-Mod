# Veilmatics 美术约定

新增、修改或评审 Minecraft 物品图标、方块贴图、模型 UV 和动画时，使用 [JasonQ1123/mc-pixel-art-skills](https://github.com/JasonQ1123/mc-pixel-art-skills)。先读仓库根目录的 `SKILL.md`，再按资源类型选取相关参考。若本机未安装，可在工程外检出该仓库。本项目首次采用的版本为 [50a9152](https://github.com/JasonQ1123/mc-pixel-art-skills/tree/50a91521315349c14b016d2403475e9d951c0bd4)。

## 作坊设备

- 先看对应模型的 UV、方块状态和物品模型。现有作坊设备使用 16×16 原创像素面，保留铜件、深色机壳、青绿色设备标记与琥珀色物流箭头。
- 26.4 的单个立体模型使用同一张纹理图集。铁板物品和压机共用 `textures/block/iron_plate.png`，修改时一并检查背包物品和放进世界的机器。
- 俯视下检查出料方向和选中轮廓。连续放置直段和弯道，检查接口接缝，再分别查看空载和有货状态。核对快捷栏小图能否区分机器。
- 运行 `python3 tools/check_resources.py` 检查资源引用，更新影响外观的实拍。原版客户端、外部参考图与临时画稿留在工程外。
