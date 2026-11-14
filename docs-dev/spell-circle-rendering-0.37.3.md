# 魔法阵渲染入口与光影兼容调查

## 修订前路径

三类世界空间效果共用 `SpellCircleLayer.renderImpl`、`SpellComponent` 与
`SpellRenderState.getSpell`，但提交入口不同：

| 效果 | 几何提交入口 | 可见性与数据 |
| --- | --- | --- |
| 玩家主法阵、Bomb / Power / 点数子法阵 | `SpellCircleWorldRenderer` 的 `AFTER_ENTITIES` 世界渲染事件 | 玩家战斗 / 符卡同步状态、法阵覆盖配置、Life 透明度、相机及视锥检查 |
| 妖怪、Shooter、认证实体法阵 | 对应实体 renderer 的 `render`，在模型与 YSM / TLM 委托前调用 | 实体施法状态、法阵配置与实际实体渲染上下文 |
| 符卡血量 / 时间进度环 | `SpellCircleLayer.renderImpl` 尾部调用 `SpellProgressCircleRenderer` | 所依附实体的前述入口与可见性，再查询符卡或认证进度 |

玩家进度环属于玩家法阵这一轮绘制；如果玩家在外层被跳过，进度环与资源子法阵
都不会提交。它们不是独立的 HUD 绘制。真正第一人称不显示自身世界法阵仍是现有设计。

屏幕顶部的符卡 BossBar 则是独立路径：`SpellContainer.syncSpellBossBars` 创建并
同步原版 `ServerBossEvent`，由客户端 HUD 绘制，不经过 `SpellCircleLayer`。
活动符卡名称与开场标题由 `ActiveSpellHudOverlay` / `SpellTitleOverlay` 绘制，
也不属于世界法阵批次。本次修订只覆盖世界空间的法阵与进度环。

## 第一轮修订：已确认的入口差异

Oculus 1.8.0 在 `EntityRenderDispatcher` 的实体绘制范围内包装传入 buffer，
为批次保留实体上下文；玩家法阵此前在该范围结束后的世界事件里另取全局 buffer。
虽然两者使用同一个 `spell_blend` 材质，但上下文、分组与实际绘制状态不等价。
用户已补充：CMDCam 镜头与原版 F5 第三人称下都缺失玩家法阵。因此不能仅以
第一人称设置解释本次现象，也不能直接认定 Helian-MMCO 的单一材质规则是根因。

本次将玩家的主法阵、资源子法阵与进度环接入 `RenderPlayerEvent.Pre`，使用事件
传入的玩家 buffer、pose 与 light，在玩家模型变换前提交，与妖怪直接 renderer
的调用位置对齐。玩家仍使用公共 `SpellCircleLayer.renderImpl`。

- `AFTER_SKY` 打开世界实体阶段窗口，`AFTER_ENTITIES` 关闭，避免背包和编辑器
  中的玩家预览新增此绘制。
- 实体绘制完成后，在原世界事件里按帧去重；没有触发玩家事件的自定义 renderer
  仍沿用原世界空间兜底路径。
- 不修改妖怪 / Shooter / 认证实体的渲染委托顺序、公共法阵材质、Life 淡出、
  符卡进度数据或服务端同步，也没有第三方代码改动。

## 视角过滤的附带修正

旧代码以 `mc.options.getCameraType().isFirstPerson()` 判断是否跳过相机所属实体。
这是用户的原版视角设置，不能代表实际镜头是否脱离玩家。

ReSt 的 `yh_classic_control_camera.js` 以 `gameplayControls = true` 启用 CMDCam
跟随 / 俯视镜头；安装的 `cmdcam-0.2.3.jar` 会保留第一人称设置，并通过自身
`CameraMixin` 在镜头脱离时令 `Camera.isDetached()` 返回 `true`。不过其
`OutsideMode.process` 也会把相机所属实体换为独立的镜头实体，所以仅发现第一人称
设置不足以认定玩家命中了旧过滤分支；本次不把它当作已确认根因。

过滤改用本次世界渲染事件的实际 `Camera`：

```java
return !camera.isDetached() && entity == camera.getEntity();
```

脱离镜头允许绘制自身法阵；真正第一人称仍跳过相机所属实体；其他实体不因此隐藏。

## 光影调查边界

这是基于已确认入口差异进行的 YH 侧兼容修订，未复现或验证 GPU 画面，不能据此
声称用户报告的缺失已经修复，更不能声称已完成 Helian-MMCO 的全部弹幕适配。
下一步实机需分别核对无光影、Complementary 与 Helian-MMCO 下的普通 F5 / CMDCam、
玩家与妖怪主法阵、激活符卡进度环、Life 淡出及玩家预览；若仍缺失则继续检查
玩家同步状态、实际 shader 输入和光影输出。

首次修订阶段只修改源码，未替换实例 JAR、光影 ZIP 或配置，未启动 / 关闭游戏。
`SpellCircleWorldRenderer.java` 已通过 Java 17 单文件定向编译与 `git diff --check`；
编译参数位于 `build/verification/spell-circle-camera-javac.args`，输出位于
`build/focused-checks/spell-circle-camera/`，未运行完整 Gradle 构建。
最终视觉效果、着色器运行与多人表现仍需实机确认。

## 2026-11-14 测试包补齐与部署

用户反馈法阵仍然缺失后，先核对实际安装包。23:28 的飞行增量包
（SHA-256 `D4826889939CE4ADA7B79B4E576C986FE947103F37ED7A271FF42CD7EF458AF7`）
沿用旧版 `SpellCircleWorldRenderer.class`：没有 `renderPlayer`、`RENDERED_PLAYERS`
或 `worldCamera`。完整生产构建已经包含这些成员，但飞行白名单组包没有带入。
因此当前反馈先暴露了补丁未进入测试安装包的交付缺口，尚不能证明该入口修订的视觉效果。

以实际安装的飞行修订包为基底，从已通过生产重映射的 0.37.3 完整 JAR 取出
`SpellCircleWorldRenderer.class`，仅覆盖这一个 entry。候选与基底的 entry 列表、
顺序及其他全部 entry 原字节一致，包括八个内嵌依赖、语言、配置、refmap、Manifest
和已部署飞行内容；已核对 Java 17、生产映射、ZIP/CRC、无重复条目及新增方法。
这是依赖已审核安装基底的本地累积测试包，不作为可独立复现的公开发布包。

- 用户明确回复已完全退出后，2026-11-14 23:45:02（UTC+8）检测无 Minecraft
  客户端进程，再备份并替换 ReSt 的同版本 0.37.3；未操作 director/Gradle 进程。
- 安装大小 `9272570` 字节，SHA-256
  `E5BA97CA42D396CFD5C0D98029B97175D1E3D19F61DDC0FD69AB5898A314B12C`，与候选一致。
- 旧包备份至 `mods/backup/youkaishomecoming-2.7.0+HCDRS_0.37.3-before-spell-circle-amend-20261114-234502.jar`；
  备份哈希与原安装包一致，mods 根目录只保留一个 YH JAR。
- 替换后直接读取安装 JAR 的 class 方法表，确认 `renderPlayer`、逐帧去重字段与
  `worldCamera` 均存在；没有仅凭文件名或版本号判断部署成功。
- 候选：`build/libs/spell-circle-amend/youkaishomecoming-2.7.0+HCDRS_0.37.3.jar`。
  逐项清单：`build/verification/spell-circle-0.37.3-amend-artifact-manifest.json`；
  回执：`build/verification/deployment-0.37.3-spell-circle-amend.json`。

没有继续添加未经验证的渲染改动，没有修改光影 ZIP、配置、脚本或存档。游戏由用户
手动启动；本次只证明法阵补丁已进入安装包，是否解决缺失仍待无光影及光影下实机确认。

## 2026-11-15 第二轮：材质与顶点契约

用户重启测试确认，包含第一轮入口修订的安装包仍不能在光影下显示玩家法阵；
同一场战斗关闭光影后立即恢复。已重新核对安装 SHA-256 仍为 `E5BA97CA...`，
这次不是旧 class 未部署。状态、配置和几何在无光影下有效，单纯调整提交入口不足以
解决实际问题。没有据此宣称第一轮方案已修好光影兼容。

继续读取实际安装的 Oculus 1.8.0 字节码及光影源码，确认另一项兼容缺口：

- `POSITION_COLOR_TEX_SHADER` 被 `MixinGameRenderer` 映射为 `TEXTURED_COLOR`，
  使用 `ProgramId.Textured` 与 `LightingModel.LIGHTMAP`；实体事件 buffer 不会
  自动把这个 shader 改成实体材质。
- 旧 `SpellComponent.Stroke` 只写位置、颜色与 UV0。iterationT 的 Textured
  顶点程序读取光照坐标并写普通粒子材质；Complementary 的该路径还使用光照、
  法线及粒子专用处理。原版简单 shader 可绘制，不代表这些光影输入完整。
- Oculus 的原版 `entityTranslucentEmissive` 入口对应 `ENTITIES_EYES_TRANS`，
  使用实体顶点格式与 `FULLBRIGHT`。这提供了已有的实体发光路径，无需修改光影 ZIP、
  添加硬 Oculus 依赖，或自建绕开光影管线的 shader。

第二轮将公共 `SpellRenderState.getSpell` 改为
`RenderType.entityTranslucentEmissive(texture, false)`，复用原版缓存、半透明混合、
双面与仅颜色写入，保留正常深度测试（不会透墙）。`Stroke.vertex` 同步补齐
`OverlayTexture.NO_OVERLAY`、当前 packed light 和经当前 pose 变换的法线，严格
匹配 `NEW_ENTITY`。颜色、UV、Life / 父层 alpha 和法阵几何保持原值。

玩家、妖怪、资源子法阵、血量 / 时间环以及编辑器预览中的线条都使用该公共路径；
物品层和文字层继续使用自己的原版材质。第一轮玩家事件入口与世界兜底保留，
不变更同步状态、战斗逻辑、配置或妖怪模型委托顺序。

### 定向与生产验证

- Java 17 定向编译通过；`SpellCircleRenderPipelineTest` 使用真实 `BufferBuilder`
  写入 `NEW_ENTITY`，2034 项检查通过，覆盖普通 stroke / 反向进度弧、三档 alpha、
  未旋转 / 旋转的法线、overlay、packed light、UV、颜色与缓存材质。
- 负对照将原版 stroke writer 与新材质配对，在真实 buffer 上按预期抛出
  `Not filled all elements of the vertex`。补齐属性的 writer 通过；说明不能只更换
  材质而遗漏顶点数据。该负对照是格式契约验证，不是对原缺失画面的 GPU 复现。
- `gradlew.bat --offline compileJava jarJar verifyJarJarRefmap` 通过，用时 1 分 46 秒；
  未运行完整测试集、游戏或图形窗口。本轮未改语言源，沿用既有本地化验证。
  构建日志：`build/verification/spell-circle-pipeline-build.log`。
- 读取生产映射后的 class，确认 `getSpell` 调用 `RenderType.m_234335_`；
  stroke 中 overlay、light、normal 调用均存在。与实际安装基底相比，Stroke 的
  六个其他方法和全部方法签名不变，只有私有 vertex 方法改变。

### 第二轮测试部署

- 以第一轮已安装包为基底，仅覆盖生产映射的 `SpellRenderState.class` 和
  `SpellComponent$Stroke.class`；其余全部 entry 原字节保留，包括已部署飞行内容、
  第一轮渲染入口、八个内嵌依赖、语言、配置、refmap 与 Manifest。
- 用户确认完全退出后，2026-11-15 00:02:59（UTC+8）再次检测无 Minecraft 进程，
  备份并替换 ReSt 的同版本 0.37.3；未启动游戏。
- 安装大小 `9272139` 字节，SHA-256
  `F21114E754DC45B09EA46AF1E405B9BE5A14C5201258017F98B83958ECBDC5DC`。
- 旧包备份：`mods/backup/youkaishomecoming-2.7.0+HCDRS_0.37.3-before-circle-pipeline-20261115-000259.jar`。
- 候选：`build/libs/spell-circle-pipeline/youkaishomecoming-2.7.0+HCDRS_0.37.3.jar`；
  逐项清单：`build/verification/spell-circle-pipeline-0.37.3-artifact-manifest.json`；
  回执：`build/verification/deployment-0.37.3-spell-circle-pipeline.json`。

这仍是依赖已审核基底的本地累积测试包。CPU 格式检查、构建及安装核对不能替代
光影实机画面验收；须复测相同战斗状态下的无光影 / iterationT / Complementary，
并核对玩家与妖怪法阵、进度环、低 Life 淡出和方块遮挡。Helian 也需要单独实测。

## 2026-11-15 第三轮：透明场景之上的法阵覆盖层

用户已确认第二轮材质 / 顶点修订解决了光影下玩家法阵消失，随后提出大量透明玻璃
场景会切割 / 覆盖法阵，并明确要求法阵默认高于其他半透明效果。沿用 0.37.3，
不增加配置开关，不改弹幕、激光、战斗状态或第三方光影包。

### 既有弹幕 / 激光的实际边界

`DanmakuRenderStates` 的激光外壳 / 内核使用 `COLOR_WRITE` 和正常深度测试，
内核经 `OculusRenderCompat.markAsDecal` 排在实体透明外壳之后；它没有保证覆盖
地形玻璃或光影后续合成。普通弹幕仍有深度写入，大球还有深度预绘制。
此次不把 DECAL 桶当作“所有透明内容之后”，也不修改这两个既有消费者。

### 实现

- `SpellCircleLayer.renderImpl` 在完成可见性 / Life alpha 检查后，把真实世界中的
  实体法阵交给 `SpellCircleOverlay`。保留直接渲染器入口及
  `SpellCircleLayer → YSM → TLM → super` 顺序；实际绘制延至覆盖层。
- 在 `AFTER_SKY` 开始当前帧；复制实体位置矩阵、法线矩阵、相机朝向、投影和
  model-view，不持有后续会被模型渲染器修改的 PoseStack。按实体去重，
  `AFTER_ENTITIES` 完成兜底收集后停止接收；预览 / 背包保持即时绘制。
- `AFTER_BLOCK_ENTITIES` 保存玻璃地形绘制前的场景深度，只在本帧有法阵时操作。
  私有深度纹理复用尺寸和实际 internal format，覆盖普通、float 及 stencil 格式；
  不要求 Oculus 存在，不读取其私有字段或修改第三方源码。
- `AFTER_LEVEL` 的 LOWEST 事件中绘制。已核对当前 Forge 调用发生在
  `LevelRenderer.renderLevel` 返回之后、手持物之前；Oculus 1.8.0 已在 LevelRenderer
  结束时完成透明 / composite / final，`isRenderingWorld=false`，不会再把原版材质
  重定向回 G-buffer。使用原版直接 BufferSource，避免 Oculus 世界实体批处理工厂。
- 私有 FBO 临时借用主场景的最终颜色纹理，配合已保存的私有深度正常测试；
  不替换、不清空、不回写主场景深度。实体墙仍遮挡，后绘制的玻璃、水面及其他
  半透明内容不能再覆盖法阵。结束时解绑借用的颜色，并恢复 FBO、viewport、
  scissor、投影、model-view、颜色和 fog 范围。
- 保留第二轮原版发光实体材质和完整 NEW_ENTITY 顶点；玩家 / 妖怪法阵、
  资源子法阵、法阵内物品 / 文本及世界 HP / 时间环一起延后。BossBar / HUD 不变。
  法阵在世界光影后处理完成后叠加，不再进入该光影的世界折射、Bloom / TAA 合成，
  属此次覆盖层的明确表现取舍，最终颜色观感仍需用户确认。
- 尺寸或深度纹理在同一帧被重建时拒绝陈旧快照，回退到最终场景的普通深度；
  每帧清理待画实体，登出清空引用并释放私有 GPU 深度资源。

### 验证与测试产物

- Java 17 四文件定向编译通过；正式 `gradlew.bat --offline compileJava` 通过，
  实际 1 分 11 秒，仅既有弃用警告；本轮未改语言，未再运行 organizeLang、
  完整测试集、runClient / runServer 或 Minecraft 实机启动。
- `SpellCircleOverlayTest` 在 RTX 3060 Ti 的 32×32 隐藏 OpenGL 上下文通过 94 项。
  四种实际深度格式均以绘制和读回验证：普通晚画法阵会被玻璃深度拒绝的负对照、
  私有深度允许法阵混合到玻璃之上、实体墙仍遮挡、主场景两处深度完全保留、
  借用纹理不被删除、FBO / 纹理 / scissor 恢复、尺寸 / 纹理重建 / 跨帧快照拒绝，
  以及 pose / normal / 相机参数复制。此检查不代表 Minecraft / 光影实机验收。
- 使用与生产构建相同的 Forge Renamer 2.0.4、映射和依赖，额外提供开发态项目
  继承树；无缺失类警告，91 项 Minecraft / Blaze3D 成员引用检查通过。
  未执行耗时的完整 JarJar 重组，而是仅对本项六个 class 生产重映射。
- 以实际安装且包含最新飞行修订的 `AF73B1BD...` 包为基底；仅替换
  `SpellCircleLayer.class`、`SpellCircleWorldRenderer.class`，新增 Overlay、Draw、
  CircleBufferSource、DepthTarget 四个 class。其他 7659 个 entry 原字节保留，
  包括已交付的材质 / 顶点修订、飞行逻辑、语言、依赖、Manifest 与 refmap。
- 候选：`build/libs/spell-circle-overlay/youkaishomecoming-2.7.0+HCDRS_0.37.3.jar`，
  大小 9290399 字节，SHA-256
  `AB4B6D0D5BE18BC702044E0BB07D6D29A93B65F81E353D507948033BE2A62CD5`。
  清单：`build/verification/spell-circle-overlay-0.37.3-artifact-manifest.json`；
  组包：`build/verification/assemble-spell-circle-overlay-0.37.3.py`。

### 第三轮部署

用户明确确认完全退出后，2026-11-15 00:32:55（UTC+8）再次检查无 Minecraft
进程，核对实际安装仍为 `AF73B1BD...`，备份并替换 ReSt 的同版本 0.37.3。
旧包备份为 `mods/backup/youkaishomecoming-2.7.0+HCDRS_0.37.3-before-circle-overlay-20261115-003219.jar`，
备份哈希与原安装一致。安装 SHA-256 与上述候选一致；直接读取安装包核对 CRC、
唯一 entry、两个替换 / 四个新增 class、7659 个未改 entry 原字节一致和 AFTER_LEVEL
入口，mods 根目录只保留一个 YH JAR。回执：
`build/verification/deployment-0.37.3-spell-circle-overlay.json`。未启动游戏。

这仍是基于已审核实际安装包的本地累积测试产物。需用户手动启动后实测无光影 /
Helian / Complementary 在玻璃、水面和实体墙后的法阵、进度环、文字 / 物品、
低 Life 淡出及不同相机；底层离屏测试不替代该实机验收。

## 第四轮：通用法阵纹理与光影侧发光适配（2026-11-15）

用户确认第三轮已消除透明玻璃遮蔽异常，同时指出覆盖层错过光影 Bloom。
本轮继续 amend 0.37.3，明确遵守“模组不耦合单个光影，光影可依赖模组”的方向。

- 法阵核心改用自有 `spell_circle_unlit` shader。原版名为 emissive 的实体 shader
  仍调用 `minecraft_mix_light`，本轮去掉方向光 / lightmap 影响，保留 NEW_ENTITY
  顶点、alpha 混合、正常深度测试及仅颜色写入。无光影 / 未适配光影使用原覆盖层。
- 模组仅导出 `youkaishomecoming:textures/effect/spell_circle_overlay`：当前屏幕尺寸、
  premultiplied sRGB RGB + 累积 alpha、RGBA16F 容器；实墙深度有效，玻璃不覆盖。
  不识别 Helian 名称，不引用其 composite 编号、colortex 或亮度设定。
- 自有 `@Pseudo` Oculus mixin 在 `finalizeLevelRendering` 调用 composite 之前准备
  独立层。已核对安装的 Oculus 1.8.0 字节码：此时 `isRenderingWorld=false`，
  规避其对世界内自定义 ShaderInstance 的 depth/color 锁；无 Oculus 静默跳过，
  未匹配的版本 `require=0`，保留最终覆盖层。没有修改 Oculus 源码。
- 动态 TextureManager sampler 的当前帧请求决定是否消费独立层；只有准备好的层
  被请求才跳过最终覆盖层，防止双画。无消费者不持续创建独立层；首次启用消费者
  的一帧走最终覆盖层。空帧返回透明 1×1，reload / logout 失效并清 GPU 资源。
- 独立层使用另一份 pre-translucent 深度，避免法阵内文字 / 物品的深度写入污染
  最终覆盖层回退。保存 / 恢复 framebuffer、viewport、scissor、投影、model-view、
  fog、shader/program、深度测试/写入/函数、混合及颜色掩码。
- Helian 0.6.10 的适配完全位于光影侧：在 Composite9 结束、Composite10 的 Bloom
  mipmaps 生成前合入，避开玻璃 / DOF / TAA 覆盖，复用 `PBR_BRIGHTNESS * PI`。
  脚本保留原 ZIP 其它 entry 和 GPL 头，只改两项、增加一份 GLSL；源码及接口见
  `tools/shaderpacks/README.md`。未改另一份未启用的 Helian 1.3.11。

### 其它弹幕 / 激光的边界复核

普通弹幕 / 激光仍在 AFTER_ENTITIES / AFTER_PARTICLES 进入世界后处理，
不存在法阵 AFTER_LEVEL 必然错过 Bloom 的同一时序问题。但 POSITION_TEX_COLOR /
POSITION_COLOR 材质没有统一的发光语义，Helian 的 textured 路径按粒子处理，
不能凭 FULL_BRIGHT 或加法混合宣称已被识别为发光。激光 DECAL 只保证内核排在
透明实体外壳之后，不保证覆盖地形玻璃。YSM 模型仍由其材质决定。

本轮没有把这些消费者强制迁移为法阵覆盖层；它们的深度写入、大球预绘制、激光
内外壳混合及模型材质各有契约。可以在确认具体缺陷后复用光影接入 / 发光合成，
当前没有为单一消费者预建 backend / registry。

### 本轮验证及交付状态

定向 javac（Java 17）通过；131 项隐藏 OpenGL 检查通过（RTX 3060 Ti），
覆盖实际核心 shader / JSON、实际光影适配函数、四种深度格式的导出 FBO、实墙 /
玻璃、线性发光与 alpha、空帧 / 无模组纹理回退及 GPU 所有权；2034 项 CPU
顶点检查通过。使用正式 Forge Renamer 2.0.4 和项目继承树定向重映射。
未运行完整 Gradle 重编译、完整测试集或启动游戏；本轮没有新增本地化键。
这是本地测试候选，仍需用户实测光影 Bloom、玻璃 / 墙和非适配光影回退。

本轮候选基于准备时实际安装的 `46D53A68...` 累积包，仅替换 6 项、增加 6 项，
其它 7659 项原字节保留。模组候选位于 `build/libs/spell-circle-emission/`，
SHA-256 `32383E11C6D4C46360880084B088AFA8FCE38460E91C04A15476CC10CC6E2D37`；
同目录的 Helian 候选只改两项并新增 GLSL，原包保持未动。
清单为 `build/verification/spell-circle-emission-0.37.3-artifact-manifest.json`。
候选准备时游戏仍在运行，尚未替换安装；实际替换前须再次核对进程及两份原安装包哈希，
其它工作流若更新同版本安装包，应重取新基底重组，不覆盖其变化。

### 第四轮部署

用户确认完全退出后，2026-11-15 01:04:06（UTC+8）两次核对无 Minecraft 进程，
复核实际模组基底仍为 `46D53A68...`、光影原包仍为 `68138B4A...`，分别备份并
原子替换。模组安装 SHA-256 为上述 `32383E11...`，Helian 安装 SHA-256 为
`9AB46EC2DCD3814AD7419BC620949A8C851AF1F28348680685DBAEC1A57E6B70`，
均与候选一致。实际安装 ZIP 的 CRC / 唯一 entry、模组 7659 项未改内容、光影
346 项未改内容逐项复核；mods 根目录仍只有一个 YH JAR。

备份分别位于 `mods/backup/` 与 `shaderpacks/backup/`，后缀均含
`before-circle-emission-20261115-010405`。回执：
`build/verification/deployment-0.37.3-spell-circle-emission.json`。
未启动游戏；保留用户手动启动后的光影泛光、玻璃 / 实墙及回退路径实测。
