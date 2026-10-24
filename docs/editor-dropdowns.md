# 原生符卡编辑器下拉菜单归一化

## 调查结果与实施范围

| 入口 | 现有实现 | 统一后 |
| --- | --- | --- |
| 属性栏枚举、弹形、固定/动态字符串 | ActionEditorPanel.DropdownOverlay | 共用选择器，有序平面选项 |
| 发射符卡、强制切符、超时/击破切符与阶段 | ActionEditorPanel.addChoiceRow | 共用资源目录，按 ID 筛选、定位当前值 |
| YSM 模型/动画、Shooter 法阵 | EditorCatalogPicker | 保留目录、main 默认选择和子模型展开语义 |
| 属性栏声音、图片、纹理等显式下拉 | 字符串补全弹层 | 共用选择器；多值列表保留追加语义 |
| 控制栏符卡 | EditorCatalogPicker | 共用目录选择器 |
| 控制栏速度、AI、范围、标记、状态、聚焦、复位 | ActionMenuOverlay | 共用有序选项，保留禁用状态 |
| 控制栏删除确认 | ConfirmOverlay | 共用选项，默认定位取消 |
| 魔法阵编辑页资源与删除确认 | DropdownOverlay / DeleteConfirm | 共用目录/有序选项 |
| 顶栏更多 | 手写绘制与命中判定 | 共用有序选项与输入路由 |
| 上传弹窗来源与角色 | DropdownState | 共用选项，保留别名筛选与来源约束 |

## 共同交互契约

- 复用 EditorCatalogPicker 与 EditorCatalogTree，不保留旧下拉绘制、滚动和键盘实现。
- 固定筛选输入框；ID、显示名称和现有搜索别名均可匹配。
- 打开时定位当前项；目录只展开当前项所需祖先；折叠不跳回顶部。
- 鼠标、滚轮、拖动滚动条、方向键、回车和 Escape 共用处理；弹层打开时不穿透至底层编辑控件或视口。
- 资源目录按 ID 排序；枚举与操作菜单保留调用方顺序及禁用项，删除默认定位取消。
- 公式、命令补全属于光标处文本编辑，保留各自插入协议；显式选值下拉统一使用上述组件。

## 实现入口

- 公共状态：EditorCatalogTree；公共绘制和事件：EditorCatalogPicker。
- 属性栏：ActionEditorPanel.addChoiceRow、openDropdown、openSelection 及 openCatalogPicker。
- 控制栏：ControlsDockPanel.openSpellDropdown、openActionMenu 和删除确认入口。
- 魔法阵页：MagicCircleDockPanel.openCircleDropdown 和删除确认入口。
- 顶栏：SpellPreviewScreen 的 More 菜单，activeSelectionPopup 统一屏幕级输入。
- 上传：SpellUploadDialog 的来源和角色选择入口。

## 取舍

- 资源按 ID 分目录排序，枚举和操作保留调用方顺序，避免改变枚举含义和删除确认的默认选项。
- 公式/命令的光标补全继续走文本编辑协议；明确点击展开的选值菜单共用选择器。
- 单选选中后关闭；多值颜色列表保留连续追加与数量提示。
- 仍不存在的当前资源只显示缺失，不自动替换为第一项。
- 小菜单按选项数缩短，打开后筛选和折叠保持弹层高度稳定，避免布局抖动。

## 验证

- EditorCatalogTreeTest：38 项通过，覆盖目录定位/折叠、筛选、main 默认项、禁用选项、有序菜单、空值和缺失当前项。
- 旧独立下拉绘制、滚动和确认实现残留扫描无命中。
- compileJava、organizeLang、jarJar、reobfJarJar 与 verifyJarJarRefmap 通过，最终构建耗时 1 分 26 秒；仅改动筛选提示语言键。
- 实机交互不以编译或状态测试代替，等待用户操作验收。
