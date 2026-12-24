# 拾厘记账 × Copilot Money App 级美学与操作流程重构计划（2 阶段）

> **执行说明**：本计划已拆分为 **Phase A** 与 **Phase B** 两个独立阶段，建议分别在 **2 个独立新对话** 中执行，避免上下文过长导致质量下降。每个阶段必须严格遵守 `ARCHITECTURE_RULES.md`（单文件 ≤ 350 行、纯逻辑零 Android 依赖、UDF 状态提升）与 `UI_OVERHAUL_PROMPT.md` 零容忍黑名单，跑通单测并完成真机深浅双模式截屏验收后再 `git commit` 进入下一阶段。

---

## 0. 产品取舍与美学锚点

- **视觉与决策流标杆**：**Copilot Money iOS App（v9.0.2 真实端）**，以原生 Android（Jetpack Compose + Edge-to-Edge）实现。
- **手动录入效率标杆**：**一目记账**（紧凑键盘、一体化双行输入条、分类降噪）。
- **明确不做**：照片/发票/小票附件上传与对象存储文件同步（Copilot Money 本身也不做，对个人日常记账属于低频重成本伪需求；账本继续保持几十 KB 纯文本极速快照同步）。

---

## 1. Copilot Money App v9.0.2 真实美学令牌（像素实测 + `UI_OVERHAUL_PROMPT.md` 术语）

### 1.1 核心设计原则映射

1. **De-chromed Edge-to-Edge & Gradient Scrim（钴蓝渐隐顶栏 + 半压边 Hero 卡）**
   - 首页、统计、资产顶部不再使用平淡单色顶栏，改为从状态栏无缝铺开的 **钴蓝/深海蓝渐隐头**，在屏幕上方约 1/3 处平滑融进画布，首张 Hero 卡片半压在蓝白（或深海）交界线上。
   - 浅色模式下，带深蓝顶栏的主 Tab 自动切换状态栏图标为白色；进入白底子页或手动记账页时恢复深色状态栏图标，严禁出现顶栏断层。
2. **Tinted Neutrals & Materiality（色相中性灰与深海军蓝层级）**
   - 彻底淘汰当前 `FolioTheme.kt` 中的死板炭黑 `#090A0F`、纯黑正文 `#1C1C1E` 和模板蓝 `#007AFF` / `#3B82F6`。
   - **浅色模式**：
     - 顶栏渐变：`#0063C8` → `#0A68C8` → `#2D7ECF` → 渐隐至 `#F7F8FC`
     - 画布 `canvas`：`#F7F8FC`；卡片 `surface`：`#FFFFFF`；次级底 `surfaceSubtle`：`#EEF2F8`
     - 文字：主文字深海蓝墨 `#14273D`，次要 `#64768C`，弱化 `#94A3B8`
     - 交互主色：`accent = #2E74F6`，软按钮底 `softButtonBg = #EEF4FF`，软按钮字 `softButtonText = #2E74F6`，次级灰软按钮底 `#F2F5FA`
   - **深色模式**：
     - 顶栏渐变：`#08254D` → `#0A1D3D` → 渐隐至 `#060E1C`
     - 画布 `canvas`：`#060E1C`；卡片 `surface`：`#101D32`；次级内嵌 `surfaceSubtle`：`#172742`；抬升面板 `surfaceElevated`：`#15253E`
     - **Specular Rim Light（高光内描边）**：深色卡片与底部托盘统一加 `0.5dp` `rgba(255,255,255,0.09)` 柔和内描边
     - 文字：主文字 `#F2F6FC`（92% 柔和冷白），次要 `#8FA3BF`，弱化 `#637794`
     - 交互主色：`accent = #3B82F6`，软按钮底 `#172B4D`，软按钮字 `#7BB0FF`
3. **语义与数据色（实测均值，克制使用）**
   - 收入 / 预算安全 / 正向涨跌：`#11C251`（浅色柔底 `#E6F9EE` / 深色柔底 `rgba(17,194,81,0.18)`）
   - 超支 / 负向涨跌：`#EE493A`（浅色柔底 `#FDECEB` / 深色柔底 `rgba(238,73,58,0.18)`）
   - 消费节奏偏快 / 预警：`#F68002`（浅色柔底 `#FFF3E5` / 深色柔底 `rgba(246,128,2,0.18)`）
   - **Single Accent 铁律**：卡片内操作按钮全面降噪为 Soft Pill，只有全屏唯一提交锚点保留实心主色，把高饱和度专留给图表曲线、预算条与状态徽章。
4. **Hero Amount Typography & 分类降噪 & 紧致物理手感**
   - 金额强制开启 `tnum` 等宽数字，币符与小数位降权；
   - 手动记账分类网格默认未选中采用**安静中性灰圆底 + 单色细线图标**，仅当前选中分类点亮高饱和色 + 微光晕，消灭“14 色糖果盘”；
   - 自定义数字键盘键高由 `56dp` 压缩至 **`46dp/行`**（整体减高约 28%），右侧改为 **2×2 `+ - × ÷` 独立小簇**，彻底删除 `8sp` `"长按×"` 提示字；保留 `pressScaleClickable` 与 `CLOCK_TICK` / `CONFIRM` 轻触感。

---

## 2. 对话 1 · Phase A：Copilot Money App 级全局视觉换血（零数据库变更）

**目标**：在不改数据库和业务逻辑的前提下，完成全局视觉系统重铸、钴蓝渐隐顶栏与核心页面重构，同时拆解超长 UI 文件。

### 2.1 涉及文件与改造清单
1. **`app/src/main/java/app/folio/ui/theme/FolioTheme.kt`（修改）**
   - 替换为第 1 节的 Copilot Money App v9.0.2 浅/深色令牌，补充 `headerGradientStart/Mid/End`、`softButtonBg/Text`、`rimLight`。
2. **`app/src/main/java/app/folio/ui/components/CopilotChrome.kt`（新建，≤ 220 行）**
   - `CopilotImmersionHeader`：状态栏无缝蓝海渐隐头 + 滚动柔和收敛 + 支持首张 Hero 卡片半压交界线。
   - `SoftActionButton`：淡冰蓝/浅灰圆角软按钮（带 `pressScaleClickable`）。
   - `TrendDeltaPill`：紧凑涨跌微胶囊（绿/红语义色）。
3. **`app/src/main/java/app/folio/ui/components/FolioComponents.kt`（拆解瘦身至 ≤ 350 行）**
   - 拆出 `FolioDock.kt`（底部悬浮 Dock，适配深海军蓝与高光内描边）与 `FolioBadges.kt`（`CategoryBadge` 增加 `monochromeWhenUnselected: Boolean`，`BankBadge` 保留银行徽标）。
   - 优化 `FolioCard` 在深色模式下的 `0.5dp` `rimLight` 内描边与浅色模式柔和弥散阴影。
4. **`app/src/main/java/app/folio/ui/home/HomeScreen.kt`（拆解 + 视觉重建）**
   - 将账单详情 Sheet 拆出为 `app/src/main/java/app/folio/ui/home/TransactionDetailSheet.kt`（确保单文件 ≤ 350 行）。
   - 接入 `CopilotImmersionHeader`，本月结余/预算 Hero 卡半压蓝白交界线，列表严格保持 `Inset Grouped Ledger` + 缩进发丝线。
5. **`app/src/main/java/app/folio/ui/analytics/AnalyticsScreen.kt`、`AccountsScreen.kt`、`ProfileScreen.kt`、`BudgetPaceBar.kt`、`MainActivity.kt`（修改）**
   - 统计页与资产页接入 `CopilotImmersionHeader`，图表和预算条切换到实测翡翠绿/琥珀橙/珊瑚红；
   - `MainActivity.kt` 根据当前 Tab/覆盖层自动切换状态栏图标亮暗色，确保 Edge-to-Edge 无黑白断层。

### 2.2 Phase A 验收标准
- `./gradlew :core-ledger:test :app:testDebugUnitTest` 全部通过；
- 本次新增/修改的 `.kt` 文件单文件 ≤ 350 行（历史未触及文件除外），静态确认零旧模板蓝 `#007AFF` / 死灰 `#090A0F` 残留；
- `./gradlew installDebug` 真机安装后，分别截取 **浅色与深色** 模式下的首页、统计页、资产页，核验蓝海渐隐顶栏、半压边 Hero 卡、软按钮层次与状态栏融合无瑕疵。

---

## 3. 对话 2 · Phase B：手动记账推倒重做 + Room `v4 → v5` + Copilot 决策流闭环

**目标**：推倒重建笨重的手动记账页（对标一目记账紧凑人体工学），补齐完整日期时间、彩色标签、轻量优惠入口，并落地 Copilot 式预算再平衡与按标签即时汇总。

### 3.1 涉及文件与改造清单
1. **数据库升级 `v4 → v5`（`Entities.kt`、`FolioDatabase.kt`、`FolioDao.kt`、`FolioRepository.kt`、`CloudSyncRepository.kt`）**
   - 编写无损 `MIGRATION_4_5`，新增两张轻量表：
     - `tags(id, name, color_hex, sort_order, updated_at, deleted_at)`
     - `transaction_tags(transaction_id, tag_id)`（联合主键 + 级联删除）
   - 将 `tags` 与 `transaction_tags` 纳入现有云同步纯文本快照与明文 JSON 导出，不增加明显体积。
2. **手动记账页模块化重构（拆解 892 行的 `TransactionEditorSheet.kt`）**
   - `app/src/main/java/app/folio/ui/editor/EditorCompactKeypad.kt`（新建）：
     - 按键高度 **`46dp/行`**、`6dp` 间距（整体高度缩减 ~28%）；
     - 浅色为冷灰托盘 `#EEF2F7` + 纯白微浮键，深色为深海托盘 `#081224` + 暗蓝浮键 `#132440`；
     - 右侧采用 **2×2 `+ - × ÷` 独立小簇**，彻底消灭 `"长按×"` 小字；底部 `再记`、`0`、`.`、主色 `完成`（含运算符时显示 `=`）。
   - `app/src/main/java/app/folio/ui/editor/EditorInputDock.kt`（新建）：
     - 紧贴键盘上方的一体化圆角输入条：
       - 第 1 行：`[🏷 标签]` + 极简备注输入框 + 右对齐等宽实时金额（若填了优惠，下方小字显示 `已享优惠 ¥X.XX`）。
       - 第 2 行（可横滑微芯片，高 `30dp`）：`[📅 今天 11:44]` `[🏦 账户]` `[不报销/待报销]` `[¥ 优惠]` `[支付渠道]`。
   - `app/src/main/java/app/folio/ui/editor/EditorMetaSheets.kt`（新建）：
     - **完整日期 + 时分选择器**（支持“今天/昨天/前天”快捷切换 + 任意年月日与时分）；
     - **彩色标签选择器 Sheet**（多选 + 随手新建标签并选色）；
     - **极简优惠金额输入弹窗**（直接复用已有 `LedgerEngine.expense(discount = ...)`，首页流水自动展示 `省 ¥X.XX`）。
   - `app/src/main/java/app/folio/ui/editor/TransactionEditorSheet.kt`（瘦身至 ≤ 320 行）：
     - 分类网格启用 `monochromeWhenUnselected = true`（未选中安静中性灰圆底，选中点亮高饱和色 + 微光晕）；
     - 保留原有“快记”模式与 AI 拆账入口不受影响。
3. **Copilot 决策流补齐**
   - `core-ledger/.../BudgetRebalanceEngine.kt`（新建，纯 Kotlin 可单测）+ `app/.../feature/budget/ui/BudgetRebalanceSheet.kt`（新建）：
     - 当某分类超支或偏快时，预算卡片提供「平衡预算」软按钮，弹窗列出本月尚有结余的分类，一键调拨额度给超支分类，保证月度总预算恒定。
   - `LedgerFilterBar.kt` & `TransactionDetailSheet.kt`（修改）：
     - 流水筛选栏新增彩色标签多选筛选，选中后顶部 `Running Totals` 即时汇总该标签的笔数、支出与净额；
     - 账单详情页展示彩色标签、精确时分与优惠明细。

### 3.2 Phase B 验收标准
- `./gradlew :core-ledger:test :app:testDebugUnitTest` 全部通过（新增 `RoomMigration4To5Test`、`BudgetRebalanceEngineTest`、`TagFilterAndDiscountTest`）；
- 本次新增/修改的 `.kt` 文件均 ≤ 350 行；
- `./gradlew installDebug` 真机安装后，截取深/浅双模式下的手动记账页、日期时间弹窗、标签与优惠弹窗、预算再平衡弹窗与标签筛选汇总条，确认视觉紧致流畅、无截断或拥挤。

---

## 4. 新对话直接启动提示词（可直接复制）

### 对话 1（执行 Phase A）
> 请阅读 `@COPILOT_REDESIGN_PLAN.md` 中的 **Phase A**、`@ARCHITECTURE_RULES.md` 和 `@UI_OVERHAUL_PROMPT.md`，按计划完成 Copilot Money App v9.0.2 级全局视觉换血（重铸 `FolioTheme.kt`、新建 `CopilotChrome.kt` 蓝海渐隐顶栏与软按钮、拆解 `FolioComponents.kt` 与 `HomeScreen.kt`、升级首页/统计/资产页与状态栏适配），完成后跑通单测并执行 `installDebug` 在真机深/浅双模式下截屏验收。

### 对话 2（执行 Phase B）
> 请基于已完成 Phase A 的代码，阅读 `@COPILOT_REDESIGN_PLAN.md` 中的 **Phase B** 与 `@ARCHITECTURE_RULES.md`，推倒重构手动记账页（46dp 紧致键盘 + 2×2 运算符 + 双行输入条 + 降噪分类网格），升级 Room `v4→v5` 补齐完整日期时间、彩色标签、优惠入口以及 Copilot 预算再平衡与标签筛选汇总，完成后跑通单测并执行 `installDebug` 在真机深/浅双模式下截屏验收。
