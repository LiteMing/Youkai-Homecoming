# HCDRS 0.37.1：Shooter 区块保护与手持瞄准切换

符卡创建的 Shooter 原先在 `setPos` 后才检查区块是否加载。Forge 会在已加入世界的实体修改位置时同步取得目标区块，因此高速移动可先触发远处区块加载，之后的检查无法阻止它。

`ProjectileHealthEntity` 现在在移动前检查最终位置，包括 mover 的输出。坐标须有限且处于原版可生成范围；服务端目标区块必须已加载并处于实体 ticking 状态，否则移除 Shooter。`SpawnShooterAction` 在初始 `setPos` 前使用相同检查，tick 开始也检查当前位置，移动后继续使用普通弹幕的 `EntityStorageHelper.isTicking` 兜底。客户端预览仍使用本地 Shooter 池，不受服务端区块可用性约束。

符卡或非符正在输出时，主手持有可施放符卡并瞄准高亮敌人，会更新服务端临时锁定。服务端按现有高亮的眼部射线重新计算命中，保留 64 格、同维度、存活、可选中、双向友方和 PvP 同意校验。瞄空保留上次锁定；目标无效、输出结束、重置或离线时清理。

目标读取覆盖动态代理、实体代理、原生 `ItemSpell`、`RuntimeItemSpell` 与已经生成的玩家 Shooter。既有经典模式脚本显式 focus 继续优先，释放后恢复手持瞄准目标。固定方向弹型及已发射弹幕保持原有运动规则。没有新增网络包、修改符卡 JSON schema 或更改 EXP 权限规则。

2026-11-07 验证：

- 利用现有 Minecraft/Forge 缓存，对本次修改的 7 个生产 Java 文件进行 Java 17 定向编译，通过。
- `SpellCombatEntryTest` 的锁定专项通过 32 项，包含既有 19 项校验、符卡/非符运行中切换、代理与现有 Shooter 读取新目标、瞄空、友方、停止输出、显式 focus 优先及 reset。
- `ShooterChunkSafetyTest` 通过 12 项，覆盖生成位置合法性、区块坐标、正常移动、高速驶入未加载区块、已加载但不 ticking 的区块、当前区块失效、极大与非有限 mover 输出；失败位置不会调用 `setPos`。
- `git diff --check` 通过。`build.gradle` 为 Shooter 检查注册独立的 `runShooterChunkSafetyTest`，锁定检查沿用 `runClassicSpellAimTargetTest`。

以上专项通过独立 javac/java 调用运行，使用缓存映射到开发名称的依赖。首次离线构建因插件依赖缓存缺失失败；用户授权构建与部署后，经本机 `127.0.0.1:7897` HTTP 代理补齐依赖，正式 `compileJava organizeLang jarJar verifyJarJarRefmap` 构建成功，包含 `reobfJarJar`。仅向本次 Gradle 调用传入 HTTP/HTTPS 代理参数，没有修改仓库或全局代理配置。构建日志：`build/verification/runtime-0.37.1-proxy-build.log`。

2026-11-08 01:24:23 +08:00 已重新部署 0.37.1 修订包：

- 安装位置：`D:\.Minecraft\mchxx\.minecraft\versions\归家之梦ReSt\mods\youkaishomecoming-2.7.0+HCDRS_0.37.1.jar`。
- SHA-256：`ED59B37197562934FEA8B82273661134461A444A5053C5C58717B76FFC70D0AC`；构建、部署副本一致。
- 旧版备份：`mods/backup/youkaishomecoming-2.7.0+HCDRS_0.37.1-before-amend-20261108-012423.jar`，哈希为 `95319CA7A3AEBFD7C78C55EA3BF707D0F834AB2CBA02436BAA9B3894C230B93B`；此前的 0.37.0 备份仍保留。
- 核对 JAR 版本、8 个内嵌依赖、refmap 和生产名称重映射；不包含专项测试类，mods 根目录仅有一个 YH JAR。部署记录：`build/deployment/0.37.1/deployment.json`。

部署前确认游戏已正常保存所有维度并退出。本轮没有启动游戏；多人锁定高亮、实际弹型和区块边缘行为仍需实机验证。
