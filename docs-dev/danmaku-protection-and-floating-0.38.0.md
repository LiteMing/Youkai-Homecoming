# HCDRS 0.38.0：弹幕保护、漂浮与 KJS 妖精翅膀

2026-11-15。已实现并通过窄回归；游戏实机与持续联机悬浮验收未完成。
版本计划见 [范围与验收](../docs/0.38.0-danmaku-protection-and-floating-plan.md)。

## 通用弹幕保护

`DanmakuProtection` 是服务端瞬态状态，按实际 `LivingEntity` 和来源维护截止 tick。
服务端 END tick 只清理已有保护条目，不扫描世界。普通弹和激光在候选选择前读
`EntityInfo` 快照，主线程命中入口再次核验；保护者不挡后方实体、不消弹、不触发
命中回调或消失 / 爆炸处置，擦弹在事件发出与奖励前返回。

`set_danmaku_protection` 提供必填 NumberProvider `duration`；正数设置本次施法来源，
零清除本次来源；表达式非有限或负值按零处理。默认 `OP_ONLY / 4`，已接入注册、
Codec、权限门禁、分析器、能力报告、编辑器字段、中英本地化与隔离预览。
预览用施法者青色轮廓表示期限，未新增游戏 HUD 或全实体同步标志。

目标解析：玩家代理与普通实体绑定代理保护真实宿主；Boss 保护自身；独立 Shooter
保护自身而非伤害所有者。Trail 先解包，平行子模式共用根施法来源。
`SpellProtectionSource` 独立于阶段 revision：普通换阶段不撤销，reset、restart、
NBT 恢复、替换与结束使旧来源失效。PlayerHolder 核对当前物品与 runtime，Shooter
核对当前 DataDrivenShooterSpell，避免保留的释放回调向新施法复活保护。
自然进入终止阶段时永久失效旧 token；旧回调切回有效阶段也不会重新授权。
token 只门控保护授予，不禁止旧弹幕继续执行原有 Trail / expiry / hold 动作。

公开 Java 与 KJS 方法、示例及调用线程约定见
[YH STG API](yhstg-script-api.md#danmaku-contact-protection-0380)。

认证：有效新保护窗口视为合法避弹，不提交 No-Hit 接触失败；窗口外接触恢复失败。
既有 hurtTime、miss / Bomb 或原版无敌不自动获得此资格。伤害事件兜底按 DANMAKU
标签区分，非弹幕伤害保持旧规则。被挑战符卡中的新节点仍默认 OP-only，未降低
普通生存认证准入。保护也不控制移动、开火、AI 目标或其他伤害类型。

## 独立漂浮效果

`youkaishomecoming:floating` 沿 GL 的距离重力公式：

`g' = g × clamp((d − h) / h, −1, 1) + vy × damping`

以脚部向下和眼部沿朝向的两次 collider / fluid-any 射线采样，取命中位置到脚部
的较小距离。等级提升使目标距离翻倍；数值唯一源为 Common config，客户端接收
服务端设置投影。没有效果时保留原行为；站地面不自动起飞，潜行下降、按跳跃缓降，
持续清摔落距离。所有物理均在 YH，不由 KJS tick 推位移。

- Forge 1.20.1 在 travel 的 AttributeInstance.getValue 处仅识别 ENTITY_GRAVITY，
  不修改同方法的 SWIM_SPEED；空中加速度与跳跃下落阻尼接原生运动链。
- 死亡、乘骑、睡眠、战败、符卡移动限制、鞘翅、创造飞行、NoGravity、水 / 岩浆、
  攀爬与原版悬浮优先；首版 YH YoukaiEntity 全部让权，保留原飞行控制器。
- 客户端使用经典模式改写后的最终逻辑 jump / descend；实际 pilot 接管速度时让权。
  输入变化即发包，持续效果每 20 tick 心跳，服务端输入 40 tick 过期；不传位置 / 速度。
- 保守检查射线路径的区块已加载，未加载时回退原重力，不强制加载区块。
- 联机只对服务端确认的有效效果、模式和实际采样表面清理原版悬空误踢计数，
  不打开 allow-flight，不授 mayfly，不在服务端对玩家额外积分位移。

独立验证命令：`/effect give @s youkaishomecoming:floating 60 0 true`。
真实地形、模式交接和 `allow-flight=false` 下持续超过 80 tick 悬浮仍需实测。
漂浮初版将网络协议由 2 升为 3；后续玩家航路接入后协议为 4，2026-11-16 节点诊断／报价修订后的正式 0.38.0 最终协议为 5。客户端与服务端必须同时更新，旧协议不能混连；最新接口见 [玩家航路与表现](../docs/0.38.0-player-routes-and-presentation.md)。

## 整合包妖精翅膀

- 物品：`kubejs:fairy_wings`，startup 注册，不可堆叠，使用 GL 原物品图标。
- Curios：新增 back 槽与玩家槽分配、物品标签；仅背部佩戴生效。
- 原生属性：MAX_HEALTH 的 `-0.5 MULTIPLY_BASE`，UUID 由 Curios 槽提供；不改基础生命。
- 装备事件刷新，随后每 20 tick 添加 40 tick 漂浮 I；正常 addEffect 保留更强 / 更长
  效果合并语义，脱下后最长约两秒自然到期，不主动 removeEffect。
- 服务端脚本可 /reload；首次物品、资源和模组效果加载需要完整重启。
- 暂无合成配方、胸甲双槽或 3D 翅膀模型；获取流程后续由整合包编排。

`/give @s kubejs:fairy_wings`。来源为 GL HEAD
`e46c262a1d013dedcedc775d8c935f46358ef812`，LGPL-2.1 与来源说明随模组及整合包保存。
KJS assets 下许可证文件为全小写，已修复首次遗漏大写文件名造成的启动错误。

## 验证与交付边界

- `DanmakuProtectionTest`：56 项实际 Codec / 运行时 / 碰撞 / 认证入口及漂浮公式检查通过。
  `./gradlew.bat --offline runDanmakuProtectionTest` 是可复用的窄入口。
- 整合包 `tests/fairy-wings/run.ps1`：Node 和安装版 Rhino 各 7 个行为场景通过，
  覆盖注册、原生属性、刷新、脱下、缺失槽 / 效果及 Java 字段与同名方法互操作。
  同时检查新增资源所在命名空间和 data 路径，不改动其他命名空间的旧素材归档。
- compileJava 与 organizeLang 已通过；Gradle 窄测试入口已补齐 compile-only 的 Registrate 运行类路径。自然终止复活用例已验证修复前失败、修复后通过。
- 正式 `runDanmakuProtectionTest jarJar` 构建成功（56 项检查，2 分 21 秒），
  `reobfJarJar` 与 `verifyJarJarRefmap` 完成。产物已核验新增类、两个漂浮 mixin
  的生产 refmap、图标、许可证和中英节点 / 效果文本，未包含测试类。
- 这些是无游戏世界的夹具检查，不证明真实 UI、画面、网络延迟或完整认证一局已验收。

以下为较早的漂浮初版构建记录，并非本轮最终产物：`youkaishomecoming-2.7.0+HCDRS_0.38.0.jar`，9,492,527 字节。旧构建已另存于 `build/verification/youkaishomecoming-2.7.0+HCDRS_0.38.0-before-player-routes.jar`；正式整理还包含玩家航路、YSM 表现、HUD 和经典判定线框修订。
SHA-256：`13802c1d187e79b5f28219c48888d957f6aad5ad3c2d27729e55f4a9b30586af`。
构建日志与逐项产物核验见 `build/verification/protection-0.38.0-release-build.log`
及 `protection-0.38.0-artifact.json`。

取舍：使用小型按来源状态而非通用 buff 框架；保护只作用弹幕接触，允许合法认证闪避；
保留旧回调其他行为与旧 Boss 宣言节点；漂浮只占用可让权的原生物理入口；
保守避开未加载区块和 YH 妖怪现有飞行；装备代价走 Curios 属性、短效果自然到期；
物品获取和模型留在整合包层；本轮不实现灵力条、移除推进器、鼠标四向翻滚或镜头翻转。


交付方式：完整构建产物来自当前工作区，源树还包含本轮之前未提交的其他改动。
首次交付时未替换 `0.37.3`；用户随后明确要求部署，已于 2026-11-15 13:13（UTC+8）
将本页核验的完整 `0.38.0` JAR 安装到整合包 `mods`。旧版仅移入
`mods/backup/youkaishomecoming-2.7.0+HCDRS_0.37.3-before-0.38.0-20261115-131304.jar`，
SHA-256 为 `b26b2379923bfb600aefa8e5e78b4172e3dfc71b96dbc3d892084f856461318e`。
新包 SHA-256 与上方构建记录一致，`mods` 根目录仅一个 YH JAR。
未制作手工混合增量 JAR，未自动提交或暂存其他任务，未重启游戏。
新 KJS 文件和小写许可证资源已在整合包；模组效果、物品注册需完整重启生效，
该次部署要求联机两端同时更新到当时的协议 3；正式 0.38.0 航路整理后改为协议 4，随后节点诊断／报价修订改为协议 5。部署不表示实机验收完成；该 JAR 本身不含 DABR 手势规则，后续 KJS 消费者由整合包单独维护。
