# 核对测试用的运行依赖

对应 [Minecraft 26.4 / NeoForge 26.4.0.31-beta](../gradle.properties) 和 [build.gradle 默认的十个 CurseMaven 坐标](../build.gradle)。`withC2me` 默认为关，另选的 C2ME 不在这份清单中。这里检查的是**送入测试的原始 JAR**；加载、进世界、运行工厂还要分别验证。十个 JAR 不等于加载器会列出十个独立模组。

## 比较方法

实际用于校验的十件依赖共 **37 193 552 字节**。逐个用项目编号和文件编号查询 CurseForge，确认返回的两项编号、文件名与字节数，再从 ForgeCDN 独立读取原件。十件均逐字节相等，两个来源分别计算的 SHA-256 也相同。八件另可在 Modrinth 查到相同 SHA-1 的文件，复核了它给出的 SHA-512 和文件大小。未查到的两件只计前一项。

下表为核验入口。最后一列的链接按 SHA-1 定位目标，比较时取同一文件的 `hashes.sha512`，不是只验 SHA-1。清单里的 SHA-256 是对文件实际计算的值，不是作者签名。

| 编号：项目 / 文件 | CurseForge 原始文件 | 字节 | Modrinth |
| --- | --- | ---: | --- |
| [360438 / 10145501](https://www.curseforge.com/api/v1/mods/360438/files/10145501) | [lithium-neoforge-0.27.0-mc26.4.jar](https://mediafilez.forgecdn.net/files/10145/501/lithium-neoforge-0.27.0-mc26.4.jar) | 911116 | [SHA-512](https://api.modrinth.com/v2/version_file/5231484ebd8b4944c645d42de55e084b9ce01260) |
| [1055925 / 10143176](https://www.curseforge.com/api/v1/mods/1055925/files/10143176) | [ScalableLux-neoforge-mc26.4-0.3.0-alpha.0.19-all.jar](https://mediafilez.forgecdn.net/files/10143/176/ScalableLux-neoforge-mc26.4-0.3.0-alpha.0.19-all.jar) | 194840 | [SHA-512](https://api.modrinth.com/v2/version_file/cf7a85ec300e3535734ade197785ef36a0a11a37) |
| [429235 / 7806039](https://www.curseforge.com/api/v1/mods/429235/files/7806039) | [ferritecore-9.0.0-neoforge.jar](https://mediafilez.forgecdn.net/files/7806/39/ferritecore-9.0.0-neoforge.jar) | 71947 | [SHA-512](https://api.modrinth.com/v2/version_file/b8bfb14ba6ce7068aae08c3a132ca40bda6bd143) |
| [1698418 / 10279480](https://www.curseforge.com/api/v1/mods/1698418/files/10279480) | [ModernUI-NeoForge-26.4-3.14.9.4-fix-universal.jar](https://mediafilez.forgecdn.net/files/10279/480/ModernUI-NeoForge-26.4-3.14.9.4-fix-universal.jar) | 24660938 | 未查到 |
| [394468 / 10150780](https://www.curseforge.com/api/v1/mods/394468/files/10150780) | [sodium-neoforge-0.9.4-mc26.4.jar](https://mediafilez.forgecdn.net/files/10150/780/sodium-neoforge-0.9.4-mc26.4.jar) | 1211434 | [SHA-512](https://api.modrinth.com/v2/version_file/639fe488e61ea12f161c8063a7228118a2eb3ab1) |
| [238222 / 10304018](https://www.curseforge.com/api/v1/mods/238222/files/10304018) | [jei-26.4-neoforge-32.4.0.8.jar](https://mediafilez.forgecdn.net/files/10304/18/jei-26.4-neoforge-32.4.0.8.jar) | 7134840 | [SHA-512](https://api.modrinth.com/v2/version_file/ebbd4f60af22ee25cf16b865631639ee21409480) |
| [1689768 / 10160450](https://www.curseforge.com/api/v1/mods/1689768/files/10160450) | [mezz_config-26.4-neoforge-0.7.3-standalone.jar](https://mediafilez.forgecdn.net/files/10160/450/mezz_config-26.4-neoforge-0.7.3-standalone.jar) | 347856 | [SHA-512](https://api.modrinth.com/v2/version_file/77898559f588c09c9a8423bb66bc2ac5c09dceca) |
| [1700987 / 10161909](https://www.curseforge.com/api/v1/mods/1700987/files/10161909) | [mezz_config_gui-26.4-neoforge-mc26.4-0.6.6.jar](https://mediafilez.forgecdn.net/files/10161/909/mezz_config_gui-26.4-neoforge-mc26.4-0.6.6.jar) | 867309 | [SHA-512](https://api.modrinth.com/v2/version_file/1f7901b54f614ec52b010f5e1ade5f3a780e5af7) |
| [1860729 / 10273449](https://www.curseforge.com/api/v1/mods/1860729/files/10273449) | [erbium-v1.2.0-universal26.4.jar](https://mediafilez.forgecdn.net/files/10273/449/erbium-v1.2.0-universal26.4.jar) | 686700 | 未查到 |
| [324717 / 10322690](https://www.curseforge.com/api/v1/mods/324717/files/10322690) | [Jade-mc26.4-NeoForge-26.4.2.jar](https://mediafilez.forgecdn.net/files/10322/690/Jade-mc26.4-NeoForge-26.4.2.jar) | 1106572 | [SHA-512](https://api.modrinth.com/v2/version_file/77a3a2b7b52373b9dfe1351f3f25c5470e1eca92) |

### 检查本地副本

[CurseMaven.sha256](CurseMaven.sha256) 使用开发环境的文件名 `<名称>-<项目编号>-<文件编号>.jar`。在装有这十个同名文件的目录里运行以下命令，将清单路径换成本地位置：

```sh
sha256sum --check /path/to/Veilmatics-Mod/docs/CurseMaven.sha256
```

应有十个文件全部通过。若从 CurseForge 手动下载，文件名通常与表中一致、与清单不同；按上表中的项目和文件编号对应核对，不要把缺文件当作校验成功。配置或文件编号变化后，需要重新核对。

从空目录重建测试副本时，可在仓库根目录执行 `python3 tools/stage_runtime.py build/test-mods --fetch`（Python 3.10+）。脚本先将清单与 Gradle 的默认坐标逐项核对，只下载缺失项，校验后才放进指定目录。同名文件若内容不符会停止，不覆盖。去掉 `--fetch` 即完全离线检查。请用独立测试目录，避免把不同文件名的同一模组装进实例两次。

### 加载器

另行读取 NeoForge Maven 发布的同名 `.sha256`，与下载文件分别计算的结果一致。这里不含安装器生成的本地补丁产物。

| 26.4.0.31-beta 文件 | 上游 SHA-256 |
| --- | --- |
| [installer](https://maven.neoforged.net/releases/net/neoforged/neoforge/26.4.0.31-beta/neoforge-26.4.0.31-beta-installer.jar.sha256) | `e2dce8f169fd3bb348882a26ed5484e6f995a2003be1ca9ecf112b2725d32f07` |
| [universal](https://maven.neoforged.net/releases/net/neoforged/neoforge/26.4.0.31-beta/neoforge-26.4.0.31-beta-universal.jar.sha256) | `8995a83ae0bf9e60e67d064c836b126ec9c28aa270b43fa583bb48b59a5d7526` |
