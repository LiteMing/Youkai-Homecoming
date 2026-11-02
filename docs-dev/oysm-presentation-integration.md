# OYSM 实体表现集成（HCDRS 0.37.0 / OYSM HCD 0.6.0）

模型绑定和通用 preset、动画、参数请求由 OYSM 独占。YH 只注册资产、默认模型、业务信号和客户端表现 provider；CChat 无需引用 YH 实体类或表现状态。

```js
const Binding = Java.loadClass('rip.ysm.api.entity.EntityModelBindingAPI')
const Presentation = Java.loadClass('rip.ysm.api.entity.EntityPresentationAPI')
Binding.set(entity, 'TUMC/东方Project/「博丽灵梦」.ysm/main', '')
const catalog = JSON.parse(String(Presentation.catalogJson(entity)))
const preset = catalog.presets.find(value => value.id === requestedId)
if (preset) Presentation.applyPresetOwned(entity, preset.id, -1, requestOwner)
// 请求退出时只释放其仍持有的动画/参数。
Presentation.releaseOwned(entity, requestOwner)
```

目标可以是任何 Minecraft Entity。玩家模型由原生 capability 保存，其余实体由 OYSM 的绑定保存。所有修改必须发生于服务端线程；请求随追踪同步，并保存于 OYSM 的实体状态。API 查询目录使用目标当前模型，不允许调用方另猜一个模型。

客户端使用 `EntityPresentationClientAPI.registerHostRenderer` 声明真正执行模型委托的渲染器，而不是按实体基类独占渲染。通用妖怪、灵梦、琪露诺、露米娅和 Shooter 渲染器先画法阵，再调用 OYSM；成功后停止原生模型绘制，未加载时回退。其他实际渲染器（包括小妖精的 TLM 渲染器）继续由 OYSM 通用绑定入口接管。这样替换角色渲染器不会因实体类型声明丢失 OYSM 接管机会。

模型必须包含入口：main、arm、arrow、trident 或 vehicle/实体类型。玩家使用 main 原生渲染。preset ID 以目录返回值为准；YH 来源使用 `youkaishomecoming:xxx`，editor 新建使用 `editor:xxx`，没有命名空间改写。

`ticks=-1` 沿用定义；`0` 保持到释放；正数为 tick。纯参数 preset 保留当前动画，未提及的参数保留。请求只对其提交时的模型入口有效；更换模型不会让旧参数污染新模型。有限请求按游戏绝对时钟到期，区块重载不重新计时。

统一命令示例（Tab 会为字符串参数加引号）：

```text
/ysm set model @e[type=youkaishomecoming:shrine_maiden,limit=1,sort=nearest] "TUMC/东方Project/「博丽灵梦」.ysm/main"
/ysm set preset @e[type=minecraft:zombie,limit=1,sort=nearest] "editor:happy" 100
/ysm set animation @e[type=youkaishomecoming:shrine_maiden,limit=1,sort=nearest] "ISS:cast" 40
/ysm clear presentation @e[limit=1,sort=nearest]
/ysm state @e[limit=1,sort=nearest]
/openysm editor
```

旧 YH 通用 API、命令和存档读取已经删除。真实游戏渲染、重启持久化、双客户端同步与 beaten 三相位仍需实机验收；构建/契约通过不能替代画面验收。

0.37.0 删除 YH 的 DEFAULT_EXPRESSIONS、hint 猜测链、preset 读取/层合成和独立符卡动作包。YH 只登记 owner.key 信号描述并提供状态/事件快照，具体模型应使用什么动画由 OYSM 显式绑定决定；没有绑定不会猜 angry、attacked、extraN。

YH 提供通用 lockAnimation/resting 视觉约束表达受保护相位，不把内部相位枚举交给 OYSM。原生移动、真实受伤和真实飞行继续读取实体状态；不以 aggressive 伪造飞行。不改变物理、AI 或碰撞。

符卡 ysm_render 动作和初始 YsmRenderConfig 的字段从 hint 一次切换为 clip，只接受一个精确动画名（如 ISS:cast）。配置上限改为 model_presentation.clipMaxTicks。旧字段、别名、组合 token 和启动迁移均不保留；实际资源须显式更新。

符卡动作通过 playTransientOwned 提交，YH 只管理施法者、runtime 和 owner 的对应生命周期，结束时 releaseOwned；不新增同步包或 OYSM 请求副本。临时动作任何保存都不落盘，避免区块重载复活。CChat 的 applyPresetOwned / releaseOwned 和 SCRIPT 持久化不变。

符卡场景预览通过 OYSM previewSignals 显式提供模拟时钟；离开时 forgetPreview。它和原生预设面板共享同一解析器，无 YH 侧候选动画选择器。原生通用槽测试不自动模拟 YH 战败业务约束。
