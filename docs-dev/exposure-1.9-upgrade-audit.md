# Exposure 摄影适配复核

2026-12-15 按游戏版本和加载器查询 Modrinth 的 Exposure 项目 `hB899VmG`，分别下载主文件并校验 SHA-512。以下结论针对实际发布的 jar。

| 环境 | 最新正式包与 Modrinth 版本 ID | 对 Mixin 的检查 |
|---|---|---|
| Forge 1.20.1 | `1.9.24`，`vPrmURi1`，2026-11-09 | 包中没有 refmap。common 与 forge 两份配置均未声明 refmap，Mixin 类含 153 个不同的 SRG 名称。 |
| NeoForge 1.21.1 | `1.9.21`，`tjX0GpFW`，2026-11-09 | 包中有 common refmap。两份配置均未声明它，Mixin 类未检出相同模式的 SRG 名称。不能据此推断它与 Forge 有相同故障。 |

## 默认环境和老世界

YH 保持 Forge 版 `1.7.3`（CurseForge 文件 `5545255`）。GD 已有独立摄影逻辑，没有添加 Exposure 依赖。

Forge `1.9.13`（`nUDv4ZTR`）的发布说明警告旧世界会丢失大量数据。`1.9.15`（`WdEefbHs`）添加了 `misc.datafix_old_ids`，能使部分旧版照片和胶片帧重新可见。官方仍提醒可能丢像素或颜色异常。该补丁不保证无损转换。请使用独立测试世界，验证迁移时使用完整备份的副本。

## 选择 1.9 开发环境

把未改动的 `exposure-forge-1.20.1-1.9.24.jar` 放在开发目录，如 `D:/mod-dev/`。不要另放一份到运行目录的 mods 下。需要 Python 3 和 JDK 17。

```powershell
$exposure = '-Pexposure19Jar=D:/mod-dev/exposure-forge-1.20.1-1.9.24.jar'
./gradlew.bat $exposure prepareExposure19
./gradlew.bat $exposure compileJava
```

同一个参数也适用于 `runClient` 与 `runServer`。在需要时用 `-PpythonExecutable=...` 指向 Python 可执行文件。省略 `-Pexposure19Jar` 即回到 1.7 构建。两种适配的摄影网络包不同，测试时客户端、服务端必须选择相同的构建和 Exposure 版本。

- `gradle/exposure-userdev.gradle` 只在显式选择 1.9 时执行。准备任务依赖 ForgeGradle 的 `createSrgToMcp`。`tools/exposure_userdev.py` 先核对官方 SHA-512，再将类文件常量池中的 SRG 名称映射到官方名称，包括 Mixin 选择器、Shadow 和引用。缺失映射、有歧义或覆盖数量异常时终止。
- 开发副本位于 `build/exposure-userdev/`。原包与第三方源码保持原样，访问转换器保留原有 SRG 格式。不要分发这个副本或将其放入正式整合包。无需全局关闭 Mixin 重映射。
- 客户端和服务端的工作目录分别为 `run/exposure19-client` 与 `run/exposure19-server`。默认的 1.7 环境仍使用原目录。请在构建参数改变后重新生成 IDE 运行配置。
- 1.9 源集替换 `ExposureCompat`、`ExposureThumbnail` 与 `DanmakuPhotoToClient`。公共的捕获、结算、HUD 和照片匹配逻辑不直接加载 Exposure 类型。无 Exposure 时由加载器检查跳过对应事件注册。

## 事件与验收

`CameraItem.createFrame` 从 `CaptureParameters.exposureId()` 创建帧 ID。`ModifyFrameExtraDataEvent` 提供写入胶卷前的扩展数据，`ModifyEntityInFrameDataEvent` 保存妖怪模型标识。`addFrameToFilm` 后才触发 `FrameAddedEvent`。用玩家 UUID 和照片 ID 配对，只提交同一帧仍有效的候选弹幕。手持相机使用 `getViewfinderFov`，远程支架不使用操作者视角消弹。关闭取景器时依次传入 operator、holder、stack。缩略图使用 Frame Codec 和实例式 PhotographRenderer。

已核对两套 Gradle 源文件选择，完成 1.9.24 开发副本生成（1,552 个唯一 SRG 名称，其中 153 个涉及 Mixin 类），分别定向编译两个适配，测试跨玩家、错帧、重复事件、退出和空拍。上述验证没有启动游戏，不能证明全部 Mixin 均可注入。

发布前在隔离目录分别核对无 Exposure、默认 1.7.3 和可选 1.9.24 的客户端与专用服务器启动。检查空拍不扣费、有效拍摄只扣一次、帧统计、缩略图、复刻进度、冷却和取景器关闭。两人试炼另测旁观者摄影不清除认证弹幕。旧照片和胶卷在副本里逐张对比。
