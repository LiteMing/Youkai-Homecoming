# YH 弹幕战全向飞行与镜头

本次合并基于 YH 0.42.2，尚未单独发布。客户端和服务端须使用同一构建。新增两种飞行消息追加在卡面绘制消息之后，既有网络消息顺序保持不变。符卡格式和存档无需转换。

## 操作与实机验收

先进入弹幕战，获得飞行能力并离地。在地面、战斗外和符卡接管位移期间分别复查，空战操控应让出控制权。

| 操作 | 预期 |
|---|---|
| 短按 F5 | 动态第三人称切换到第一人称。在其他预设下短按回到动态第三人称。退出战斗后原版 F5 恢复。 |
| 按住 F5 约 180 毫秒或拖动，再松开 | 中间为动态第三人称，下方为第一人称。上方为俯视，左侧为俯视加水平鼠标移动，右侧为追尾加竖屏鼠标移动。 |
| 俯视或追尾下按住中键 | 拖动调角度，滚轮调高度，WASD 平移镜头。双击中键重置当前预设。 |
| 动态镜头下抬头、低头后按 W／S | 启用俯仰飞行时前后移动跟随视线。A／D 保持水平，空格和 Shift 沿世界竖直方向移动。靠墙时检查镜头遮挡，攻击时检查准星和朝向。 |
| 弹幕战中移动 | 使用 YH 的三维全向飞行控制。地面、战斗外和符卡接管位移期间分别复查，空战操控应让出控制权。 |

建议分别在无附加模组、安装 OpenYSM、安装 Do a Barrel Roll 的环境下检查。第一人称可通过 Do a Barrel Roll 联动滚转。第三人称检查模型翻滚、镜头侧倾与 FOV 回落。滑翔姿态仅在渲染作用域和 OpenYSM 表现层使用，服务端不写入原版鞘翅飞行标记。

## 配置与集成

- 客户端的 `combat_flight_camera` 控制动态镜头、俯仰飞行、朝向、倾侧和视场角。通用配置的 `danmaku_battle.combatFlightSpeedMultiplier` 控制一期全向飞行速度。
- `YHStgClient.setCombatFlightCameraYield(source, true)` 让出镜头，结束接管后用同一来源传入 `false`。使用 `getCombatFlightCameraMode()`、`getCombatFlightRegime()`、`isCombatFlightRolling()` 和 `getCombatFlightRollDegrees()` 读取状态。
- `combatFlightPoweredGlideEnabled` 在当前整合包中关闭。YH 的 powered boost/roll 事件不参与默认战斗流程，整合包继续使用自己的 Booster 与 DABR 脚本。
- 开发时可通过 `-Pdabr_compat_jar=<本地 jar 路径>` 加载可选的 Do a Barrel Roll，发布包无需绑定开发机路径。

## 定向回归

JDK 17 下运行 `./gradlew.bat runToggleKeyChordTest runSpellCombatEntryTest runFlightControlTest`。自动检查覆盖按键时序、方向、轮盘、推进参数、战斗入口及飞行数学。画面、实际网络收发和完整战斗需要按上表实机验证。
