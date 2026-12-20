# 符卡类型与特殊符卡设计方案

## 文档状态

本文档记录 `last_spell`（终符）、`timeout_spell`（时符）和
`non_spell`（非符）的已确认语义，作为后续实现与评审的设计契约。本文档只定义类型边界和
跨系统约束；非符的具体示范 JSON、节点白名单和数值预算待后续补充。

复刻玩法的总体流程见 [`plan-spell-replica.md`](plan-spell-replica.md)。本文件对复刻行为的
补充规则优先于该文档中相应的类型假设。

## 1. 共同模型

### 1.1 类型是一等符卡属性

符卡类型不是 Minecraft 普通附魔，也不是可由普通玩家任意插入的 `on_enter` 动作。建议在
符卡定义的 item form 中增加显式字段：

```json
{
  "item_form": {
    "card_type": "normal"
  }
}
```

缺省值为 `normal`，旧 JSON 必须保持兼容。候选值：

```text
normal | last_spell | timeout_spell | non_spell
```

类型必须参与定义的 canonical bundle/hash。认证报价、认证控制器、证书和正式施放都读取同一
类型，不能只依赖物品 NBT 中的缓存字段。物品 NBT 可以投影类型以便客户端显示，但服务端定义
和认证快照才是权威。

类型在认证前确定，认证后冻结。已认证的普通符卡不能通过修改 NBT 或 Raw JSON 临时变成
时符/终符；需要另存为新的未认证草稿并重新认证。

### 1.2 权限与配置

- 类型策略、Tier 预算、节点许可和 B/XP 倍率由服务端配置/KubeJS 提供，禁止在 Editor 或
  客户端复制第二套判定。
- 普通玩家在 Editor 只能查看类型；OP 或服务器脚本才可设置类型。Raw JSON 提交也必须经过
  服务端权限和策略校验。
- 认证开始时应冻结本次报价所使用的类型规则和有效费用，避免配置热更造成 UI、证书和实际
  扣费不一致。
- 新增可调数值（倍率、冷却、非符预算等）全部进入 `YHModConfig` 或 KJS 策略，不在实体和
  渲染器中放第二份默认值。

## 2. 终符（`last_spell`）

### 2.1 使用条件

- 只能在真实弹幕战中主动使用；非弹幕战直接拒绝，不存在普通场景下消耗经验的备用入口。
- 每名玩家每场弹幕战最多成功启用一次。这个状态属于服务端战斗状态，不能只放在物品 NBT 或
  客户端冷却栏。
- 当前没有正在释放的符卡时才能启用。
- 即使玩家为 `0 LIFE / 0 BOMB`，仍允许这一次主动启用。

### 2.2 资源与结束语义

终符启用成功后，服务端立即把玩家资源强制设为 `0 BOMB / 0 LIFE`，防止终符期间或结束后
出现与“终符”定义不符的额外资源。该写入必须是服务端权威操作并同步客户端 HUD。

终符拥有独立冷却，默认值和单位由配置决定。冷却属于玩家战斗状态，跨物品实例共享；换一张
终符不能绕过冷却。冷却何时开始（启用时或结束时）必须在实现中固定并写测试，建议以成功启用
时开始，避免异常结束反复触发。

结束原因必须显式区分：

| 结束原因 | 结果 |
|---|---|
| `TIMEOUT` | 进入完整 `beaten` 流程 |
| `SPELL_BREAK` | 进入完整 `beaten` 流程 |
| `PLAYER_CANCEL`（主动 Shift+右键） | 结束符卡但不进入 `beaten`；本场仍记为已使用 |
| `EXTERNAL_ABORT`（离线、服务器清理等） | 清理运行时，不重复触发 `beaten` |

因此代理实体和战斗控制器需要使用明确的 `SpellEndReason`，不能用一个布尔值推断是否击破。

## 3. 时符（`timeout_spell`）

### 3.1 认证与实战

- 新认证按 `on_timeout` 顺序累加时长和血量，每个生存段都必须有正时长。最后一段走完后，仍要检查当帧的中弹，再决定能否发证。普通符沿 `on_break` 报价并允许无时限击破。
- 弹幕战中，已认证时符到时、主动取消或被击破时，先按证书 UUID 禁用本卡，再额外扣 **1 BOMB**。余额不足时扣至零，LIFE 保持不变。余额为零也会锁卡。同一次结束只结算一次，本场结束后解除禁用。
- 战斗外结束、退出战斗或系统清理代理不收这笔结束费用。普通符和终符保留各自的击破与结束规则。

### 3.2 消耗

- 施放时仍按当前配置付费。战内默认 BOMB 倍率为 `0.25`，正费用最低 1 BOMB。战外默认经验倍率为 `1.0`。时符没有独立冷却。
- 结束时的 1 BOMB 与施放费分开结算。例如按最低战内费用，初始 2 BOMB 的玩家施放后剩 1 BOMB，到时剩 0 BOMB，本场不能再次施放这张卡。认证试炼的报名费和可选发行费另算。
- 认证后的类型由冻结定义决定。旧证沿用发行时的时长和费用，不按新版路线重新报价。

## 4. 非符（`non_spell`）

### 4.1 已确认边界

- 不需要认证，可直接作为非符使用。
- 不提供符卡无敌或符卡血量功能；包含 `set_spell_health` 等符卡展示/生命专用节点时必须由
  服务端拒绝或在保存前给出明确错误。
- 禁止符卡展示相关节点，至少包括 `show_spell_title`、`set_spell_circle` 及同类认证/展示
  能力。弹幕的 `on_expiry`、`on_trail` 回调也禁止。
- `on_hit_entity` 与 `on_hit_block` 只允许反馈动作：`play_sound`、`camera_shake`、`noop`，
  以及只包含这些动作的 `conditional`/`sequence` 包装。回调不能发射弹幕、修改变量、执行
  命令、传送、切换阶段或改变其他战斗状态。
- 有碰撞回调的非符只能使用 `discard` 或 `expire`；`continue` 和反弹路径保留给普通符卡，
  以免通过持续碰撞放大回调次数。
- 不消耗 B 或经验。
- 非符虽然使用符卡基底承载，但类型语义上不是“符卡/Bomb”。在认证战斗中启用、关闭或持续
  运行非符，不得触发 No-Bomb/No-Hit（NBNH）失败；非符发射的玩家侧弹幕仍作为普通攻击
  正常参与伤害和碰撞。
- 弹幕战中可以开启/关闭，同一玩家同时只能有一个非符运行时；启用另一个非符时先清理旧的，
  再次启用当前非符则关闭它。是否允许在非弹幕战切换由后续示范和测试确定，不能凭客户端按钮
  绕过服务端条件。
- 非符不参与复刻：复刻底片不能以 `non_spell` 作为来源生成副本，非符也不需要提供被复刻的
  入口。

### 4.2 认证 NBNH 边界

认证系统必须按服务端权威的符卡类型区分攻击来源，不能仅因物品是 `DynamicSpellItem` 或使用了
符卡基底就把非符判定为 Bomb。非符启用路径不得调用认证战的符卡/Bomb 使用失败入口；非符
弹幕也不得被登记为认证敌机对认证者的 No-Hit 接触。

这项豁免只排除“非符自身导致的 NBNH 失败”，不赋予认证者无敌：认证敌机的有效弹幕在非符
运行期间命中认证者时，仍然必须照常触发 No-Hit 失败。普通伤害、碰撞、弹幕战 LIFE 和
`beaten` 规则也不因非符而关闭。

### 4.3 性能与能力

非符使用独立的 analyzer profile：可用节点范围更窄、节点数量和认证上限更低，并且 Tier 对
预算的缩放比普通符卡更严格，并使用独立的 `nonSpellMaxHookExecutions` 碰撞反馈预算（默认
100000 次分析窗口内执行）。主体弹幕仍受非符的单刻数量、寿命、速度、原点和总性能预算限制；
未知节点继续 fail-closed。声音音量、镜头强度、时长和半径由服务端反馈汇聚器再次限幅。

## 5. EX 灵气与 EX 特性

### 5.1 获取与合成

EX 灵气不是第四种互斥符卡类型，而是可以附加在类型之上的独立特性。默认通过隐藏成就发放：

```text
收集全部默认注册的预设符卡（排除 DynamicSpellItem 和 CustomSpellItem）
→ 完成隐藏成就
→ 奖励 1 个 EX 灵气
```

“默认注册”以服务端 `SpellRegistry` 的 builtin/default 集合为准，不把运行时 KJS、市场、玩家
复刻或 `DynamicSpellItem`/`CustomSpellItem` 加入收集要求。默认 advancement 和奖励 loot table
提供稳定 ID；KJS 可以修改条件、数量或增加其他来源。

EX 灵气作为一次性材料参与类型转换：

```text
Tier N 未认证符卡基底 + EX 灵气
→ Tier N、未认证、带 ex_spell 特性的符卡基底
```

转换不改变 Tier、预算或节点内容，也不能绕过认证。已认证成品不能通过 NBT 或配方直接追加
EX 特性；必须先回到未认证草稿并重新认证。EX 灵气默认允许交易，成就只负责提供默认获取
来源，服务器可通过 KJS 增加或限制来源。

### 5.2 实战语义

带 `ex_spell` 特性的符卡只免疫**玩家符卡弹幕对该符卡自身符卡血量的伤害**。它不保护玩家
本体 LIFE，不提供全局无敌，也不免疫近战、环境、原版攻击或其他非符卡伤害。免疫判断必须
使用服务端权威的伤害来源分类，不能从 projectile owner 或客户端标记推断。

EX 特性与 `last_spell`、`timeout_spell`、`normal` 的组合是否全部开放由 KJS 能力策略决定；
`non_spell + ex_spell` 默认禁止，因为非符没有符卡血量语义。EX 特性不改变认证 NBNH 规则，
也不要求把 NBNH 判定从认证战搬到所有普通对战中。

### 5.3 成就稳定性

隐藏成就的完成进度由原版 advancement 持久化。未来新增默认预设符卡时，新世界会自动获得
扩展后的收集条件；已经完成成就的玩家不因注册表扩展而撤销进度。交易获得的 EX 灵气可以正常
使用，不要求使用者本人重新完成收集成就。

## 6. 复刻与类型的关系

复刻的目标是最大化节点和行为还原度，而不是生成一个“简化版”弹幕。达到 100% 时，服务端
应尽可能复制来源符卡的 phases、actions、hooks、变量和生命计划，使用深复制/Codec 路径，
重写根 ID 和 phase 引用以形成玩家自己的草稿。

复刻产物仍然必须满足以下边界：

1. 新物品是 Tier 1、未认证、独立的新草稿，不继承原卡证书、完成状态、费用、OP 权限、冷却
   或原始 `spell_id`。
2. 来源类型不自动继承。默认生成 `normal` 草稿；`non_spell` 不可复刻。特殊类型只能由
   OP Editor、KJS 或明确的服务器配方授予，并需要重新认证。
3. 原卡中的实验性/OP-only 节点应原样保留在草稿中以便玩家修缮，但认证分析器仍按当前策略
   拒绝不具备权限的节点；拍照不能绕过 `OP_ONLY` 限制。
4. 复制失败（来源快照不可用、节点不可解码等）不得静默生成空卡。底片应保留为完成状态并给
   出服务端可诊断的失败原因，或在绑定阶段拒绝不可恢复的来源。

## 7. 服务端状态与测试契约

类型相关状态必须由服务端持有：

- 终符：本场已使用标记、独立冷却、结束原因、资源归零结果；
- 时符的生存路线、施放费用、结束原因、BOMB 余额和本场禁用的证书 UUID。
- 非符：当前唯一运行时和开关状态；
- EX：是否持有 `ex_spell` 特性、来源/消耗记录、仅对符卡血量生效的伤害分类；
- 复刻：来源绑定、进度、来源类型排除和完成转换结果。

建议至少覆盖以下回归用例：

```text
LAST_SPELL_REJECTED_OUTSIDE_DANMAKU_BATTLE
LAST_SPELL_CAN_START_AT_ZERO_LIFE_ZERO_BOMB
LAST_SPELL_FORCES_ZERO_LIFE_ZERO_BOMB
LAST_SPELL_HAS_PLAYER_SHARED_COOLDOWN
LAST_SPELL_CANCEL_DOES_NOT_ENTER_BEATEN
LAST_SPELL_TIMEOUT_OR_BREAK_ENTERS_BEATEN
TIMEOUT_SPELL_CERTIFIES_ON_TIMEOUT
TIMEOUT_SPELL_END_SPENDS_ONE_BOMB_AND_LOCKS_THIS_CARD_ONCE
TIMEOUT_SPELL_END_PRESERVES_LIFE_EVEN_WITHOUT_BOMBS
TIMEOUT_SPELL_EXTERNAL_CLEANUP_HAS_NO_PENALTY
TIMEOUT_SPELL_HAS_NO_INDEPENDENT_COOLDOWN
TIMEOUT_SPELL_B_COST_RESPECTS_MULTIPLIER_AND_MINIMUM
NON_SPELL_SKIPS_CERTIFICATION_AND_RESOURCE_COST
NON_SPELL_REJECTS_SPELL_HEALTH_AND_PRESENTATION_NODES
NON_SPELL_IS_SINGLE_ACTIVE_RUNTIME_PER_PLAYER
NON_SPELL_CAST_IS_NOT_CERTIFICATION_BOMB_USE
NON_SPELL_PROJECTILES_DO_NOT_CREATE_CERTIFICATION_NO_HIT_CONTACT
CERTIFICATION_ENEMY_HIT_STILL_FAILS_WHILE_NON_SPELL_IS_ACTIVE
NON_SPELL_IS_NOT_REPLICABLE
EX_AURA_ADVANCEMENT_COUNTS_BUILTIN_PRESETS_ONLY
EX_AURA_EXCLUDES_DYNAMIC_AND_CUSTOM_SPELLS
EX_AURA_CONVERSION_PRESERVES_TIER_AND_REQUIRES_CERTIFICATION
EX_SPELL_IGNORES_PLAYER_SPELL_DAMAGE_TO_SPELL_HEALTH
EX_SPELL_DOES_NOT_PROTECT_PLAYER_LIFE
EX_SPELL_DOES_NOT_IGNORE_NON_SPELL_CARD_DAMAGE_RULES
REPLICA_PRESERVES_MAXIMUM_NODE_FIDELITY
REPLICA_REMAINS_TIER1_UNCERTIFIED_DRAFT
REPLICA_SPECIAL_TYPE_REQUIRES_EXPLICIT_GRANT
```

实机验收仍是必要条件：终符的资源归零与结束相位、时符的取消/超时结算、非符唯一运行时和
复刻完成后的草稿转换都必须在服务端日志和客户端 HUD 中分别核对。客户端只能显示服务端投影，
不能本地决定类型、费用、冷却或 `beaten` 状态。

## 8. 后续实现顺序

1. 增加 `SpellCardType` 与 Codec/定义 hash 接线，完成旧 JSON 兼容。
2. 将类型规则接入认证报价、证书和正式施放；先落地终符资源/冷却和时符 timeout 结算。
3. 增加非符 analyzer profile、节点白名单和单运行时约束；待用户提供示范 JSON 后确定具体列表。
4. 增加 EX 灵气物品、默认收集成就/奖励和 EX 伤害分类；接入类型转换配方。
5. 将类型权限接入 Editor/KJS，普通玩家只读，OP/脚本可设置。
6. 按本文件更新复刻完成转换，保留最大节点还原度并明确排除非符。
7. 补齐服务端单测、存档/重连测试和实机验收，再决定版本号与拆分提交。

## 9. 认证重构与存档兼容（2026-12-15）

| 审查项 | 服务端规则 |
|---|---|
| 01 重复发行 | 定义和依赖按哈希共享，每张成品按独立 UUID 发行。同一作者重发或不同作者认证相同内容都保留旧证。 |
| 02 领取 | 完整成品包含卡面标识、类型、EX、品阶、预算和颜色。悬浮展示不存盘，拾取、登录与命令共用一次领取。背包满时保留待领。 |
| 03 中止 | 准备和实战期间的中止按配置退款、退稿。默认收据为 5 级时，按 50% 向下取整退 2 级。重复移除和重入回调不会再次结算。 |
| 04 发证 | 定义、发行记录和待领物品写入后才发布成功。系统失败退稿并全额退有收据的款项。展示生成失败时仍可领取。 |
| 05 报价 | 新证按卡种选择成功路线，时符规则见第 3 节。 |
| 06 换段 | 普通玩家只可按冻结计划执行匹配的完成分支。任意切阶段、任意换符仍受原权限约束。拒绝的转场不能算通关。 |
| 07 隔离 | 准备期和实战期单独标记试炼战斗。实战期只允许作者与本场目标之间的弹幕接触。第三方不能帮打、替挡或摄影消弹。 |
| 08 代理 | 先确认代理成功加入世界，再付款和建立会话。失败移除代理，按收据退款。冷却、绑定、终符代价和物品消耗只在成功后提交。 |

### 报价与结算

YH 沿用 Forge 的 `CompoundTag` 付款预览。服务端下发报名、可选发行、战内与战外施放的支付器 ID、金额、说明和退款比例。界面显示退款比例，结算时按实付收据向下取整。报价超过 1200 个服务端 tick 后失效。

YH 保存的是报价的费用单位，付款时选择支付器，结算时读取退款比例。服主调整支付器或退款比例前宜先结束在途试炼，再让玩家重新询价。东方幻想弹幕（GD）单独使用网络协议 v2，缓存报名、发行的支付器报价与退款比例。GD 客户端、服务端需同步升级。

询价免费。`certification.startCostUnits` 默认 100，`startPaymentProvider` 默认经验，报名扣 5 级。配置为 0 时内置支付器返回零额收据，余额不变。`issueFeeEnabled` 默认关闭，开启后通关发证还要按成品费用单位通过报名支付器的发行上下文另付一次。

成品基础费用从 100 单位起，时长超过 100 tick 的部分每满或不足 20 tick 加 20 单位，再加超出免费额度的节点费。时符制证时计入经验倍率，正费用最低 20 单位。战外直接使用证书金额。战内时符按证书金额乘以当前 BOMB 倍率与经验倍率之比，向上取整，正费用最低 100 单位。内置支付器把每 20 单位向上折成 1 级经验或 0.2 BOMB。

| 卡种和配置 | 证书单位 | 战内施放 | 战外施放 |
|---|---:|---:|---:|
| 普通符，基础 100 | 100 | 1 BOMB | 5 级 |
| 普通符，另加 1 单位节点费 | 101 | 1.2 BOMB | 6 级 |
| 时符，默认倍率，200 tick | 200 | 1 BOMB | 10 级 |
| 时符，默认倍率，480 tick | 480 | 1.2 BOMB | 24 级 |
| 时符，基础 100，经验倍率 2，BOMB 倍率 3 | 200 | 3 BOMB | 10 级 |
| 终符 | 仅用于核算发行费 | 清空剩余 LIFE 和 BOMB | 不可用 |

- 时符结束代价另算，见第 3 节。施放预览按询价时的配置计算，未来施放仍走当时的服务端规则。询价不触发 `spellPayment`。KubeJS 可在实际付款时替换支付器、改价或接管，接管方负责没有原生收据的退款。
- `youkaishomecoming:points` 每 10 个费用单位向上折成 1 个擦弹进度点。报名 100 单位扣 10 点，`getPointsRaw` 减少 10，`getPoints` 减少 0.10。进度满 100 会结算碎片，通常只能持有 0–99 点。单笔超过 99 点无法支付。退款按相同原始单位加回，跨过 100 时照常结算碎片。
- 服务器选用点数支付器时，正常退战、切换维度和退出登录会保留未满一轮的进度点。其他支付配置仍按原规则清空进度。中弹战败会重置战斗资源，认证先完成该重置再退还报名费，战败本身造成的资源变化与退款分开计算。
- 普通失败、断线和手动中止按实付报名收据乘 `refundOnFailure`，在支付器单位内向下取整。默认 50% 时，5 级退 2 级，1 BOMB 的 5 个内部单位退 2 个，即 0.4 BOMB。系统错误或运行上限中止全退。重复移除、断线和同步回调只结算一次。退款沿用原交易 ID 和附加数据，若支付器抛错，按日志中的交易 ID 核账后再补款。

### 升级、备份与回退

升级前备份整个世界和玩家数据。保留 `youkaishomecoming_certified_spells/` 和 `youkaishomecoming_pending_rewards/` 两个目录，连同玩家背包一起恢复。旧版本读不懂新发行记录，直接换回旧 jar 不能回退新证。

- 兼容无版本字段的单定义旧证（v0）和按击破路线计算的旧证（v1）。v2 根据卡种选择成功路线。校验 UUID、内容哈希、时长、费用和当前权限，拒绝未知计划版本。历史补领卡即使带有 `single_use` 也可重复施放。
- `<hash>.json` 中的旧内嵌证书继续可读。新记录在 `issues/<uuid>.json`，其中的 `stack` 保存压缩后的完整物品数据。领取后保留证书，移除 `stack`。退还草稿不签发证书。`<owner>/<uuid>` 只用于查找待领项。
- 新 PNG 按图片内容的 SHA-256 存储。旧卡未指定独立卡面时仍读取定义哈希对应的 PNG。只有旧哈希列表的奖励只能按原证重建，无法恢复当初未保存的随机颜色或独立画作。被旧版覆盖的证书、卡面以及遗留的世界掉落需要从备份人工核对。
- 登录时自动导入旧待领哈希列表。未能对应到原作者和原证的哈希会保留。管理命令 `/yhdev certification claim <玩家>` 每次最多交付一件，请先确保背包有空位。
- 退稿写入世界失败时，优先直接放回背包。背包已满则将完整草稿暂存到玩家 `PlayerPersisted` 数据，腾出空位后重登或用领取命令取回。此路径沿用玩家存档的保存时机。
- 发行和领取优先使用同目录原子替换，文件系统不支持时退回普通替换。玩家存档和发行文件不具备跨文件断电事务。

### 排练与验证

透视 viewport 的 `BindTgt` 将目标绑定到摄像头。WASD 平移，空格和左 Shift 升降。暂停、单步、选段和慢放都在本地进行，排练不生成服务端试炼实体，不收费、不发证。

- `./gradlew.bat runCertificationRuntimeTest` 在无游戏实例的环境下验证真实 Codec、换段和计时、旧证校验、物品保存与领取、代理支付顺序、试炼隔离和预览时钟。
- `./gradlew.bat runSpellDraftDiagnosticsTest runSpellCombatEntryTest` 检查服务端付款预览、点数实扣与退回、选卡和战内结束代价。相邻的东方幻想弹幕仓库可运行 `python -B tools/check_certification_settlement.py ../Youkai-Homecoming-hd-stable` 对本仓库启动和结算方法注入异常与重入。
- 摄影开发选项见 [Exposure 审查](../docs-dev/exposure-1.9-upgrade-audit.md)。实机须核对相机消弹的试炼隔离和可选依赖缺失时的行为。

发布前在旧世界副本里用原卡和重发卡各施放一次，满背包退稿后重登和重启补领。双客户端检查准备期、实战期、末帧中弹、摄影与战斗结束后的解锁。静态检查和无界面回归不能替代这些实机步骤。

## 10. 魔理沙内置符卡迁移

在自定义符卡编辑器复制魔理沙的内置定义，展开 `on_tick` 即可修改选招、冷却、四条轨道和镜像发射器。弹幕统一使用 `fire_danmaku`，轨道向量提供起点和初速度，黑洞加速由 `acceleration` Mover 读取 `acc`。旧 `marisa_pattern` 仍可读取。

单段与多段曲线共用算法贝塞尔，旋转轨道可选平面。朝向直接在运动参数中设置。示例和迁移范围见 [弹道与朝向](marisa-action-tracks.md#让弹体向前绕圈并向外扩张)。


YH 保留 `touhou_little_maid:kirisame_marisa` 和 `/main`。入场沿用现有血量。旧存档中的 `MarisaPatterns` 继续用原计时器走完在途招式，后续选招走新轨道。`useLegacySpellCards` 仍可切换到旧 Java 版本。

参见[魔理沙轨道的编辑与验收](marisa-action-tracks.md)，包括前进螺旋、单段与多段自动贝塞尔的填写示例，以及认证限制、旧存档恢复和逐 tick 对照方法。
