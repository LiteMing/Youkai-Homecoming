# 0.37.3：原生弹幕 / 激光通用发光接口

## 边界与接线

本轮继续 amend 0.37.3，不增加版本，不改变伤害、碰撞、脚本或模型状态。
模组只提供光影无关的当前帧纹理；Helian 适配只存在于 `tools/shaderpacks/`。

客户端配置 `shaderEmissionCompatibility`（“光影自发光兼容”）默认开启，
统一控制法阵、原生弹幕和激光的导出。只影响本机，不是服务端规则。
关闭时停止额外导出所需的深度捕获 / 网格重绘，sampler 返回透明 1×1；
法阵保留最终覆盖层，普通弹幕与激光保持原渲染。运行时修改生效，重新开启不会复用旧帧纹理。
该开关仍要求光影支持通用接口，不能让所有光影自动识别发光。

配置修订通过 `compileJava` / `organizeLang`（跳过整个测试源码集重编译），
151 项法阵 / 开关离屏检查和 73 项弹幕 / 激光回归。新增检查覆盖默认值、仅客户端、
停止捕获、已消费纹理禁用后回退、禁用期间发布被丢弃及重新开启不复用旧帧。
窄增量产物仅更新五个渲染 / CLIENT 配置 class，以及中英两条配置文案；
不会带入同工作区的下一版本 COMMON 配置和玩法修改。

- `EffectTexture`、`EffectRenderTarget`、`EffectRenderState` 由原法阵实现抽取，
  法阵与弹幕均为真实消费者。保留法阵现有接口、覆盖层和未适配回退。
- `DanmakuRenderStates` 创建并返回的原生 RenderType 不变；同时记录原本的
  texture / display / cull / write mask / core 标记供私有发光材质使用。
- `ProjectileRenderHelper` 世界队列 flush 前保存各批次深度、矩阵与实例列表。
  列表随后由原队列解绑，直到帧末释放引用；不拷贝所有顶点、不再次 tick 实体。
- Oculus 软 hook 在世界 shader 覆盖结束、composite 开始前重放批次到私有 RGBA16F
  颜色纹理。每阶段使用自己的深度快照，共享本帧发光颜色。不会清除或写入场景附件。
- 普通弹幕保留深度写入，球体保留深度预绘制，激光保留透明 / 加法混合和
  shell / core 策略。所有激光 core 使用独立固定 buffers，在该批次所有 shell 后提交。
  不套用法阵的“半透明地形之前深度”规则，不关闭深度测试实现穿墙。
- 共享工具提取集中在 fastprojectileapi，唯一现有软 hook 增加一个调用；
  不改第三方源码，不改妖怪委托链，不增加 backend 注册框架。

## 纹理契约与性能

接口：`youkaishomecoming:textures/effect/projectile_emission`，GLSL sampler 名由光影决定。
RGB 是线性空间内混合完成的发光值；不能再次乘 alpha 或 gamma 解码。
提供 mipmaps；无可用帧时为透明 1×1。与法阵的 premultiplied sRGB 颜色契约有意不同。
完整外部契约见 `tools/shaderpacks/README.md`。

只在光影实际请求纹理时持续复制深度 / 重放队列。适配开启时增加每批次一次深度复制、
一次网格重放及一次最终 mipmap 生成，GPU 附件跨帧复用；不是免费发光。
此轮涵盖原生弹幕网格和激光；外部 YSM 材质与直接绘制的文字不被强制整块发光。
巨型弹幕 start 中的覆盖候选 accept 只对更优分数更新，重复同值不会二次累计。

Helian 仅在 Bloom 输入中加入该纹理，原本体颜色、曝光和运动模糊输入不变。
旧 circle-only 补丁可以直接升级；重复补丁内容与 ZIP entries 完全一致。

## 验证与产物

- Java 17 定向编译；生产 Forge Renamer 重映射和 Minecraft 成员名核对。
- `ProjectileEmissionTest`：73 项离屏 GPU / 原生材质检查，覆盖六种真实 ShaderInstance
  JSON、线性透明 / 加法重叠、原生材质策略、墙遮挡、球体 depth-only、多个 core 顺序、
  不同批次深度共享发光颜色、主场景不变及真实适配 GLSL 的 mipmap 采样。
- 原法阵 131 项离屏检查通过；未运行完整测试集或自动启动 Minecraft。
- 生产包以当时安装的 0.37.3 为基底，仅叠加本轮 class / GLSL 白名单，
  防止覆盖并行飞行工作及工作区既有未提交功能。非白名单 ZIP entry 原字节核对。
  这是本地累计测试产物，不等同于 clean checkout 的独立公开发布构建。
- 组包与部署回执保存在 `build/verification/projectile-emission-0.37.3-artifact-manifest.json`
  和 `deployment-0.37.3-projectile-emission.json`。

编译与离屏检查不代替实机验收。待用户在 Minecraft + Oculus 中确认 Helian 的弹幕 / 激光
Bloom，以及无光影 / 未适配光影回退、墙与透明玻璃遮挡、巨型弹幕和自机弱化观感。

2026-11-15 12:06（香港时间），用户确认退出游戏后已备份并替换归家之梦 ReSt 的两份安装包。
模组 SHA-256：`BBAE0D90C9A8B0180D14F63C86C169A16FE626376C9009A21500020A2EC7F4BC`。
Helian SHA-256：`BCD3B95840D40C6D9F3E03CEFB7BFE03BBAED17350C90AA78C1AAFCD901F03A7`。
替换前确认无 Minecraft 进程，替换后哈希与 ZIP 完整性核对通过；没有启动游戏。
旧包分别位于 `mods/backup` 和 `shaderpacks/backup`，7662 个非白名单模组 entry 原字节不变。
