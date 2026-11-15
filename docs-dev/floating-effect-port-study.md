# GensokyoLegacy 漂浮效果移植调研与实现记录

研究时间：2026-11-15。来源：`D:/IdeaProjects/GensokyoLegacy` 当前工作区，
HEAD `e46c262a1d013dedcedc775d8c935f46358ef812`。来源调研时只读 GL；后续实现已加入 YH，见下方状态。

排期：用户于 2026-11-15 确认纳入下个中版本 `HCDRS 0.38.0`，
与通用弹幕保护及 OP 节点一并规划。范围与完成标准见
[0.38.0 版本计划](../docs/0.38.0-danmaku-protection-and-floating-plan.md)。源码与 KJS 翅膀现已实现，尚未实机验收；交付边界见
[0.38.0 实现说明](danmaku-protection-and-floating-0.38.0.md)。

## 实际玩法

漂浮不是一个只清摔落距离的 buff，也不是创造飞行。

| 位置 | 已核实行为 |
| --- | --- |
| `content/effect/FloatingEffect.java` | 每 tick 清 `fallDistance`；具体运动不在此类 |
| `event/MixinHookHandlers.java#getGravity` | 离地且未潜行时，根据下方和视线前方碰撞距离修改当前重力 |
| 同类 `getFlyingSpeed` | 离地、未启用玩家创造飞行时，空中操纵加速度至少为 `getSpeed() * 0.3` |
| `mixin/LivingEntityMixin.java` | 在 `travel` 中包装 `getGravity()`，在 `getFrictionInfluencedSpeed` 中包装 `getFlyingSpeed()` |
| `event/GLClientEventHandlers.java#onPlayerTickPost` | 本地玩家按住跳跃且正在下落时，将竖直速度乘 0.8 |

等级使用 amplifier 从 0 起算：`h = 2 << min(3, amplifier)`，所以 I / II / III / IV+
对应约 2 / 4 / 8 / 16 格的距离目标，而非不断增加的升力或任意高度飞行。

每次检查从脚部向下射线 `2h`，再从眼部沿实体朝向射线 `2h`；使用
`Block.COLLIDER` 和 `Fluid.ANY`，取两个命中点到脚部的较小距离 `d`。
朝向包含俯仰；前方距离又是到脚部而非到眼部，因此不是严格的“离地 h 格”。

计算为 `g' = g * clamp((d-h)/h, -1, 1) + vy * 0.1`。
靠近地面或前方障碍时可得到负重力并回升，离得太远仍受正常重力下落，
竖直阻尼让它趋于目标距离。站地面时不自动起飞，先跳起 / 离地才生效。
潜行关闭此重力改写，免摔落 tick 仍在；跳跃只缓降，不是直接向上飞。

当前 GL 的获得渠道：

- 妖精魔酿 / 精炼妖精魔酿：6000 tick（5 分钟），分别 I / II。
- 妖精翅膀 / 冰之翅膀：持续刷新 40 tick 短效果，分别 I / II；脱下后自然到期。
- 妖精蛋糕：600 tick（30 秒），I。

翅膀的属性代价、胸甲 / Curios 双槽处理、⑨效果及魔酿系统是独立内容，
不是移植漂浮机制的前置依赖。

## YH 现状与版本差异

YH 的 `FairyEffect` 是妖精化：修改血量、近战、移速和 STG 属性。
`GeneralEventHandlers.onPlayerTick` 在“妖精化 + 翅膀”时调用 `FlyingToken.tickFlying`，
由后者管理 `mayfly`；其 `flyTravel` 还接管飞行位移与阻尼。
不能直接把 GL 漂浮替换进这个效果，否则会改变现有翅膀和创造飞行体验。

建议新增独立 `youkaishomecoming:floating`，先提供效果命令验证，保留旧效果与装备规则。
首期重点是玩家的近地 / 近障碍漂浮；不把效果升级为新的妖怪飞行 Goal。

已核对本地 Forge 1.20.1 patched sources：

- `LivingEntity.travel` 从 `ForgeMod.ENTITY_GRAVITY` 的 `AttributeInstance.getValue()`
  读取重力，不是 GL 1.21.1 使用的 `LivingEntity.getGravity()`。
- 同一个 `travel` 还读取 `SWIM_SPEED.getValue()`，不能无区分改写所有 getValue。
  可在限定重力读取位置的 mixin 内调用小型 helper，或用被包装实例身份精确筛选；
  保留原始重力值及原版缓降修饰，不改变全局属性或永久设置 NoGravity。
- `getFrictionInfluencedSpeed` 对 `getFlyingSpeed()` 的调用在 1.20.1 仍存在，可窄接入。
- 效果 tick 方法回移为 `void applyEffectTick` / `isDurationEffectTick`，
  `Math.clamp` 改用当前 Java 17 的工具；效果注册走现有 `RegistryEntry`，不引 NeoForge Holder。
- 图标可采用 GL 的 `textures/mob_effect/floating.png`（带来源说明），无需迁入翅膀模型。

## 移植时必须补齐的边界

1. **运动所有权**：死亡、乘骑、睡眠、战败、符卡限制移动时不介入；
   创造 / 旁观飞行、鞘翅、水中游泳、攀爬、悬浮效果和实际 NoGravity 路径优先。
   妖怪已有服务端飞行控制器时不叠加第二套升力。
2. **STG 与经典模式**：STG 战斗状态本身不是飞行授权，不应仅因入战就禁用或授予漂浮。
   经典模式会重写 jumping / shiftKeyDown，漂浮读取最终逻辑输入，不能把原始 Shift
   低速聚焦键再次当成下降键。已有符卡移动限制继续优先。
3. **自动躲避 pilot**：当前预测模型不含这套距离相关升力，`canUseFlight` 也不认识该 buff。
   首期在 pilot 实际接管速度期间让出漂浮；若以后允许它利用漂浮，须同步运动预测模型，
   不能仅把“有 floating”加入可自由飞行条件。
4. **服务端资格与客户端预测**：效果资格、等级、有效模式和联机检查由服务端认定；
   本地玩家执行共享公式做预测，不能在服务器对玩家额外积分一次位移。
   GL 的按跳跃缓降只在本地 PlayerTick 执行，普通步行时原版并不持续发送跳跃按下位，
   `ServerboundPlayerInputPacket` 在此版本主要由乘骑分支发送。
   若服务端也需要验证按住跳跃，新增只传逻辑输入的窄 C2S；不接受客户端提交速度或高度。
5. **原版飞行踢出**：1.20.1 `ServerGamePacketListenerImpl` 会对持续悬空累计约 80 tick。
   `allow-flight=false`、无 mayfly / 原版悬浮 / 鞘翅等豁免时，2–16 格悬浮存在误判风险。
   GL 当前可见代码没有相应玩家连接豁免。此为静态风险，未在 GL 实机重现。
   YH 应仅对服务端确认有效的漂浮动作窄放行该判定；不能全局开 allow-flight，
   也不能靠授予 mayfly 意外开启双空格自由飞行。
6. **地形与配置**：射线不应同步加载远处区块；遇未加载段保守回退正常重力。
   高度、等级上限、阻尼、空中操纵与跳跃缓降系数若可调，统一进入 `YHModConfig`，
   helper 不保留第二套默认值。落水 / 效果到期 / 重登不残留 NoGravity 或 mayfly。

## 最小工程范围与验收

新建 `FloatingEffect` 和局部 `FloatingMovement` helper；在现有效果注册、
LivingEntity effect mixin、客户端最终输入 / tick 路径以及窄的服务端飞行检查中接线。
如选择同步跳跃输入，再新增一类 C2S 并接现有网络注册。配置与中英文描述按 YH 流程维护，
中文从分片生成。首期不迁入整个魔酿 / 炼药系统，不改变现有琪露诺翅膀的能力。

窄回归重点：无 buff 行为不变、I / II 高度与阻尼、潜行下降 / 跳跃缓降、
实体墙 / 水面 / 坡面与未加载段、效果到期和战败优先级、pilot / 鞘翅 / 创造飞行交接。
联机还要实际用 `allow-flight=false` 服务器持续悬浮超过原版检查窗口，确认无误踢及异常位移。
本轮已实施效果、公式、输入 / 设置同步和窄的连接判定接线；公式检查通过。
以上真实地形、模式交接和联机持续悬浮仍待实机验收；未借此开启创造飞行权限。
