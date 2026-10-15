# [CRITICAL] 东方 STG 弹幕对决与符卡工坊独立化迁移架构规划

> **状态**：CRITICAL 架构决策与执行路线  
> **制定日期**：2026-10-15  
> **适用范围**：`Youkai-Homecoming-hd-stable` (HCDRS) 向独立 STG 核心模组解耦演进  
> **关联工程**：  
> - 当前分支：`D:\IdeaProjects\Youkai-Homecoming-hd-stable` (1.20.1 Forge/NeoForge)  
> - 上游新一代：`D:\IdeaProjects\GensokyoLegacy` (1.21.1 NeoForge / Java 21)

---

## 一、 背景与战略动因 (Strategic Drivers)

### 1. 模组定位与生态严重背离
* **上游演进方向**：  
  上游主线（Minecraft-LightLand）在 1.20.1 之后已全面转向新一代分叉模组 **`GensokyoLegacy`**（1.21.1 NeoForge）。其核心精力聚焦于**东方角色生活、居所与室内校验、RPG 任务对话树（Quest/Dialog/Trade）、宴会料理与世界生成**。
* **当前魔改分支（HCDRS）演进现状**：  
  当前分支在 840 个提交中，新增并演进出了 24 万+ 行关于**东方 STG 弹幕对战裁判机制（Life/Power/Bomb/Graze）、自律避弹 AI（Pilot）、高阶参数化 Mover、停靠式可视化编辑器（Dock UI）、实例化渲染 Shader、3D 伴飞**等高度专业化、工业级的硬核弹幕体系。
* **结构性矛盾**：  
  将一套完整的“STG 战斗规则引擎与符卡制作工作室”强行寄生在一个以“角色日常生活与世界探索”为主旨的模组中，不仅使得该分支与上游主干完全失去合并可能，更造成了严重的职责错位与维护泥潭。

### 2. 上游架构印证：弹幕引擎已被物理拆离
在 [`D:\IdeaProjects\GensokyoLegacy\libs`](file:///D:/IdeaProjects/GensokyoLegacy/libs) 中，上游作者已明确将底层能力独立抽离为：
* `fast_projectile_api-3.1.0.jar`
* `danmaku_api-3.0.5+7.jar`

这直接证实了原作者的架构意图：**底层投射物与弹幕库应当作为外部独立基础设施存在**。将我们在弹幕对战、AI 与编辑器上的成果作为**独立通用模组**（如 `Touhou STG Core` / `Danmaku Workshop`），与 `GensokyoLegacy` 平行并存，才是符合现代生态的正确路径。

---

## 二、 独立化可行性分析 (Feasibility)

1. **依赖层自洽**：直接以 `fast_projectile_api` 与 `danmaku_api` 为基底，继承现成的基础弹幕实体与投射物底层，无需从零造轮子。
2. **高内聚子系统**：当前分支的 `content/spell/`（动作系统、移动器数学、Dock 编辑器、Pilot 算法、实例化 Shader）代码高度自包含，与 YH 外部业务（食物、酒、村庄）几乎零耦合。
3. **实体通用化（Entity-Agnostic）**：通过 Capability (1.20) / Data Attachment (1.21)，STG 规则可挂载给任意 `LivingEntity`（玩家、女仆、GensokyoLegacy 角色、原版灾厄村民、假人），摆脱对特定怪物的强依赖。

---

## 三、 [CRITICAL] 必须避开的架构陷阱与深水区

### 1. 陷阱一：实体类代码硬编码侵入 (Entity Class Invasion)
* **历史教训**：在当前分支中，`YoukaiEntity` 与 `SmallFairyEntity` 被直接注入了 `DanmakuHolder`、YSM 信号、拍照检测、血条阶段等大量字段与方法，导致脱离 YH 原版实体即无法运行。
* **架构规范**：
  * 严禁在实体基类中硬写战斗业务。
  * 采用 **`ISTGCombatant` 接口 + 实体适配器（Entity Adapter）**。
  * 战斗状态（残机、灵力、擦弹、施法状态）全部通过 Attachment/Capability 统一管理。

### 2. 陷阱二：暴力 Mixin 与底层物理/姿势劫持 (Violent Mixins & Pose Hacks)
* **历史教训**：为了实现 Beaten 卧倒与坠落翻转，在 `PlayerMixin` 与 `LivingEntityMixin` 中强行篡改了 `Player.travel()`、`Pose.SWIMMING` 与 `getDimensions()`。这在多模组整合包（伴随动作模组、ParCool、第一人称或飞行模组）中极易产生幽灵碰撞箱和视角崩溃。
* **架构规范**：
  * **物理层保持克制**：受击定格/无法移动改用标准的属性修正或原版 Debuff（如 Slowness/Weakness/NoGravity 标记）。
  * **表现层纯粹隔离**：击倒卧倒仅作为客户端渲染投影或动画事件（通过 GeckoLib/YSM 播放 defeat clip），绝不污染服务端的真实物理碰撞箱。

### 3. 陷阱三：依赖蔓延与软硬耦合混淆 (Dependency Sprawl)
* **历史教训**：同时引入 OpenYSM、Exposure、TLM、KubeJS、LLMCore、Cloth-Config、YACL、Time Stop Clock 等，且核心类中存在交叉引用。
* **架构规范**：
  * 核心模组仅依赖：Minecraft、NeoForge/Forge、`danmaku_api`、`fast_projectile_api`。
  * 所有第三方模组支持全部移入 `compat.<modid>`，并严格使用安全弱反射或 SPI 接口隔离，确保“缺任何一个兼容模组都能无缝启动”。

### 4. 陷阱四：平台与版本代差妄图“双向合并”
* **历史教训**：1.20.1 Forge 与 1.21.1 NeoForge 在网络包（Custom Packet）、数据附着（Attachment）、Java 21 语法与 Registrate/DataGen 上有根本差异。
* **架构规范**：
  * **彻底放弃向 1.20.1 YH 主干合流的幻想**。
  * 独立模组应定位于现代平台（直接以 1.21.1 NeoForge 起步或采用标准分层架构），将当前 1.20.1 中的优秀算法资产“单向提取搬迁”。

---

## 四、 明确舍弃与降级裁撤清单 (Discard & Defer List)

为了保证模组的一致性、轻量化与统一性，剔除“一时兴起、半瓶子水”的多余工作量：

| 模块 / 系统 | 原有状态 | 决策 | 处置方案与替代路线 |
| :--- | :--- | :---: | :--- |
| **Spell Market (符卡在线市场)** | 包含嵌入式 HTTP 客户端、上传对话框、网络图像缓存、点赞系统（[`market/`](file:///D:/IdeaProjects/Youkai-Homecoming-hd-stable/src/main/java/dev/xkmc/youkaishomecoming/content/spell/market/)） | 🛑 **彻底剔除** | **原因**：维护在线 API 与外网请求极为沉重，偏离本地单机/联机对战主干。<br>**替代**：支持标准的本地 JSON 导入导出与剪贴板 Base64 分享。 |
| **内置角色超大 YSM 模型包** | 内置 3.4MB 蕾米莉亚模型及数万行复杂动画 JSON | 📦 **剥离为资源包/Addon** | **原因**：核心模组不应捆绑特定角色的私有资产。<br>**替代**：模组内仅保留通用的 `ModelPresentationAPI` 规范，蕾米莉亚模型作为官方演示 ResourcePack 独立分发。 |
| **Spell Certification (资质认证体系)** | 包含专属认证实体、竞技场校验、凭证网络（[`certification/`](file:///D:/IdeaProjects/Youkai-Homecoming-hd-stable/src/main/java/dev/xkmc/youkaishomecoming/content/spell/certification/)） | ⚠️ **初期降级剔除** | **原因**：玩法过于特化，与通用对决脱节。<br>**替代**：只保留核心的 `SpellAnalyzer`（检查弹幕预算、是否越界超载），供对战时安全检查。 |
| **Exposure 照相机消除弹幕硬编码** | 在实体与弹幕中侵入相机视锥计算与快门擦弹 | ⚠️ **降级为可选兼容** | **原因**：文花帖式拍照玩法属于边缘特化，不应侵入核心弹幕循环。<br>**替代**：如有需要，后续以独立的 Exposure 扩展形式存在。 |
| **LLMCore 运行时生成桥** | 在游戏生命周期内嵌入大模型协议通信与 Agent 状态 | 🛠️ **降级为外部开发工具** | **原因**：AI 辅助设计属于创作者工具，常驻客户端/服务端徒增依赖。<br>**替代**：保留已验证的 Prompt 模板与 Python 转换脚本，作为独立工具链运行。 |
| **侵入式 Beaten 物理摔倒** | 强制修改游泳姿势、压缩碰撞箱、全局覆写 travel | 🔄 **重构为纯表现层特效** | **原因**：极易与动作/视角模组冲突。<br>**替代**：采用纯客户端渲染/动画事件 + 常规无碰撞物理处理。 |

---

## 五、 目标独立模组架构蓝图 (MVP Architecture)

```mermaid
flowchart TD
    subgraph Layer0 ["底层依赖层 (Upstream Infrastructure)"]
        FPA["fast_projectile_api (高速投射物核心)"]
        DMA["danmaku_api (基础子弹 / 激光 / 基础 Mover)"]
    end

    subgraph Layer1 ["独立对战核心 (Touhou STG Core)"]
        CombatRule["STG 规则裁判系统\n- 残机 / 灵力 / Bomb / Graze\n- 阶段流转 (Non-Spell -> Spellcard -> Timeout)\n- 弹幕预算与安全死亡模式 (DanmakuDeathMode)"]
        MoverMath["高阶数学与空间系统\n- 参数化轨迹 (Mover Expressions)\n- 空间几何变换与反弹反射 (Bounce Surface)"]
        PilotAI["自律避弹 AI 与伴飞 (Pilot & Companion)\n- APF 人工势场避弹\n- 轨迹威胁预测 (Predict & Threat)\n- 3D 伴飞与编队算法"]
        Studio["符卡工坊与编辑器 (Danmaku Studio)\n- 停靠式 UI 面板 (Dock Editor)\n- 实时 3D 虚拟预览 (Virtual Holder)\n- 实例化着色器渲染 (Instanced Shader)"]
    end

    subgraph Layer2 ["模组生态适配层 (Optional Integrations)"]
        GL_Compat["GensokyoLegacy 适配器\n(为 GL 角色注入符卡与对决 AI)"]
        TLM_Compat["Touhou Little Maid 适配器\n(女仆伴飞对战与自律避弹)"]
        OYSM_Compat["OpenYSM 适配器\n(符卡特写、立绘与演出委派)"]
        KJS_Compat["KubeJS 适配器\n(开放对战事件与弹幕编写脚本)"]
    end

    Layer0 --> Layer1
    Layer1 -.-> Layer2
```

---

## 六、 实施与收尾行动路线

### 阶段一：当前分支收尾封板 (Freeze & Archive)
1. **工作区整洁与提测**：完成当前正在进行的 `DanmakuDeathMode`、`VirtualDanmakuHolder` 等未尽微调，确保当前分支编译及自动化测试通过。
2. **打标归档**：在当前 `Youkai-Homecoming-hd-stable` 打出 Release Tag（如 `HCDRS-0.36.0-legacy-final`），正式标记为 1.20.1 时代的完整功能封板。

### 阶段二：独立模组工程初始化
1. **新建纯净工程**：
   * 采用 NeoForge 1.21.1（与 `GensokyoLegacy` 统一版本环境）或严谨的 Common 抽象架构。
   * 引入 `danmaku_api` 与 `fast_projectile_api` 作为基底。
2. **核心资产单向迁徙**：
   * 迁移 `content/spell/preview`（工坊与 Shader）。
   * 迁移 `content/spell/action`、`mover`、`definition`、`runtime`（弹幕数学与执行引擎）。
   * 迁移 `content/spell/pilot`（避弹算法与 3D 伴飞）。
   * 建立基于 Attachment 的全新 `STGCombatCapability`，彻底摆脱旧实体束缚。
3. **隔离接入扩展**：
   * 分别为 `GensokyoLegacy` 和 `TouhouLittleMaid` 提供松耦合的战斗桥接组件。
