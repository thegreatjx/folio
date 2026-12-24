# 记账与资产页交互收敛改造计划（定稿施工版）

> 状态：**老板已拍板定稿，待新线程施工，完工后由老板找第三方审查增量代码**。
> 老板最终拍板原话：`Q1、Q2 先保持不变吧。Q3 可以做，之前的规划也可以一起做，但是你现在不要做。我开个新的线程，你就可以执行了。`
> 本次施工范围 = **3.1 ～ 3.6 全部**（含 3.5 退款/删除文案与孤儿退款修复、3.6 完整「编辑已有账单」功能），无任何可选项。
> 标杆：Copilot Money（iOS）——单一视觉锚点、一个动作只留一个主入口、低频概念不做跨维度拼接、不替用户做未声明的默认假设。
> 写本规划时未修改任何业务代码；新线程按本文档直接施工，无需再等逐项确认。

---

## 0. 给审查者的重要前置说明（避免误审旧账）

1. **当前工作区已有大量未提交且未暂存的上一轮改动**（含大量 `??` 未跟踪文件，如 `LedgerModels.kt`、`EditorQuickTextPane.kt`、`TransactionEditorSheet.kt` 的依赖文件，以及已跟踪但被修改的 `MainActivity.kt`、`AccountsScreen.kt` 等）。注意：很多白名单文件**本身就是未跟踪文件**（`git diff` 根本看不到它们），所以绝不能靠 Git 暂存区区分新旧。
2. **严禁用 `git diff` 作为本次施工审查依据**——那会把上一轮几千行未提交重构全部混进来；也严禁执行 `git add` / `git stash` / `git checkout --` 来“整理现场”。
3. 本次施工的审查基线采用**基线副本 + 全量 SHA-256 清单法**（基线目录放在系统临时目录 `$env:TEMP\folio-review-baseline`，**绝不放进仓库目录**，避免在 `git status` 里多出未跟踪垃圾）：
   - **动工前**：
     a) 将「第 4 节文件白名单」中每个已存在的文件原样复制到 `$env:TEMP\folio-review-baseline\files\<仓库相对路径>`（保持目录结构；白名单里新建的 `EditTransactionSheet.kt` 与可能拆出的 `FolioViewModelTxOps.kt` 此时不存在，记录下来即可）。
     b) 递归收集 `app/src` 与 `core-ledger/src` 下**所有 `.kt` 文件**的相对路径 → SHA-256（用 `Get-FileHash -Algorithm SHA256`），存为 `$env:TEMP\folio-review-baseline\hashes-before.json`。
   - **完工后**：
     a) 重新计算 `app/src` 与 `core-ledger/src` 全部 `.kt` 的 SHA-256（`hashes-after.json`），对比证明：**白名单以外没有任何已有 `.kt` 哈希变化，也没有多出白名单以外的新建 `.kt` 文件**。若有白名单外差异，必须自行还原成基线原样后再交付。
     b) 用 `git diff --no-index --binary`（或等价逐文件 diff 工具）对白名单内每个文件生成“基线副本 vs 当前文件”的统一 diff（新建文件以空文件为基准），合并输出为仓库根目录的 `review.patch`（单文件审查包，供老板直接发给审查者；`review.patch` 本身不提交 Git）。
4. Git 纪律：不擅自 `git commit`、不 `git push`、不 `git add`、不回滚或覆盖任何已有未提交改动。
5. **总监与跨模型派活**：本任务由老板直接指定的新线程执行者推进；**严禁联系、发送消息或委派总监/总管（Antigravity 的 Gemini 4 Neon）或任何其他外部模型/线程**，严禁私自升配模型。审查由老板在完工后自行找第三方审 `review.patch`。

---

## 1. 现状实证（真机 USB `adb` 实测 + 代码定位，非猜测）

### 1.1 资产页重复入口与被遮挡
- **顶栏入口**：`AccountsScreen.kt:106-121`，右上角白色圆形 `+`（`contentDescription = "添加账户"`），点击触发 `onOpenAddAccount`。
- **底部入口**：`AccountsScreen.kt:258-263` 引用 `AccountCards.kt:392-399` 的 `AccountsBottomAddCard("添加银行卡或资产账户")`。
- **被挡原因**：`FolioDock.kt:52-68` 的悬浮 Dock 本身带一层向上渐隐的 `scrimBrush`（从透明渐变到 88% 不透明 `canvas` 色，高度覆盖底部约 100+dp），加上 `LazyColumn` 底部 `contentPadding` 为 `116.dp`，列表最后一项（即该底部按钮）停在半屏底部时，上半截被渐隐遮罩盖住、观感残缺，与 Copilot 干净列表底部不符。
- **保留方案（确认老板意见）**：**只保留右上角 `+`**，彻底删除 `add_account_footer` 列表项与 `AccountsBottomAddCard` 函数。
  - 补充：账户列表为空时，`AccountsScreen.kt:172` 的 `MinimalEmptyState(actionLabel = "添加账户")` **保留**，因为此时列表是空的、顶栏 `+` 不够显眼，空态引导按钮是 Copilot 标准做法（不属于“列表底部重复按钮”）。

### 1.2 去掉“支付渠道”（用户拍板：钱只有一个来源账户，不要双维度拼接）
老板明确表态：
> 不需要工商银行 + 微信支付这样的组合。钱只有一个地方：要么在我的资产（如银行卡）里扣，要么用微信支付（从微信零钱出），直接用资产账户记录并显示即可。

**实证根因（为什么会出现“工商银行 · 微信支付”）**：
- `FolioPreferences.kt:33,65-66`：`lastChannel` 默认值被写死为 `PaymentChannel.WECHAT`（微信支付）。
- `TransactionEditorSheet.kt:149,186,194`：快捷文字模式（`EditorQuickTextPane`）里**根本没有支付渠道控件**，但保存时把全局 `selectedChannel`（默认微信）硬塞给每一笔；一旦记过一次，又通过 `rememberPaymentDefaults` 写回偏好持续传染。
- `FolioViewModel.kt:369`：AI 草稿入账也统一传 `uiState.value.prefs.lastChannel`，忽略 AI 识别出的账户。
- `LedgerModels.kt:200`：支出副标题拼接 `joinParts(note, outAcc.accountName + if (channel != NONE) " · ${channel.label}" else "")`，导致“工商银行 · 微信支付”。
- `EditorInputDock.kt:187-192`：手动键盘页底部还有一枚「微信支付 / 直付」渠道胶囊；实测截图显示该行横滑胶囊末尾的「微信支付」**被屏幕右边缘切掉一半**（“微支…”露半截），视觉上也是坏的。
- `AnalyticsScreen.kt:150-152` + `AnalyticsBreakdownCards.kt:52`：统计页有「支付渠道分布」卡片，依赖 `paymentChannel` 统计；若保留它会继续误导用户。

**重要边界事实（审查者请重点核对）**：
- 数据库列 `transactions.payment_channel`、`PaymentChannel` 枚举**不能物理删除**（涉及 Room schema 迁移、云同步快照、JSON 备份恢复与历史数据兼容）。**只做“入口与展示层退役”：新交易一律写 `PaymentChannel.NONE`，界面不再展示渠道拼接、不再提供渠道切换；数据库列保留不动。**
- CSV/JSON 导入导出（`BillTransferRepository.kt:50,83,262`、`BillTransferRepository` 备份快照）**保持原样兼容**：CSV 里的「支付方式」列（如微信账单的“工商银行储蓄卡”）本来就映射为资金账户 `matchedAccountId`，`DefaultBillImportParser.buildDrafts` 建单时不传 `paymentChannel`（默认就是 `NONE`）。仅导出 CSV 的历史 `channel` 列若历史值非 `NONE` 仍照常导出，不破坏旧文件往返。
- 统计页「支付渠道分布」卡片：既然支付渠道维度退役，**从统计页移除 `ChannelDistributionCard` 的渲染**（`AnalyticsScreen.kt:150-152`）；`AnalyticsBreakdownCards.kt` 中不再被引用的 `ChannelDistributionCard` 一并删除，避免死代码（`core-ledger` 的 `AnalyticsEngine` 内部 `channelBreakdown` 字段属于纯计算返回结构，为不动既有单测签名**保留不删**）。

### 1.3 点底部 `+` 进入「快速记账」（文字模式）的问题
真机截图实证（`TransactionEditorSheet.kt` + `EditorQuickTextPane.kt`）：

1. **「手动记账」入口重复**（老板第 4 点）：
   - 顶栏右侧按钮：`TransactionEditorSheet.kt:262-276`，文字模式显示「手动记账」，键盘模式显示「快记」。
   - 底部左侧胶囊：`EditorQuickTextPane.kt:206`：`FilterPill("手动记账", false, onSwitchToKeypad, leadingIcon = FolioIcons.Keyboard)`。
   - **老板拍板：只保留底部左侧那个「手动记账」，删掉右上角那个。**
2. **「记一笔」与「再记一笔」同时出现**（老板第 3 点 a/b）：
   - 位置：`EditorQuickTextPane.kt:221-229`。左侧浅蓝 `SoftActionButton("再记一笔", { onSubmitSmart(false) })`（保存后清空输入框、弹窗不关闭），右侧实心蓝 `PrimaryActionButton("记一笔" 或 "记 N 笔", { onSubmitSmart(true) })`（保存后关闭弹窗）。
   - 语义问题：单看文字，“再记一笔”像是在说“已经记了一笔，再来一笔”，但此刻用户**一笔都还没存**；而“记一笔”偏口语、带歧义（到底是 1 笔还是一批）。
   - 键盘弹起时三个控件（手动记账 / 再记一笔 / 记一笔）挤在同一行，按钮形状还不统一：`FilterPill` 是 `CircleShape` 全圆角药丸（`FolioComponents.kt:322`），`SoftActionButton` 和 `PrimaryActionButton` 是 `FolioRadii.control = 14.dp` 圆角矩形，且高度分别为默认胶囊高、`40.dp`、`40.dp`（实测外框高度 158px ≈ 52.7dp 对 40dp，参差不平）。
3. **死参数顺手清理（小范围）**：`TransactionEditorSheet.kt` 的 `initialMode`（第 62 行声明后从未读取，第 98-100 行只判断了 `initialTabOverride`/`initialDateOverride`）与 `onModeChanged`（第 71 行声明后从未调用）是死参数，`FolioOverlays.kt:140,149` 仍在传参。移除这两个死参数**完全保持现有行为不变**（现在每次点 `+` 本来就是默认进文字模式），`UserPrefs.lastComposerMode` 字段保留不动以免牵连偏好存储。

### 1.4 点「手动记账」进入键盘模式（手动记账页）的问题
真机切到「支出」Tab 截图实证（`TransactionEditorSheet.kt`、`EditorManualPanels.kt`、`EditorInputDock.kt`、`EditorCompactKeypad.kt`）：

1. **老板第 1 点：“总支出是不是有点少 / 显示是不是有点少？”**
   - 代码与截图实证：手动记账页**根本没有显示总金额大字报，也没有“总支出”汇总**。金额只在最底部键盘上方的输入条右侧以 `23.sp`（`EditorInputDock.kt:124-125` `headlineSmall.copy(fontSize = 23.sp)`）挤在「标签 + 添加备注或商户…」输入框旁边显示为小小的 `¥0.00`。
   - 同时中间分类网格只有 3 行（14 个分类）就被 `Box(Modifier.weight(1f))` 撑出**一大块近 40% 屏幕高度的空白**，视觉头重脚轻、核心金额毫无存在感。
   - 这不符合 Copilot Money 的核心特征——Copilot 录入页的视觉中心永远是**超大号居中的金额数字**（Hero Amount Typography，`FolioTheme` 已有 `HeroAmountText` / `displaySmall` 体系）。
   - **Q1 已拍板确认（保持不变）**：老板回复 `Q1、Q2 先保持不变吧`，确认按本计划原默认方案执行——**只改手动记账键盘页，在分类网格上方加居中大金额；首页 Hero 卡与统计页顶部汇总卡片保持原样、不动字号**。
2. **老板第 2 点：“选中餐饮、交通后显示一个八边形，和底部圆矩形不匹配”**
   - 截图实证：`EditorManualPanels.kt:120-134` 的结构是**三层形状套娃**：
     - 外层格子：圆角矩形点击区 `RoundedCornerShape(14.dp)`；
     - 中层光圈：`Box` 48.dp **正圆（`CircleShape`）**，填充 16% 分类色半透明光晕 `glowColor`；
     - 内层实心徽章：`CategoryBadge`（`FolioBadges.kt:56`）是 40.dp、`RoundedCornerShape(12.dp)` 的**圆角正方形**，选中时填充实心色并放大 `1.06` 倍（变 42.4.dp）。
     - 视觉上：方形徽章的四个角伸进圆形光圈内部，四条直边中点外又露出一圈圆弧蓝边，切出来的轮廓正是**带弧边的八边形**！
   - 底部键盘按钮是 `14.dp` 圆角矩形（`FolioRadii.control`），未选中的分类外层底色块也是灰白圆角矩形（`colors.canvas` 圆形光圈在未选中时也有外圆），三层圆/方混套导致风格割裂。
3. **额外发现的手动键盘页体验问题（一并纳入本次收敛，不扩大范围）**：
   - **「再记」冗余且位置怪**：数字键盘左下角（`EditorCompactKeypad.kt:117-131`）放了一个 `再记` 键（保存并继续记下一笔），和右下角主色 `完成` 并列。Copilot 的单笔记账键盘以完成动作为绝对核心，“连续记账”属于次要需求，不应占据数字键左下角黄金位置。
   - **渠道胶囊截断**：`EditorInputDock.kt:187-192` 的「微信支付/直付」胶囊按第 1.2 节直接删除，顺带解决右边缘切字问题。
   - **「不报销 / 优惠」表述难懂**：`EditorInputDock.kt:172` 未开启报销时按钮写的是「不报销」（否定句让人误以为不能报销），点击后变成「待报销」。按 Copilot 直白文案原则，默认态应写「报销」（未选中）或「记为待报销」，开启后高亮「待报销」。

---

## 2. 设计原则（对齐 Copilot Money）

1. **Single Source of Money（单一资金账户）**：一笔钱只对应一个进出的资金账户（工商银行 / 微信零钱 / 支付宝余额 / 现金）。不再引入“账户 + 渠道”双维度。微信零钱扣的款，列表就显示「微信零钱」；工商银行扣的款，列表就显示「工商银行」。
2. **One Screen, One Primary Action（一屏一个主按钮）**：
   - 资产页唯一添加入口 = 右上角 `+`。
   - 快速记账页唯一主提交按钮 = 右下角实心蓝 **「保存」**（多笔时 **「保存 N 笔」**）。全屏只有这一颗实心主色按钮。
   - 手动键盘页唯一主提交按钮 = 右下角实心蓝 **「完成」**（有运算符时显示 `=`）。
3. **一个模式切换只留一处，且两个模式位置对齐（Mode Switch Singularity）**：
   - 老板拍板：“只要保留左边（底部）这个就行，右上角的重复了”。
   - **遵老板拍板执行**：顶栏右上角**永远不再放**「手动记账 / 快记」切换按钮（两种模式下顶栏右侧都留对称空白，保证中间标题/分段栏居中）。
   - 切入口统一放在**紧贴键盘上方那一行的最左侧**：
     - 文字模式（软键盘弹出）：底部固定栏最左侧放 **「手动记账」**（右侧是主按钮「保存」）。
     - 键盘模式（自定义数字键盘）：键盘正上方的 `EditorInputDock` 输入条第 1 行最左侧放 **「快记」**（替代原来的「标签」文字按钮，标签功能移到第 2 行胶囊行）。
     - 两处物理位置几乎重合（都在屏幕靠下、键盘正上方的左侧），来回切换位置不变、不迷路。
4. **统一圆角语言（One Radius Family）**：
   - 所有按钮、标签胶囊、分类图标底座统一使用 `FolioRadii` 圆角矩形家族（不再混用 `CircleShape` 药丸与 `RoundedCornerShape` 矩形造成形状打架）。
   - 分类图标采用**单一圆角正方形底座**（Squircle 圆角矩形，与 iOS / Copilot 图标一致）：未选中为浅灰底 + 单色细线图标，选中为分类色实心底 + 白色图标，**去掉外层那圈 48dp 正圆光圈和 1.06 放大缩放**（改成底座底色直接切换 + 轻微 `animateColorAsState`，消灭八边形）。

---

## 3. 分项改造方案（含精确落点）

### 3.1 退役“支付渠道”，只认资金账户
- `app/src/main/java/app/folio/data/repo/LedgerModels.kt:200`
  - 支出副标题改为：`joinParts(note, outAcc?.accountName)`（不再拼接 `channel.label`）。收入/转账/退款等分支本来就没拼渠道，保持不变。
- `app/src/main/java/app/folio/data/prefs/FolioPreferences.kt`
  - `lastChannel` 默认值从 `PaymentChannel.WECHAT` 改为 `PaymentChannel.NONE`（第 33、65、66 行）。
  - `rememberPaymentDefaults` 简化为只记忆资金账户 `rememberPaymentDefaults(accountId: String)`（内部持久化 `lastAccountId` 并把 `lastChannel` 写成 `PaymentChannel.NONE.name`），保留 `lastChannel` 字段只作只读兼容（云同步/偏好读取处不崩）。调用点只有 `FolioViewModel.kt:198` 和 `FolioViewModel.kt:286`（`createAccount` 里 `input.setAsDefault` 时改调 `preferences.rememberPaymentDefaults(id)`）两处，一并改干净。
- `app/src/main/java/app/folio/ui/FolioViewModel.kt`
  - `commitTransactions` 签名去掉 `rememberChannel: PaymentChannel?` 参数（保留 `drafts, rememberAccountId, summaryText, tagIds`）；保存交易时将所有 `drafts` 归一为 `it.copy(ledgerId = ledgerId, paymentChannel = PaymentChannel.NONE)`，`rememberAccountId != null` 时调 `preferences.rememberPaymentDefaults(rememberAccountId)`。
  - `commitAiDrafts`（第 367-374 行）：调用 `aiRepo.buildDraftTransactions` 时不再传 `channel`（删参数后走引擎默认 `NONE`），调用 `commitTransactions` 时同步去掉 `rememberChannel` 参数。
- `app/src/main/java/app/folio/feature/ai/data/AiQuickEntryRepository.kt`
  - `buildDraftTransactions`（第 67-73 行）删除 `channel: PaymentChannel = PaymentChannel.NONE` 参数，函数内 `LedgerEngine.expense` / `income` / `reimburseAdvance` 三处不再传 `paymentChannel = channel`（走引擎默认 `NONE`），同时清理不再使用的 `import PaymentChannel`。全局调用方只有 `FolioViewModel.kt:369` 一处（已用 Grep 确认），同步修改。
- 编辑器链路清理（**彻底拿掉渠道状态，不是只藏按钮**）：
  - `TransactionEditorSheet.kt`：删除 `CHANNEL_CYCLE`、`defaultChannel` 参数、`selectedChannel` 状态；所有 `buildEditorDraft` / `LedgerEngine.expense` 调用不再传 `selectedChannel`；`onCommit` 回调签名里的 `PaymentChannel?` 移除（同步修改 `FolioOverlays.kt:154-156` 与 `FolioViewModel.commitTransactions` 签名）。
  - `EditorManualPanels.kt:257,263-275`：`buildEditorDraft` 删除 `channel: PaymentChannel` 参数，内部 `LedgerEngine.*` 调用不再传 `channel`。
  - `EditorInputDock.kt` 与 `EditorCompactKeypad.kt`：删除 `selectedChannel`、`onCycleChannel` 参数及 `EditorInputDock.kt:187-192` 的渠道 `DockMicroChip`。
  - `EditorQuickTextPane.kt:92`：输入框占位提示 `记一笔，如：奶茶 15 / 午饭 25 微信` 改为 `输入消费，如：午饭 25 工商银行` 或 `如：午饭 25、打车 13 微信零钱`（引导用户说资金账户，不再说“微信”渠道词）。
- 统计页「支付渠道分布」：
  - `AnalyticsScreen.kt:150-152`：删除 `if (report.channelBreakdown.isNotEmpty() ...)` 这一块渲染。
  - `AnalyticsBreakdownCards.kt:51-79`：删除无引用的 `ChannelDistributionCard` 及其不再使用的 import（`PaymentChannel`、`BankBadge` 等若别处未用则清理）。
  - **不改 `core-ledger` 的 `AnalyticsEngine` 和 `Models.kt` 里的 `PaymentChannel` 枚举**（保留 DB 列与纯计算签名，单测零破坏）。

### 3.2 资产页：只留右上角 `+`
- `AccountsScreen.kt`：删除第 258-263 行 `item(key = "add_account_footer") { AccountsBottomAddCard(...) }`。
  - 顺手检查 `FolioSpacing.dockBottomClearance`（116.dp）保留不动（悬浮 Dock 本身仍需要底部留白，普通卡片列表末尾不再被遮挡，因为删掉的正是唯一那个高对比度大按钮，列表最后一项普通账户行在 116.dp 留白内可完全滚出遮罩区）。
- `AccountCards.kt`：删除第 391-399 行 `AccountsBottomAddCard` 函数及仅它用到的 import（先检查 `SoftActionButton` 在该文件别处是否还用）。
- 保留：`AccountsScreen.kt:106-121` 顶栏右上角 `+`、空账户列表时的 `MinimalEmptyState` 的「添加账户」按钮。

### 3.3 快速记账（文字模式）页：去重、改名、统一按钮样式
布局目标（从上到下）：
- **顶栏**：左侧 `✕`（关闭），居中标题**保持「快速记账」不变**（Q2 已拍板确认不变），**右侧留 40.dp 对称空白占位**（彻底删掉右上角「手动记账」按钮，顶栏高度与布局保持稳定，不随模式切换而变形）。
- **输入与预览区**：`EditorQuickTextPane` 主体不变（保留模板、实时识别卡片、分类/账户/日期胶囊微调），仅改占位提示文案。
  - **防覆盖边界（必须做）**：`TransactionEditorSheet.kt:167-174` 的 `LaunchedEffect(smartText, ..., primaryAccountId, ...)` 目前在 `primaryAccountId` 变化时会重新 `SmartInputParser.parse` 并 `parsedEntries.clear()`。用户若先在文字模式手动微调了某条预览卡片的分类，再切到键盘模式改了账户再切回来，`primaryAccountId` 变化会把手动微调冲掉。**修法**：把 `primaryAccountId` 从该重解析 `LaunchedEffect` 的 key 中移除（或仅在 `smartText` 变化时重新解析、切回文字模式时只把未改过的字段与新账户默认值同步，不整体 `parsedEntries.clear()` 覆盖用户手改项）。最简单的稳妥实现是 `LaunchedEffect(smartText, ...其余原有文本类 key，去掉 primaryAccountId)`，保证只要 `smartText` 文本没变，`parsedEntries` 与卡片上的手动选择绝不重置。
- **底部固定操作栏**（紧贴系统输入法上方，替换 `EditorQuickTextPane.kt:200-231`）：
  - 结构：`Row`，高度对齐，全部使用统一圆角（`FolioRadii.control = 14.dp`）、统一高度（`48.dp`）：
    - 左侧（次级按钮，`SoftActionButton` 样式，不用圆形 `FilterPill`）：**「手动记账」**（带键盘小图标，唯一模式切换入口，点击 `onSwitchToKeypad`）。
    - 中间弹性 `Spacer(Modifier.weight(1f))`。
    - 右侧（主按钮，`PrimaryActionButton` 样式，全屏唯一实心蓝）：文案为：
      - 未识别到有效金额：「保存」（`enabled = false` 置灰，不再出现「记一笔」这种像提示语的按钮文字）。
      - 识别到 1 笔：**「保存」**。
      - 识别到多笔（如 3 笔）：**「保存 3 笔」**。
      - AI 接管模式（`isTakeoverMode`）：主按钮保持「智能整理」/「整理中…」（功能本身是 AI 解析预览，非直接入账），其左侧的「直接记」次级按钮**保留但改名为「直接保存」**（去掉“再记一笔”式的歧义表述）。
  - **删除「再记一笔」按钮**（`EditorQuickTextPane.kt:221` 的 `onSubmitSmart(false)` 分支在文字模式底栏移除）。
  - 键盘回车键行为统一（`EditorQuickTextPane.kt:101`）：当前 `ImeAction.Done` 调的是 `onSubmitSmart(true)`（保存并关闭），与主按钮「保存」行为一致，**保持不变**。
  - 连续记多笔的真实场景由“输入框本来就支持一句话连续识别多笔”来覆盖（例如直接输「早餐 8 午饭 25」一次保存 2 笔），不需要在还没记第一笔时摆一个「再记一笔」。

### 3.4 手动记账（键盘模式）页：突出金额、统一图标、清理底栏与键盘冗余
- **顶栏**：
  - 左侧 `✕`（关闭，固定宽 40.dp），中间 `EditorialSegmentedBar`（支出 / 收入 / 转账 / 往来，`Modifier.weight(1f)`）保留不动，右侧改为 **40.dp 空白占位**（删掉「快记」按钮，分段栏严格居中）。
- **金额主视觉区（解决“金额显示太少/太小”与中间大片空白）**：
  - 把金额从底部小角落里提出来，放到分类网格下方、输入备注栏上方的视觉中心（或顶栏分段控件正下方居中，见对比取舍）：
  - **方案选定（推荐）**：放在**分类面板上方**（紧挨「支出/收入/转账/往来」分段栏下方），居中大字号显示当前金额：
    - 直接用 `Text` 渲染金额字符串（不用只收 `Money` 对象的 `HeroAmountText`，否则输入到一半的 `12.` 或算式串没法原样显示）：`style = MaterialTheme.typography.displaySmall.copy(fontSize = 42.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = FolioTabularFeatures)`，内容复用原 `EditorInputDock.kt:119-123` 的显示规则（`expr.isEmpty()` 显示浅灰 `¥0.00`；`evaluated != null` 显示 `evaluated.format()`；否则显示 `"¥$expr"`），颜色跟随 `amountColor`（收入翠绿、支出墨色）。
    - 若输入了四则运算（`hasOperator && expr.isNotEmpty()`），大字下方（或上方）用 `labelMedium` 灰字显示当前原始算式 `expr`（原 `EditorInputDock` 的小算式提示挪到这里）。
    - 不显示任何渠道标签。
  - 分类网格区域（`EditorManualPanels.kt:97-147`）：
    - **去掉三层套娃（外层圆角方块 + 中层 48dp 圆光圈 + 内层 40dp 圆角方块徽章 + 1.06 放大）**，改为单层干净底座：
      - 尺寸统一 `44.dp`（或 `46.dp`），形状统一 `RoundedCornerShape(FolioRadii.cardInner)`（12.dp 圆角矩形，与底部键盘按键圆角同族）。
      - 未选中：`background(colors.surfaceSubtle)`，图标用 `FolioIcons.forKey(cat.iconKey)`，颜色 `colors.inkSecondary`（保留 Copilot 单色降噪原则）。
      - 选中：`background(colors.categoryColor(cat.iconKey))`，图标颜色 `Color.White`，不加额外外发光圆圈、不做 1.06 变形放大（只保留现有 `pressScaleClickable` 按压回弹手感）。
      - 下方分类名称 `labelSmall` 保留，选中加粗。
    - 这样分类图标与底部键盘圆角矩形属于同一形状家族，彻底消灭八边形。
    - 网格从固定 `5` 列审视：在去掉厚光圈后，5 列依然合适（14 个分类占 3 行，紧凑整齐）；分类面板外层仍是 `Box(Modifier.weight(1f))` 自适应剩余高度，金额大标题上移后自然填补原来头重脚轻的失衡感。
- **底部输入条（`EditorInputDock.kt`）归位与功能收纳**：
  - 位置紧贴数字键盘上方（与金额大字区分工：**大字看金额，输入条管切回与备注属性**）。
  - 第 1 行（从左到右）：
    - **`[快记]` 切换胶囊**（圆角矩形 `14.dp`，浅灰底，文字「快记」，点击 `onSwitchToText` 切回快速记账文字模式——这就是键盘模式下唯一、且与文字模式「手动记账」位置对齐的切换入口，不再放右上角）。需要给 `EditorInputDock` / `EditorKeypadSection` 新增一个参数 `onSwitchToText: () -> Unit`。
    - **备注输入框**（`Modifier.weight(1f)`，占位文字「添加备注或商户…」）。
    - 原右侧的 `23.sp` 小金额**删除**（金额已由上方 42.sp 大字展示，避免一屏出现两个金额打架）。
  - 第 2 行微胶囊行（横滑，统一 `DockMicroChip` 样式）按序排列：
    - `[🏷 标签]`（原第 1 行的 `TagTriggerChip` 移到这里，选中数量 > 0 时高亮或显示数量）
    - `[📅 今天 07:34]`（日期时间）
    - `[🏦 工商银行]`（扣款/入账账户，原 `showAccountChip` 在往来某些子页关闭的逻辑保留）
    - 仅支出时保留：`[报销]`（替代原「不报销」，未选中灰底、选中橙色高亮显示「待报销」）和 `[优惠]`（仅非报销态显示，填了优惠显示 `省 ¥X`）。
    - **彻底删除 `[微信支付/直付]` 渠道胶囊**。前 5 个胶囊（标签/日期/账户/报销/优惠）按现有尺寸估算总宽超过 360dp，支持横滑但最常用的「日期 / 工商银行 / 报销」靠前完整可见，不再有渠道词截断在最外沿的残缺感。
- **数字键盘（`EditorCompactKeypad.kt`）去掉「再记」、拉宽「完成」主键**：
  - 修改第 4 行（原 `再记 | 0 | . | 完成`，第 117-152 行）为 **3 个子项**：`DigitKey("0", ..., Modifier.weight(1f))` + `DigitKey(".", ..., Modifier.weight(1f))` + 「完成」`KeypadTile(..., modifier = Modifier.weight(2.18f))`。
  - 布局效果：左下角直接是 `0`（与上方 `7` 左对齐），第二格是 `.`（与上方 `8` 对齐），右侧横跨原第 3、4 列全部宽度的是醒目的实心主色 **「完成」**（含运算符时显示 `=`，右边缘与上方退格键/运算符簇右边缘精确对齐）。删除左下角「再记」键，主提交按钮面积扩大一倍多。
  - 第 1~3 行的数字键、`⌫`、`+ -`、`× ÷` 位置与尺寸全部不动。
  - `TransactionEditorSheet.kt` 同步清理：删除 `submitKeypad` 的 `closeAfter` 参数与 `onSaveAndMore` 回调，`submitKeypad` 固定保存成功后关闭弹窗（`closeAfter = true` 逻辑内联）；含运算符按 `=` 求值（`onEvaluateOrConfirm`）逻辑保持不变。

### 3.5 账单详情页：退款说明、「删除记录」改名与孤儿退款原子修复（**确定纳入本次**）

1. **「记录退款」文案与默认退回账户说明**（`TransactionDetailActions.kt` 的 `RefundActionCard`，约第 81-135 行）：
   - 代码实证：当前退款默认账户 `accountId` 初值就是 `tx.primaryAccountId`（原扣款资金账户），**并不是写死退回微信**；只是界面上方一排无标题的账户胶囊让用户看不懂“退到哪里”。
   - 改法：
     - 标题（第 100 行原为「记录退款（扣减原支出）」）改为 **「记录退款」**（说明文案放到下方统一讲清，标题不再塞括号）。
     - 账户横滑胶囊上方加一行标签 **`退款到账户`**（默认选中 `tx.primaryAccountId` 对应账户，即原扣款账户，如「工商银行」）。
     - 标题或标签下方加一行 `bodySmall` 浅灰说明：`仅记账：将退款金额加回所选账户并冲减支出，不会自动向商家发起退款。`
2. **「撤销并删除」改名与确认文案说人话**（`TransactionDetailSheet.kt:181-205`）：
   - 底栏按钮（第 204 行）：「撤销并删除」→ **「删除记录」**。
   - 确认卡标题（第 187 行）：「确认撤销并删除这笔账单？」→ **「确认删除这条记录？」**。
   - 确认按钮（第 195 行）：「确认撤销」→ **「确认删除」**（保留 `destructive = true` 红色样式）。
   - 确认说明正文（第 189 行）改为按 `tx.kind` 分支生成的准确文案（金额用 `tx.displayAmount.absolute.format()`，账户名用 `tx.primaryAccountName ?: "对应账户"`）：
     - `EXPENSE`：`删除后，实付金额 ¥X 将退回「账户名」，本月支出同步减少。删除后可在底部提示中点「撤销」恢复。`
     - `INCOME`：`删除后，「账户名」将扣减 ¥X，本月收入同步减少。删除后可在底部提示中点「撤销」恢复。`
     - 其他类型（转账/还款/退款/报销/往来等）：`删除后该笔记录将从明细中移除，相关账户余额与统计会自动回退。删除后可在底部提示中点「撤销」恢复。`
   - **关联退款警告（直接复用已有 `refundState` 参数，零新增调用点参数）**：
     - `TransactionDetailSheet` 已经接收 `refundState: LinkedRefundState?`，其字段为 `refundedAmount: Money`、`refundCount: Int`、`isFullyRefunded: Boolean`（已核实 `ClosedLoopEngine.kt:11-21`）。
     - 当 `refundState != null && refundState.refundCount > 0` 时，在确认说明下方追加一行 `colors.danger`（或 `colors.warning`）小字：
       `注意：该账单已关联 ${refundState.refundCount} 笔退款（共 ${refundState.refundedAmount.format()}），删除时将一并删除这些退款记录，撤销时可一并恢复。`
     - 这样 `HomeScreen`、`AccountsScreen`、`AnalyticsScreen` 三个调用点**不需要为警告文案改传参**（它们本来就已经传了 `refundState = state.refundStates[tx.id]`）。
3. **孤儿退款原子软删与批量原子恢复**（核心账务 bug 修复）：
   - 现状根因：`FolioViewModel.deleteTransaction`（213-217 行）只调 `repo.deleteTransaction(txId)` 软删原单；关联退款（`linked_tx_id = 原单id AND tx_kind = 'REFUND'`）仍是 `deleted_at IS NULL` 活跃状态。结果是原消费没了、退款还在——资金账户白白多出一笔退款入账（余额虚增），月度支出统计还被反向多减一笔。另外 `undoEvent`（205-211 行）两个分支都没调 `cloudSyncRepo.scheduleAutoSync()`，撤销删除/撤销记账后云同步不会感知。
   - 改动落点（把事务逻辑放进 `FolioDao` 的 `@Transaction` 默认方法里，`FolioRepository` 只做 1~3 行薄转发，避免 `FolioRepository.kt` 超 400 行）：
     - `FolioDao.kt` 在现有 `softDeleteTransaction` / `restoreTransaction`（126-130 行）附近新增：
       1) 活跃子退款查询：
          `@Query("SELECT id FROM transactions WHERE linked_tx_id = :originalTxId AND tx_kind = 'REFUND' AND deleted_at IS NULL")`
          `suspend fun findActiveRefundIdsForOriginal(originalTxId: String): List<String>`
       2) 单条软删 SQL 保留不动（`softDeleteTransaction(txId, deletedAt, hlc)`、`restoreTransaction(txId, hlc)` 已存在，都会更新 `deleted_at` 与 `updated_hlc`）。再加一个按 id 列表批量恢复的 `@Query`：
          `UPDATE transactions SET deleted_at = NULL, updated_hlc = :hlc WHERE id IN (:txIds)`
          （注意 Room 的 `IN (:txIds)` 参数类型为 `List<String>`，空列表前先判空 `if (txIds.isEmpty()) return`）。
       3) 原子连带软删方法（返回所有被软删的 id，供撤销用）：
          ```kotlin
          @Transaction
          suspend fun softDeleteWithRefunds(originalTxId: String, deletedAt: Long, hlc: String): List<String> {
              val refundIds = findActiveRefundIdsForOriginal(originalTxId)
              softDeleteTransaction(originalTxId, deletedAt, hlc)
              for (id in refundIds) softDeleteTransaction(id, deletedAt, hlc)
              return listOf(originalTxId) + refundIds
          }
          ```
       4) 原子批量恢复方法（同一个 `hlc`、单事务恢复，保证原单与退款要么全回来要么都不回来）：
          ```kotlin
          @Transaction
          suspend fun restoreTransactionsBatch(txIds: List<String>, hlc: String) {
              if (txIds.isEmpty()) return
              restoreTransactionsByIds(txIds, hlc)
          }
          ```
          （`restoreTransactionsByIds` 就是上面的 `@Query("UPDATE transactions SET deleted_at = NULL, updated_hlc = :hlc WHERE id IN (:txIds)")` 方法；为避免在循环里逐笔调 suspend 也可以用现成的循环 `for (id in txIds) restoreTransaction(id, hlc)`，同样在同一 `@Transaction` 内，两种写法择一即可。）
     - `FolioRepository.kt`（232-233 行处）调整薄封装（**保留 `restoreTransaction(txId)` 原签名**，其他地方可能用到；`deleteTransaction` 改为返回受影响 id 列表）：
       - `suspend fun deleteTransactionWithRefunds(txId: String): List<String> = dao.softDeleteWithRefunds(txId, System.currentTimeMillis(), HlcClock.now())`
       - 保留原 `suspend fun deleteTransaction(txId: String)` 不动（已核实全局唯一外部调用方就是 `FolioViewModel.kt:214` 和 `undoEvent` 第 209 行“撤销刚才的记账”——**注意「撤销刚才的记账」只删刚建的新单，新单不可能已有退款，走原 `deleteTransaction` 单删即可，或统一走连带删都安全；建议撤销新增分支保持 `repo.deleteTransaction(it)` 不变**）。
       - 新增 `suspend fun restoreTransactionsBatch(txIds: List<String>) = dao.restoreTransactionsBatch(txIds, HlcClock.now())`。
     - `FolioViewModel.kt`：
       - `deleteTransaction(txId, title)` 改为 `launchGuarded("删除失败") { val ids = repo.deleteTransactionWithRefunds(txId); cloudSyncRepo.scheduleAutoSync(); _toastEvent.value = UndoEvent(msg, ids, true) }`（`UndoEvent` 的 `undoTxIds` 放进全部受影响 id：原单 + 所有连带软删的退款）。
       - `undoEvent(event)` 的 `isDeleteUndo` 分支改为：`repo.restoreTransactionsBatch(event.undoTxIds)`（一次原子批量恢复全部 id），成功后 `cloudSyncRepo.scheduleAutoSync()`，再 `_toastEvent.value = UndoEvent("已撤销删除")`；`else`（撤销刚才的记账）分支保持逐笔 `repo.deleteTransaction(it)`，末尾也补 `cloudSyncRepo.scheduleAutoSync()`。为压缩 `FolioViewModel` 行数（见 3.6 与第 4 节红线），该方法体写紧凑但不要压成难读的一整行。
   - **入口覆盖说明（重要事实，已 Grep 核实）**：全局软删用户账单的入口只有 `FolioViewModel.deleteTransaction`（首页左滑 `HomeScreen.kt:179` 与详情页「删除记录」都走它）。改这一处即可同时覆盖左滑删除和详情删除，**不存在第二条漏网删除路径**。

---

### 3.6 完整「编辑已有账单」功能（**老板 Q3 已拍板：本次一起做**）

#### 3.6.1 支持范围与边界（宁缺毋滥，不碰复杂分录）
- **v1 仅支持编辑 `tx.kind == TransactionKind.EXPENSE` 和 `tx.kind == TransactionKind.INCOME`**（覆盖 99% 的“记错金额、选错卡、选错分类、备注写错、日期记错”场景）。
- **其他类型（转账 TRANSFER、信用卡还款 REPAYMENT、退款 REFUND、报销垫付 REIMBURSE_ADVANCE、借贷 LEND/BORROW、AA、余额调整等）一律不显示「编辑」按钮**——这些交易涉及多账户双向分录、关联单 `linkedTxId` 或状态机联动，强行用收支草稿覆盖会破坏账务。用户看到没有「编辑」按钮是符合预期的安全收敛。
- **底层红线**：
  - **不改 `TransactionEditorSheet.kt`（新建页）的现有职责**——它是多模式快速录入器（文字/键盘/多 Tab/AI），把编辑态硬塞进去会让它重新暴涨超 350 行并引入一堆模式冲突。编辑功能用**独立新文件 `EditTransactionSheet.kt`** 承载，复用现成原子组件。
  - 编辑保存后**保持原交易 ID 不变**（`id = tx.id`），这样已关联的退款（`linked_tx_id` 指向它）、预算统计、列表动画高亮都不受影响。

#### 3.6.2 数据层与领域事实（已逐项读源码核实，审查者可对照）
- `Money` 精度（`core-ledger/.../Money.kt`）：
  - `SCALE = 10_000L`（内部最小单位是万分之一元，不是分！展示时 `format()` 四舍五入到分）。
  - `Money.parse(raw: String): Money?` 可解析 `"25.5"`、`"¥1,234.56"` 等字符串，返回 `null` 表示非法。
  - `money.formatPlainInput(): String` 输出不带千分位和 `¥` 的纯数字字符串（如 `"25.5"`），**专门用于回填输入框**。
  - `money.absolute` 取绝对值、`money.isPositive` 判断是否 `> 0`、`Money` 支持 `+` `-` 与 `compareTo` 比较大小。
- **优惠 `discount` 的真实口径（极易踩坑，已核实！）**：
  - `LedgerEngine.expense`（`LedgerEngine.kt:55-91`）生成的 postings 只有 `paymentAccountId: -amount` 和 `expenseCategoryId: +amount`，**`discount` 只是存在交易上的附加元数据（引擎只校验非负），不会自动从 `amount` 里扣减**。`buildEditorDraft`（`EditorManualPanels.kt:263`）也是直接把用户输入的实付金额 `amount` 传给 `LedgerEngine.expense(..., discount = entryDiscount)`。
  - 因此 `tx.displayAmount.absolute` **就是实际扣款金额**（分录金额），`tx.discount` 是单独记录的优惠备注。
  - 推论：
    - 编辑框的「金额」预填 **`tx.displayAmount.absolute.formatPlainInput()`**，**千万不要加 `tx.discount`**（`TransactionDetailSheet.kt:120` 写 `originalPrice = displayAmount.absolute + discount` 只是详情页展示“原价”的文案算法，不能拿来当扣款分录额，否则会重复加优惠导致扣款变多！）。
    - 传给 `LedgerEngine.expense` 的 `amount` 就是这个实付金额，`discount` 传用户编辑后的优惠金额（原值预填 `tx.discount`）。
- `LedgerEngine.expense` 与 `LedgerEngine.income` 均支持末尾命名参数 `id: String = UuidV7.next(occurredAt)`、`payee`、`note`；`expense` 额外支持 `discount`、`postedAt`、`excludeFromBudget`、`excludeFromStats`。传 `id = tx.id` 即可产出原 ID 的草稿。`LedgerEngine.validate` 会校验借贷平衡与金额为正（`LedgerEngine.validate(draft)` 返回 `DraftTransaction`）。
- `FolioDao` 已有现成方法可直接组合：
  - `insertTransaction`（`@Insert(onConflict = REPLACE)`，主键 `id` 相同则覆盖 `transactions` 行；`@Transaction` 内先删 postings 再插新 postings，**无 FK 冲突风险**，因为 `postings.transaction_id` 引用的是保留不变的 `transactions.id`）。
  - `saveTransaction(tx, postings)`（`FolioDao.kt:94-99` 已是 `@Transaction`：REPLACE 主表 → 按 `transaction_id` 删旧 postings → 插新 postings）。
  - `setTagsForTransaction(txId, tagIds)`（`FolioDao.kt:168-174` 已是 `@Transaction`：先 `DELETE FROM transaction_tags WHERE transaction_id = :txId` 再插非空标签——**传空列表就会清空该账单所有标签**，正好满足“清空标签保存必须生效”）。
  - `TransactionEntity` 字段（`Entities.kt:65-83`）：
    `id, ledgerId, txKind, occurredAt, postedAt, payee, note, paymentChannel, discountMinor, source, externalId, linkedTxId, reimburseStatus, excludeFromBudget, excludeFromStats, updatedHlc, deletedAt`。
  - `FolioRepository.toDbEntities(draft, hlc)`（`FolioRepository.kt:348-359`，`private`）会调 `LedgerEngine.validate(draft)` 并构造 `TransactionEntity`（注意它用 `draft.source`、`draft.externalId` 等草稿字段，而 `LedgerEngine.expense` 默认 `source = MANUAL`、`externalId = null`！）以及新 `PostingEntity` 列表（每条 posting 生成新 UUID，因为旧 postings 同事务先删后插，主键全新无冲突）。
  - **云同步与防重兼容关键**：`transactions` 表通过 `updated_hlc`（HLC 逻辑时钟字符串）做增量云同步，**任何编辑更新都必须把 `updated_hlc` 设为新的 `HlcClock.now()`**，并在保存成功后调 `cloudSyncRepo.scheduleAutoSync()`。同时必须保留原记录的 `source`（如 CSV 导入来源）、`externalId`（外部账单唯一 ID，`FolioDao.getAllExternalIds` 靠它防重复导入，若被覆盖成 `null`，用户下次再导同一份 CSV 就会把这笔账重复导入！）、`linkedTxId`、`postedAt`（入账时间）、`reimburseStatus`、`excludeFromBudget`、`excludeFromStats` 以及原 `ledgerId`。

#### 3.6.3 DAO 与 Repository 层改动（严格守行数红线）
- `FolioDao.kt` 新增（放在 `saveTransaction` 附近）：
  1) 按 id 查实体（含已软删判断用）：
     `@Query("SELECT * FROM transactions WHERE id = :txId") suspend fun getTransactionEntityById(txId: String): TransactionEntity?`
  2) 原子更新交易主表 + 分录 + 标签（一次 Room 事务，**无论 `tagIds` 是否为空都执行标签重设**）：
     ```kotlin
     @Transaction
     suspend fun updateTransactionWithTags(tx: TransactionEntity, postings: List<PostingEntity>, tagIds: List<String>) {
         saveTransaction(tx, postings)
         setTagsForTransaction(tx.id, tagIds)
     }
     ```
- `FolioRepository.kt` 新增薄方法（约 20 行，`toDbEntities` 已是本类 `private` 成员，直接调用即可，不用把它改 `public`）：
  ```kotlin
  suspend fun updateTransaction(draft: DraftTransaction, tagIds: List<String>) {
      val existing = dao.getTransactionEntityById(draft.id)
          ?: throw IllegalStateException("该账单不存在或已被删除")
      check(existing.deletedAt == null) { "该账单已被删除，无法编辑" }
      val hlc = HlcClock.now()
      val (built, postings) = toDbEntities(draft.copy(ledgerId = existing.ledgerId, paymentChannel = PaymentChannel.NONE), hlc)
      val merged = built.copy(
          ledgerId = existing.ledgerId,
          postedAt = existing.postedAt,
          paymentChannel = "NONE",
          source = existing.source,
          externalId = existing.externalId,
          linkedTxId = existing.linkedTxId,
          reimburseStatus = existing.reimburseStatus,
          excludeFromBudget = existing.excludeFromBudget,
          excludeFromStats = existing.excludeFromStats,
      )
      dao.updateTransactionWithTags(merged, postings, tagIds)
  }
  ```
  （注：`PaymentChannel` 在 `FolioRepository.kt` 若未 import 则补 `import app.folio.core.ledger.PaymentChannel`。）
- 说明：`toDbEntities` 生成的 `postings` 已基于合并后的 `draft` 建好，上面 `merged.copy` 只覆盖主表元数据字段、不动 `postings`，因此不会破坏借贷平衡（`excludeFromBudget`/`excludeFromStats` 等本来就是主表标志位）。`draft` 本身由 UI 层用 `LedgerEngine.expense`/`income` 构造，已带 `excludeFromBudget = tx.excludeFromBudget, excludeFromStats = tx.excludeFromStats`（`expense` 支持这两个参数，`income` 不支持则由上面 `merged.copy` 从 `existing` 回填），双保险一致。

#### 3.6.4 ViewModel 方法与 `FolioViewModel.kt` 399 行红线处理（必看！）
- `FolioViewModel.kt` 当前实测 **399 行**，距 `ARCHITECTURE_RULES.md` 的 400 行强制拆分红线只差 1 行！本次还要删掉 `rememberChannel` 参数（约省 3~5 行），但要新增 `updateTransaction` 和改 `deleteTransaction`/`undoEvent`，**绝不能突破 400 行，目标控制在 ≤390 行**。
- 新增 ViewModel 方法（标准 UDF，与现有 `createRefund` 同款写法）：
  ```kotlin
  fun updateTransaction(draft: DraftTransaction, tagIds: List<String>, onSuccess: () -> Unit = {}) {
      launchGuarded("修改保存失败") {
          repo.updateTransaction(draft, tagIds)
          cloudSyncRepo.scheduleAutoSync()
          _lastInsertedTxId.value = draft.id
          _toastEvent.value = UndoEvent("已保存修改")
          onSuccess()
      }
  }
  ```
- **行数控制策略（按顺序二选一，优先 A）**：
  - **方案 A（不新建文件、纯靠清理减重）**：本次 `TransactionEditorSheet` / `EditorManualPanels` / `AiQuickEntryRepository` 去掉 `channel` 后，检查 `FolioViewModel` 中所有因去掉 `rememberChannel` 而能合并简写的表达式（例如 `commitTransactions` 的 `drafts.map { repo.commitDraft(it.copy(ledgerId = ledgerId, paymentChannel = PaymentChannel.NONE), tagIds) }` 可写成一行），并确认 399 行中第 399 行后是空行（实测文件 399 行内容 + 第 400 行为末尾换行）。若写完 3.5 和 3.6 后实测总行数 ≤390，**无需拆文件**。
  - **方案 B（兜底，仅当 A 压不到 ≤390 时启用）**：把交易写操作 `commitTransactions`、`undoEvent`、`deleteTransaction`、`createRefund`、`updateTransaction` 整块搬到同包新文件 `app/src/main/java/app/folio/ui/FolioViewModelTxOps.kt`（声明 `internal fun FolioViewModel.commitTransactions(...)` 等扩展函数），并把 `FolioViewModel` 中仅这几个函数用到的 `private val repo`、`private val cloudSyncRepo`、`private val preferences`、`private val currentLedgerId` 和 `launchGuarded`/`launch` 改为 `internal`（改动最小化，不多开放其他私有字段）。若启用方案 B，该新文件也在白名单内（见第 4 节），需同步在 `review.patch` 里以新增文件呈现。**只要方案 A 能达标就不拆**，保持改动最小。

#### 3.6.5 回调链路（UDF，一处接线、三页通用）
已核实代码事实：
- `TransactionDetailSheet` 被 3 个页面调用，**全部已经传入 `state: FolioUiState` 和 `refundState`**，而 `FolioUiState.tags`（`FolioUiState.kt:51`）就是 `List<TagModel>`：
  - `HomeScreen.kt:188`（`HomeScreen` 签名在 42-61 行，已有 `onDeleteTx` 等参数）
  - `AccountsScreen.kt:287`（`AccountsScreen` 签名在 38-52 行，已有 `onDeleteTx`）
  - `AnalyticsScreen.kt:177`（`AnalyticsScreen` 签名在 35-49 行，已有 `onDeleteTx`）
- 三个页面调 `TransactionDetailSheet` 时都传了 `onDelete = { onDeleteTx(tx.id, tx.title); inspectingTx = null }`，`inspectingTx` 是各页面 `remember { mutableStateOf<TransactionItem?>(null) }` 保存的 **`TransactionItem` 对象快照**（不是按 id 实时查的）！**这点非常重要**：如果编辑保存后不关闭详情弹窗，`inspectingTx` 还是旧快照，用户会以为没改上。因此**编辑保存成功后必须同时关闭编辑弹窗与详情弹窗**，让用户回到列表看到已经更新的那条记录（高亮闪烁由 `_lastInsertedTxId` 触发，`HomeScreen` 本来就有 `lastInsertedTxIdFlow` 高亮机制）。
- 三个页面 `state.allTransactions`（或 `state.transactions`）里存有全量 `TransactionItem`，保存后 Flow 自动刷新列表数据。

**具体接线（涉及 6 个文件：`FolioViewModel.kt`、`MainActivity.kt`、三个 Screen、`TransactionDetailSheet.kt`，全部在白名单内）**：
1. `FolioViewModel.kt`：新增 `fun updateTransaction(draft: DraftTransaction, tagIds: List<String>, onSuccess: () -> Unit = {})`。
2. `MainActivity.kt`（已核实第 194-261 行）：
   - `HomeScreen(...)`、`AnalyticsScreen(...)`、`AccountsScreen(...)` 三个调用块各加一行：
     `onUpdateTx = { d, t, done -> vm.updateTransaction(d, t, done) },`
   - 类型约定：链路上统一用三参函数类型 `(DraftTransaction, List<String>, () -> Unit) -> Unit`（第三个参数是“写库成功后的回调 `onSuccess`”）。**不要直接写 `vm::updateTransaction` 方法引用**（带默认参数的函数引用在 Kotlin 中不能直接适配为 2 参函数类型），统一写上面的显式三参 lambda。`MainActivity` 除这 3 行外**零改动**。
3. `HomeScreen.kt`、`AccountsScreen.kt`、`AnalyticsScreen.kt` 三处各自只做两件小事：
   - 函数参数列表在 `onDeleteTx: (String, String?) -> Unit,` 下方加：
     `onUpdateTx: (DraftTransaction, List<String>, () -> Unit) -> Unit,`（注意补 `DraftTransaction` 的 import `app.folio.core.ledger.DraftTransaction`，若未导入）。
   - `TransactionDetailSheet(...)` 调用处加两行：
     `tags = state.tags,`
     `onUpdateTx = onUpdateTx,`
4. `TransactionDetailSheet.kt` 新增可选参数（带默认值，向后兼容）：
   - `tags: List<TagModel> = emptyList(),`（`TagModel` 若未 import 则补 `app.folio.data.repo.TagModel`）
   - `onUpdateTx: ((DraftTransaction, List<String>, () -> Unit) -> Unit)? = null,`
   - 内部新增状态：`var showEditSheet by remember(tx.id) { mutableStateOf(false) }`；同时把 `actionMode` 改为 `remember(tx.id) { mutableStateOf<String?>(null) }`（避免同一弹窗位置切换不同交易时残留状态）。
   - 「编辑」按钮可见条件：
     `val canEdit = onUpdateTx != null && (tx.kind == TransactionKind.EXPENSE || tx.kind == TransactionKind.INCOME)`
   - **底部按钮排布**（替换现在 199-206 行的单一 `Row`，避免三个按钮挤一行字被压扁）：
     - `confirmDelete` 分支保持第 3.5 节的新文案与「取消 / 确认删除」不变。
     - 非 `confirmDelete` 分支改为 `Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm))`：
       - 第一行 `Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.sm))`：
         - `if (canEdit)`：`SoftActionButton("编辑", { showEditSheet = true }, Modifier.weight(1f), icon = FolioIcons.Edit, height = 48.dp)`（`FolioIcons.Edit` 已核实存在于 `FolioIcons.kt:52`）。
         - `if (canRefund)`：`SoftActionButton("记录退款", { actionMode = "refund" }, Modifier.weight(1f), icon = FolioIcons.Refund, height = 48.dp)`。
       - 第二行：`SoftActionButton("删除记录", { confirmDelete = true }, Modifier.fillMaxWidth(), icon = FolioIcons.Delete, destructive = true, height = 44.dp)`。
     - （退款/报销输入面板 `actionMode != null` 时原有分支逻辑不变，只改最外层默认按钮区布局。）
   - **挂载方式（重要：详情主弹窗与编辑主弹窗互斥渲染，绝不叠加两个 `ModalBottomSheet`）**：
     已核实 `FolioBottomSheet` 底层是 Material3 `ModalBottomSheet`（独立窗口）。把 `TransactionDetailSheet` 主体包成：
     - 当 `showEditSheet == false` 时：照常渲染原来的 `FolioBottomSheet(onDismiss) { ...详情全部内容（含按钮区）... }`。
     - 当 `showEditSheet == true` 时：**不渲染**详情 `FolioBottomSheet`，只渲染：
       ```kotlin
       EditTransactionSheet(
           tx = tx,
           accounts = accounts,
           tags = tags,
           refundState = refundState,
           onDismiss = { showEditSheet = false },
           onSave = { draft, tagIds ->
               onUpdateTx?.invoke(draft, tagIds) {
                   showEditSheet = false
                   onDismiss()
               }
           },
       )
       ```
     - 这样的好处：屏幕上**始终只有一个主弹窗**；用户在编辑页点「取消」或下滑关闭（`showEditSheet = false`）会**自然退回详情页**；只有写库成功回调触发时才 `showEditSheet = false; onDismiss()` 一起关掉回到列表（避免 `inspectingTx` 旧快照继续显示改前数据）；`EditTransactionSheet` 内部的日期/标签/账户子弹窗层级关系与现有 `TransactionEditorSheet` 完全一致，无窗口层级冲突。

#### 3.6.6 新文件 `app/src/main/java/app/folio/ui/editor/EditTransactionSheet.kt`（目标 ≤300 行）
- 包名：`package app.folio.ui.editor`（这样直接调用同包的 `EditorCategoryGrid`、`DateTimePickerSheet`、`TagPickerSheet`、`DiscountInputSheet`、`AccountQuickPickerSheet`，**无需跨包改可见性**，也**严禁 import 任何 Room/DAO**）。
- **函数签名**：
  ```kotlin
  @Composable
  fun EditTransactionSheet(
      tx: TransactionItem,
      accounts: List<AccountModel>,
      tags: List<TagModel>,
      refundState: LinkedRefundState?,
      onDismiss: () -> Unit,
      onSave: (DraftTransaction, List<String>) -> Unit,
  )
  ```
  **回调类型统一约定（与 3.6.5 完全一致，照抄不踩 Kotlin 函数引用坑）**：
  - `MainActivity` → `HomeScreen`/`AccountsScreen`/`AnalyticsScreen`：`onUpdateTx: (DraftTransaction, List<String>, () -> Unit) -> Unit`，`MainActivity` 传 `onUpdateTx = { d, t, done -> vm.updateTransaction(d, t, done) }`。
  - `HomeScreen`/`AccountsScreen`/`AnalyticsScreen` → `TransactionDetailSheet`：`onUpdateTx: ((DraftTransaction, List<String>, () -> Unit) -> Unit)? = null`，传 `onUpdateTx = onUpdateTx`。
  - `TransactionDetailSheet` → `EditTransactionSheet`：`EditTransactionSheet` 只暴露 `onSave: (DraftTransaction, List<String>) -> Unit`；`TransactionDetailSheet` 在挂载处写 `onSave = { draft, tagIds -> onUpdateTx?.invoke(draft, tagIds) { showEditSheet = false; onDismiss() } }`（三参转二参在这一处完成）。编辑弹窗内部点击「保存修改」先跑本地校验，通过后调 `onSave(draft, tagIds.toList())`，弹窗关闭完全由写库成功后的回调触发。
- **预填状态（`remember(tx.id) { ... }`）**：
  - 金额字符串：`amountInput = remember(tx.id) { mutableStateOf(tx.displayAmount.absolute.formatPlainInput()) }`（注意 `Money` 最小精度 4 位小数，`Money.parse` 支持解析后重新生成；输入键盘用系统数字键盘 `KeyboardOptions(keyboardType = KeyboardType.Decimal)`，允许直接改数字，不必再接自定义四则键盘，保持编辑页轻量）。
  - 资金账户：`accountId = remember(tx.id) { mutableStateOf(tx.primaryAccountId.orEmpty()) }`。
  - 分类：`categoryId = remember(tx.id) { mutableStateOf(tx.primaryCategoryId.orEmpty()) }`。
  - 备注：`note = remember(tx.id) { mutableStateOf(tx.note.orEmpty()) }`（若 `tx.payee` 非空且 `note` 为空，备注框保持 `note` 即可，`payee` 在构建草稿时原样回填 `payee = tx.payee` 保留不丢）。
  - 日期时间：`chosenDateTime = remember(tx.id) { mutableStateOf(LocalDateTime.ofInstant(Instant.ofEpochMilli(tx.occurredAt), ZoneId.systemDefault())) }`。
  - 优惠（仅 `tx.kind == EXPENSE`）：`discount = remember(tx.id) { mutableStateOf(tx.discount) }`。
  - 标签：`selectedTagIds = remember(tx.id) { mutableStateOf(tx.tags.map { it.id }.toSet()) }`。
  - 错误提示：`errorMsg = remember(tx.id) { mutableStateOf<String?>(null) }`。
  - 子弹窗开关：`showAccountSheet`、`showDateSheet`、`showTagSheet`、`showDiscountSheet` 四个 `mutableStateOf(false)`（**key 都用 `remember(tx.id)`**，或统一 `remember { ... }` 因为弹窗随 `tx` 打开/销毁，二者皆可）。
- **页面布局（放在 `FolioBottomSheet(onDismiss)` 内；`FolioBottomSheet` 底层已是 `skipPartiallyExpanded = true` 的 `ModalBottomSheet`，内容用 `Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md), verticalArrangement = Arrangement.spacedBy(FolioSpacing.md))` 包裹，防止小屏/横屏溢出）**：
  1. 标题行：左侧「编辑账单」（`headlineSmall`），右侧或下方显示类型小胶囊（「支出」或「收入」，只读、不允许在编辑页跨类型改收支，避免改错资金性质）。
  2. 金额输入卡（`FolioCard` 或简洁圆角容器）：标签「实付金额」（支出）/「收入金额」（收入），中间大号 `BasicTextField`（`36.sp` Bold + `FolioTabularFeatures`，`¥` 前缀，右对齐或居中，背景透明，光标色主题色），下方或旁边（仅支出）放 `[优惠 ¥0.00]` 胶囊点击打开 `DiscountInputSheet`。
  3. 分类选择区：标题「分类」，`accounts.filter { it.type == (if (isExpense) AccountType.EXPENSE else AccountType.INCOME) }` 作为分类列表；直接复用 `EditorCategoryGrid(categories, selectedCatId = categoryId, onSelect = { categoryId = it })`（已确认 `EditorCategoryGrid` 签名是 `(categories: List<AccountModel>, selectedCatId: String, onSelect: (String) -> Unit)`，且在 `EditorManualPanels.kt` 为 `internal` 同模块可调；因其高度是 `Modifier.fillMaxSize()` 的 `LazyVerticalGrid`，外层给它固定高度 `Modifier.heightIn(max = 190.dp)` 或固定 `height(180.dp)` 防止吃掉整个 BottomSheet 高度——**这一点很重要，不改 `EditorCategoryGrid` 内部 `fillMaxSize` 实现以免影响新建记账页**，直接在外层包固定高度 `Box(Modifier.fillMaxWidth().height(176.dp))` 即可）。
  4. 属性行（用 `FilterPill` 或简洁行项，圆角统一 `FolioRadii.control`）：
     - 账户胶囊：显示 `accounts.firstOrNull { it.id == accountId }?.displayName ?: "选择账户"`，点击弹 `AccountQuickPickerSheet`（传资金账户列表：`accounts.filter { (it.type == AccountType.ASSET || it.type == AccountType.LIABILITY) && it.subType != AccountSubType.RECEIVABLE && it.subType != AccountSubType.PAYABLE }`，和 `TransactionDetailSheet` 的 `fundingAccounts` 过滤规则完全一致，已核实 59-64 行）。
     - 日期胶囊：显示格式化日期时间（复用 `DateTimeFormatter.ofPattern("M月d日 HH:mm")`），点击弹 `DateTimePickerSheet`。
     - 标签胶囊：显示「标签」或「标签 (N)」，点击弹 `TagPickerSheet`。
     - 备注输入框：单行 `OutlinedTextField` 或 `BasicTextField`（圆角 `FolioRadii.control`），占位「备注（可选）」。
  5. 校验与提示区：
     - 若 `errorMsg != null`，红字（`colors.danger`）显示 `errorMsg`。
     - 若支出且有退款（`refundState != null && refundState.refundedAmount.isPositive`），在优惠/金额附近常显一行 `labelSmall` 灰字提示：`该账单已累计退款 ${refundState.refundedAmount.format()}，修改后的金额不能小于已退款金额。`
  6. 底部按钮行：`Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.sm))`：左侧 `SoftActionButton("取消", onDismiss, Modifier.weight(1f), height = 48.dp)` + 右侧 `PrimaryActionButton(label = "保存修改", onClick = { submit() }, modifier = Modifier.weight(2f), height = 48.dp)`（`submit` 定义为本 Composable 内的局部函数 `fun submit() { ... }` 或 lambda `val submit = { ... }`）。

- **本地校验与构建草稿（`submit` 逻辑，全部显式处理错误，严禁空 `catch` 或静默返回）**：
  1. `val amt = Money.parse(amountInput.trim())`；若 `amt == null || !amt.isPositive` → `errorMsg = "请输入大于 0 的有效金额"`，return。
  2. 若 `categoryId.isEmpty()` → `errorMsg = "请选择分类"`，return。
  3. 若 `accountId.isEmpty()` → `errorMsg = "请选择资金账户"`，return。
  4. 若支出且 `discount >= amt`（优惠大于等于实付金额不合常理，尽管引擎允许非负 discount，拦截一下提示 `errorMsg = "优惠金额不能大于或等于实付金额"` 并 return——若原单优惠为 0 则不会误伤）。
  5. 若支出且 `refundState != null && amt < refundState.refundedAmount` → `errorMsg = "修改后的金额不能小于已退款金额 ${refundState.refundedAmount.format()}"`，return。（防止把已全额退 10 元的单改成 5 元，导致净支出变 -5 元、退款冲减超过原支出。）
  6. `val ts = chosenDateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()`。
  7. 用 `runCatching` 构造草稿（把引擎校验异常显式转成 `errorMsg` 显示，不吞错）：
     - **账本 ID 说明**：`TransactionItem` 不含 `ledgerId` 字段，UI 层构造草稿时用 `SeedData.DEFAULT_LEDGER_ID` 作占位即可——`FolioRepository.updateTransaction` 内已经通过 `draft.copy(ledgerId = existing.ledgerId, ...)` 强制从数据库原记录回填真实 `ledgerId`，不会串账本；`LedgerEngine.expense` 只校验金额正负、账户不同与分录平衡，不校验 `ledgerId`。
     - 支出完整参数：
       `LedgerEngine.expense(ledgerId = SeedData.DEFAULT_LEDGER_ID, occurredAt = ts, paymentAccountId = accountId, expenseCategoryId = categoryId, amount = amt, discount = discount, paymentChannel = PaymentChannel.NONE, payee = tx.payee, note = note.trim().ifEmpty { null }, excludeFromBudget = tx.excludeFromBudget, excludeFromStats = tx.excludeFromStats, id = tx.id)`
     - 收入完整参数：
       `LedgerEngine.income(ledgerId = SeedData.DEFAULT_LEDGER_ID, occurredAt = ts, targetAccountId = accountId, incomeCategoryId = categoryId, amount = amt, paymentChannel = PaymentChannel.NONE, payee = tx.payee, note = note.trim().ifEmpty { null }, id = tx.id)`
     - `runCatching { ... }.onSuccess { errorMsg = null; onSave(it, selectedTagIds.toList()) }.onFailure { errorMsg = it.message ?: "账单数据校验未通过" }`。
     - **注意 `LedgerEngine.expense` 内部 `requirePositive` 抛的是 `IllegalArgumentException` 还是 `LedgerValidationException`**：两者都是 `RuntimeException`（Throwable），`runCatching` 能接住并显示其 `message`（中文提示如「消费金额必须大于 0」），符合要求。
  8. 编辑弹窗挂载的子弹窗（参数签名均已核实）：
     - `if (showDateSheet) DateTimePickerSheet(chosenDateTime, { showDateSheet = false }) { chosenDateTime = it; showDateSheet = false }`（签名为 `(initial, onDismiss, onConfirm)`）。
     - `if (showTagSheet) TagPickerSheet(tags, selectedTagIds, { id -> selectedTagIds = if (id in selectedTagIds) selectedTagIds - id else selectedTagIds + id }, { _, _ -> Result.failure(IllegalStateException("新建标签请到快速记账页操作")) }) { showTagSheet = false }`（签名为 `(tags, selectedTagIds, onToggleTag, onCreateTag, onDismiss)`；本期不在编辑弹窗内重复做新建标签入口，`TagPickerSheet` 内部会把自己 `err` 显示出来，不会崩）。
     - `if (showDiscountSheet) DiscountInputSheet(discount, { showDiscountSheet = false }) { discount = it; showDiscountSheet = false }`（签名为 `(initialDiscount, onDismiss, onApply)`）。
     - `if (showAccountSheet) AccountQuickPickerSheet(fundingAccounts, accountId, { accountId = it; showAccountSheet = false }) { showAccountSheet = false }`（签名为 `(accounts, selectedAccountId, onSelect, onDismiss)`，`fundingAccounts` 为上面第 4 步定义的局部过滤列表）。
  - 组件签名均已核实（位置参数或命名参数照下面写即可，不会编译错）：
    - `SoftActionButton(label, onClick, modifier = ..., icon = ..., secondary = ..., destructive = ..., enabled = ..., height = ..., cornerRadius = ...)`（`CopilotChrome.kt:138`）。
    - `PrimaryActionButton(label, onClick, modifier = ..., enabled = ..., icon = ..., height = ..., cornerRadius = ...)`（`FolioComponents.kt:226`）。例：`PrimaryActionButton(label = "保存修改", onClick = { submit() }, modifier = Modifier.weight(2f), height = 48.dp)`。
  - 行数保护：主 Composable 若超过 80 行，把「金额与优惠卡」「属性胶囊与备注区」「底部按钮」抽成该文件内的 2~3 个 `private @Composable` 函数，保证每个函数 ≤80 行、整文件 ≤300 行。

---

## 4. 改动文件白名单与行数红线（遵守 `ARCHITECTURE_RULES.md`）

> **白名单范围 = 只允许修改下表列出的文件 + 新建下表列出的新文件。** 除下表外的任何 `.kt` 文件（尤其是 `core-ledger/**`、测试文件、`Entities.kt`、`FolioDatabase.kt`、`AiQuickEntry` 的 UI 卡片等）**一律零改动**。表内 `现状行数` 是写规划时实测值，若新线程动工前有出入以当时基线快照为准并在汇报里注明。

| # | 文件路径（相对仓库根） | 现状行数 | 本次改动内容 | 预期行数红线 |
|---|---|---|---|---|
| 1 | `app/src/main/java/app/folio/data/repo/LedgerModels.kt` | 269 | 支出副标题去掉 `channel.label` 拼接，只显示资金账户名 | ≤269 |
| 2 | `app/src/main/java/app/folio/data/prefs/FolioPreferences.kt` | 116 | `lastChannel` 默认改 `NONE`；`rememberPaymentDefaults` 简化为只记账户（或保留 `channel` 参数恒写 `NONE`） | ≤116 |
| 3 | `app/src/main/java/app/folio/data/db/FolioDao.kt` | 216 | 新增活跃退款 id 查询、`softDeleteWithRefunds`、`restoreTransactionsBatch`、按 id 查实体、`updateTransactionWithTags`（全部为 `@Transaction` / `@Query` 默认方法，不加注解处理器以外的负担） | ≤265 |
| 4 | `app/src/main/java/app/folio/data/repo/FolioRepository.kt` | 360 | `deleteTransactionWithRefunds` / `restoreTransactionsBatch` 薄转发 + `updateTransaction`（保留原 `externalId`/`source`/`ledgerId` 等字段并刷新 `updated_hlc`） | ≤390（**严禁超 400**） |
| 5 | `app/src/main/java/app/folio/ui/FolioViewModel.kt` | 399 | `commitTransactions` 去 `rememberChannel`、强制 `PaymentChannel.NONE`；`deleteTransaction` 走连带软删；`undoEvent` 批量原子恢复并补 `scheduleAutoSync()`；新增 `updateTransaction`；`commitAiDrafts`/`createAccount` 适配 | **≤390**（压不到 ≤390 才按 3.6.4 方案 B 拆出扩展文件并同步计入下方 #27） |
| 6 | `app/src/main/java/app/folio/feature/ai/data/AiQuickEntryRepository.kt` | 278 | `buildDraftTransactions` 删除 `channel` 参数（固定走引擎默认 `NONE`） | ≤275 |
| 7 | `app/src/main/java/app/folio/FolioOverlays.kt` | 176 | 适配 `TransactionEditorSheet` 新参数：去掉 `defaultChannel`、`onCommit` 里的 channel、清理死参数 `initialMode`/`onModeChanged` 传参 | ≤176 |
| 8 | `app/src/main/java/app/folio/ui/editor/TransactionEditorSheet.kt` | 358 | 删 `CHANNEL_CYCLE`、`selectedChannel`、`defaultChannel`、右上角模式切换按钮（改 40.dp 对称占位）；接入键盘页金额大字与输入条左侧「快记」；简化 `submitKeypad` 去掉 `closeAfter`/`onSaveAndMore`；`LaunchedEffect` 去掉 `primaryAccountId` 重解析覆盖；清理死参数 `initialMode`/`onModeChanged` | **≤330**（降回 350 线内） |
| 9 | `app/src/main/java/app/folio/ui/editor/EditorQuickTextPane.kt` | 232 | 占位文案改引导资金账户；底栏左侧统一 `SoftActionButton`「手动记账」+ 右侧 `PrimaryActionButton`「保存 / 保存 N 笔」，删「再记一笔」，AI 接管「直接记」改「直接保存」 | ≤225 |
| 10 | `app/src/main/java/app/folio/ui/editor/EditorManualPanels.kt` | 277 | `EditorCategoryGrid` 去三层套娃改单层 44dp `FolioRadii.cardInner` 圆角矩形底座（选中分类色白图标、未选中浅灰底灰图标，无外圆无 1.06 放大）；`buildEditorDraft` 删 `channel` 参数 | ≤265 |
| 11 | `app/src/main/java/app/folio/ui/editor/EditorInputDock.kt` | 277 | 新增 `onSwitchToText`；第 1 行改 `[快记]` + 备注框（删右侧 23sp 重复小金额）；「标签」移入第 2 行胶囊行；删渠道胶囊；「不报销」改「报销」 | ≤265 |
| 12 | `app/src/main/java/app/folio/ui/editor/EditorCompactKeypad.kt` | 307 | 删 `selectedChannel`/`onCycleChannel`/`onSaveAndMore` 等参数；第 4 行改 `0`(1f) + `.`(1f) + `完成`/`=`(2.18f) | ≤295 |
| 13 | `app/src/main/java/app/folio/ui/accounts/AccountsScreen.kt` | 375 | 删 `add_account_footer` 底部重复添加项；透传 `onUpdateTx` 并给 `TransactionDetailSheet` 传 `tags`/`onUpdateTx` | ≤375 |
| 14 | `app/src/main/java/app/folio/ui/accounts/AccountCards.kt` | 401 | 删 `AccountsBottomAddCard` 函数及独占 import | ≤395 |
| 15 | `app/src/main/java/app/folio/ui/analytics/AnalyticsScreen.kt` | 239 | 移除 `ChannelDistributionCard` 渲染块；透传 `onUpdateTx` 并给 `TransactionDetailSheet` 传 `tags`/`onUpdateTx` | ≤236 |
| 16 | `app/src/main/java/app/folio/ui/analytics/AnalyticsBreakdownCards.kt` | 79 | 删除不再使用的 `ChannelDistributionCard` 及独占 import | ≤50 |
| 17 | `app/src/main/java/app/folio/ui/home/TransactionDetailSheet.kt` | 292 | 「撤销并删除」改「删除记录」及确认文案说人话、用 `refundState` 提示连带删除退款；加「编辑」入口按钮（仅 `EXPENSE`/`INCOME`）并挂载 `EditTransactionSheet`；新增 `tags`/`onUpdateTx` 可选参数 | ≤345 |
| 18 | `app/src/main/java/app/folio/feature/ledger/ui/TransactionDetailActions.kt` | 207 | `RefundActionCard` 补「退款到账户」标签与「仅记账不会自动向商家退款」说明小字 | ≤220 |
| 19 | `app/src/main/java/app/folio/MainActivity.kt` | 以基线实测为准 | **只在第 194、222、246 行附近的 `HomeScreen`/`AnalyticsScreen`/`AccountsScreen` 调用处各加 1 行 `onUpdateTx = { d, t, done -> vm.updateTransaction(d, t, done) },`**，其余任何代码一行不动（本文件有大量上一轮未提交改动，务必先拍基线副本！） | 与基线行数差 ≤ +3 行 |
| 20 | `app/src/main/java/app/folio/ui/home/HomeScreen.kt` | 以基线实测为准 | 只加 `onUpdateTx` 参数声明与 `TransactionDetailSheet` 处 `tags = state.tags` / `onUpdateTx = onUpdateTx` 两行传参（外加必要 import） | 与基线行数差 ≤ +8 行 |
| 21 | `app/src/main/java/app/folio/ui/editor/EditTransactionSheet.kt` | **新建** | 完整「编辑支出/收入账单」弹窗（按 3.6.6） | ≤300 |

**条件白名单（仅当 3.6.4 方案 A 确实压不到 ≤390 行才允许出现，否则必须不存在）**：
| # | 文件路径 | 说明 | 行数红线 |
|---|---|---|---|
| 22（条件） | `app/src/main/java/app/folio/ui/FolioViewModelTxOps.kt` | 方案 B 时承载从 `FolioViewModel` 搬出的交易写操作 `internal` 扩展函数（`commitTransactions`/`undoEvent`/`deleteTransaction`/`updateTransaction` 等）；不启用方案 B 则**禁止创建此文件** | ≤200 |

**白名单外一律不改（审查必查）**：
- `core-ledger` 下**所有**文件（`Models.kt`、`Money.kt`、`LedgerEngine.kt`、`AnalyticsEngine.kt`、所有测试）**零改动**。
- 数据库 schema 文件 `Entities.kt`、`FolioDatabase.kt`、`SeedData.kt`、Room 版本号 **零改动**（不新增 Migration）。
- 所有 `app/src/test` 与 `core-ledger/src/test` 测试文件**零改动**，既有测试断言**一条不删、一条不改**。
- 上述白名单（及条件白名单）以外的所有 `.kt` 文件，完工后 SHA-256 必须与动工前基线 **100% 一致**（`MainActivity.kt` 属白名单内，只准加那 3 行传参）。

---

## 5. 明确不做（Non-goals）

1. 不删除数据库 `payment_channel` 列、不改 Room 数据库版本号、不写 Migration、不动云同步协议和加密备份 JSON 格式；`BillTransferRepository` 的 CSV 导入导出格式不动。
2. 不做「工商银行 + 微信支付」双维度组合录入，也不在文字解析器里新做“微信支付但走工行卡”的渠道猜测——资金账户是什么就显示什么（微信零钱显示微信零钱，工商银行显示工商银行）。CSV 账单里已有的「微信支付」字样若属于用户账单原文备注则照常保留。
3. 「编辑已有账单」**本期支持 `EXPENSE`（支出）和 `INCOME`（收入）两类**，不扩展到转账、还款、退款单本身、报销垫付、借贷、AA 等复杂多关联分录类型（这些类型详情页不显示「编辑」按钮）。存量误标「微信支付」的几条旧记录，因为副标题已经不再拼接 `channel.label`（3.1 第一条），**更新后不用编辑就自动只显示「工商银行」**。
4. 不改首页 Hero 卡与统计页顶部「总支出 / 总收入 / 净结余」的字号与布局（Q1 已确认保持不动），只移除统计页的「支付渠道分布」卡片。
5. 不清理、不回滚、不暂存工作区里上一轮遗留的未提交改动；不执行 `git commit`、`git push`；不联系或委派总监（Antigravity Gemini 4 Neon）或任何其他模型。
6. 不顺手重构无关模块，默认不写代码注释（反直觉约束除外），不顺手铺新单元测试（纯逻辑必要验证可用临时脚本且验完清理）。

---

## 6. 验证与验收标准（Prove It Works，全部实测不造假）

### 6.1 编译、单元测试与架构自检（命令行执行，不依赖 Android Studio）
- 最小验证集（Windows PowerShell 下在仓库根执行）：
  `./gradlew.bat :core-ledger:test :app:compileDebugKotlin :app:testDebugUnitTest`
  - 通过标准：退出码 0；既有单测**一条不删、一条不改断言**全部通过。
- 行数与架构自检（必须逐项真实执行并把结果写进汇报）：
  - 脚本输出白名单内所有改动/新建 `.kt` 文件的行数，确认：`TransactionEditorSheet.kt` ≤330（且 <350），`EditTransactionSheet.kt` ≤300，`FolioViewModel.kt` ≤390（或拆出 `FolioViewModelTxOps.kt` 后两文件均达标），`FolioRepository.kt` ≤390（**绝不超 400**），其余文件不超表中红线，且**没有任何一个函数超过 80 行**（超长就拆同文件 `private` 子函数）。
  - 依赖纯洁性检查：确认 `app/src/main/java/app/folio/ui/` 下所有改动/新建文件**没有新增**任何 `androidx.room` / `FolioDao` / `android.database` / `okhttp` import；`core-ledger` 全目录 SHA-256 未变（零 `android.*` 引入）。
  - 残留符号 Grep 确认：`CHANNEL_CYCLE`、`AccountsBottomAddCard`、`再记一笔`、`ChannelDistributionCard` 在 `app/src/main` 中零残留（`editor` 底栏范围内不再有 `onSaveAndMore`）；`commitTransactions` 调用方均已去掉 `rememberChannel`。
  - `EditorCompactKeypad.kt` 改动前必须先完整读完第 240 行至文件末尾（`onEvaluateOrConfirm` 求值与「完成」逻辑），确认删「再记」和改第 4 行布局不影响含运算符求值与保存路径。

### 6.2 真机实测（USB `adb` 覆盖安装，保留用户数据，无需用户截图）
- 环境已实测确认（新线程可直接用，无需重新下载 SDK 或装 Android Studio）：
  - `adb` 路径：`D:\Android\Sdk\platform-tools\adb.exe`（也可 `adb`，若 PATH 有）。设备：荣耀 `PGT-AN00`（序列号 `AHPBVB3714003975`），USB 已连接。
  - 包名：`app.folio.ledger`；本机 `app/build.gradle.kts` 的 release 签名就是 `~/.android/debug.keystore`（SHA-1 `65:10:67:37…` 与手机已装包完全一致），因此执行 `./gradlew.bat installDebug` 或 `adb install -r app\build\outputs\apk\debug\app-debug.apk` **可直接覆盖安装，保留全部现有账本数据**。
  - **绝对红线**：**严禁 `adb uninstall app.folio.ledger`、严禁 `adb shell pm clear app.folio.ledger`、严禁删除/修改用户任何已有真实账单**。手机上现装的包是非 debuggable 的 release，不要尝试 `run-as` 读库；验证一律走界面 + `adb shell uiautomator dump` + `adb shell input tap/text` + `adb exec-out screencap -p`。
- 测试开始前先记录基准状态：
  - 在「资产」页截图/读取并记录一个常用资金账户（如「工商银行」和「微信零钱」）的**当前余额文本**，以及首页本月支出汇总文本，供后面测试单前后对账核对“分毫不差”。
  - 若打开快速记账时发现输入框里留有用户草稿（例如之前实测见过的「V缸 55」），**绝不清空或保存它**，先关闭弹窗，测试时另起会话、测完原样恢复。
- 覆盖安装后通过 `adb` 逐项点击、`uiautomator` 读文字与 bounds、`screencap` 截图自审，逐项核对：
  1. **资产页**：进入底部「资产」Tab 并滑到列表最底部，**不再出现「添加银行卡或资产账户」大按钮**，最后一项账户行完整可见不被 Dock 渐隐遮罩挡住；点击右上角 `+` 能弹出添加账户面板并正常取消关闭（**不新建真实账户**）。
  2. **快速记账页（点底部 Dock 中间 `+`）**：
     - 顶栏左侧 `✕`、中间标题仍是「快速记账」，**右上角没有「手动记账」按钮**。
     - 输入「测试奶茶 12 工商银行」，预览卡识别出扣款账户含「工商银行」；底部只有左侧圆角矩形「手动记账」和右侧实心蓝「保存」（输入「测试午饭 15 测试晚饭 20」多笔时显示「保存 2 笔」），**没有「再记一笔」**，两按钮等高、圆角一致。点 `✕` 关闭（不保存这笔纯 UI 检查数据，或保存后按下面流程测完即删）。
     - 点底部 Dock 中间 `+` 确认重新进入时（若输入框残留上一段测试文字就手动清空输入框，但**若原本有用户自己的草稿必须保留恢复**）。
  3. **手动记账页（在快速记账页点左下「手动记账」）**：
     - 顶栏「支出」选中，分段栏居中，右上角空白；**分类网格上方有 42.sp 居中大金额**，按 `1` `5` 显示 `¥15`，按 `+` `3` 显示算式提示与合计。
     - 点「餐饮」「交通」，选中图标是**单层干净实心圆角正方形 + 白色图标**，无外层圆光圈、无八边形轮廓。
     - 键盘上方输入条第 1 行左侧是「快记」，右侧只有备注输入框（没有重复的小金额）；第 2 行胶囊行**没有「微信支付 / 直付」**，显示「标签 / 日期 / 账户 / 报销」，「报销」未被右边缘截断。
     - 数字键盘左下角是 `0`、**没有「再记」**，右下角是一颗占两列多宽的主色「完成」。点「快记」切回文字模式，确认文字模式草稿与手动微调字段没被重置。
     - 若要验证手动键盘保存：输入 `3.21`、选「餐饮」、确认账户是「工商银行」后点「完成」保存，供下面第 5 步「编辑账单」测试直接使用（这样这笔测试单全程可控、用完即删）。
  4. **存量错标记录与统计页验证**：
     - 在首页列表找到用户原来的「暖风机3D打印底座」「适肤乐 C 乳」「充值 AI 余额」等记录，确认未删未改的情况下，副标题已变成「… · 工商银行」（或只有「工商银行」），**不再带「微信支付」尾巴**。
     - 进入「统计」Tab，支出视图往下翻到「大额支出」附近，确认**不再有「支付渠道分布」卡片**。
  5. **「编辑账单」闭环实测（用上面刚新建的 3.21 元测试单，绝不碰用户真实账单）**：
     - 在首页点开这笔测试单：详情底部第一行是「编辑」和「记录退款」并排，第二行是「删除记录」（**不再叫「撤销并删除」**）。
     - 点「编辑」：确认金额预填为 `3.21`（注意不是加优惠后的原价）、分类、账户、备注、日期均已预填。把金额改为 `6.5`，换一个分类（如从「餐饮」改为「交通」），改备注为「测试编辑」，并把标签清空（若原本无标签，可先选一个标签保存一次，再进来取消勾选保存一次——**专门验证空 `tagIds` 能清空标签**），点「保存修改」。
     - 验证：弹窗自动关闭回到列表，该条记录金额立即显示新金额、分类和备注已变，账户余额变动差额正确（从 3.21 变为 6.5，账户净减少 6.5 而非其他数），「工商银行」详情页副标题不带「· 微信支付」。
     - 若测试单有导入外部 ID 不可直接模拟（新建单 `externalId` 为 null），代码审查层面核对 `FolioRepository.updateTransaction` 保留了 `existing.source`/`existing.externalId` 即可。
  6. **退款与孤儿退款删除保护实测（全程只用刚建的测试单）**：
     - 点开上面这笔已改为 `6.5` 的测试单，点「记录退款」：确认能看到「退款到账户」标签、「仅记账：将退款金额加回所选账户并冲减支出，不会自动向商家发起退款」说明文字，且默认选中的就是原扣款账户（不是写死微信）。
     - 注意：`RefundActionCard` 的退款金额框**默认预填全额可退金额（`6.5`）**，测部分退款时需先把输入框清空再输入 `2`，然后点右下角实心胶囊**「确认退款」**。
     - 提交退款成功后详情弹窗会自动关闭回到列表（现有行为：`onRefundWithNote` 里会 `inspectingTx = null`）。**重新点开这条测试单**，确认详情卡片内出现退款汇总横幅（`RefundSummaryBanner`，显示已退款 ¥2.00 相关信息）；再点「编辑」，试着把金额改成 `1`（小于已退款 2 元）点「保存修改」，**必须看到红字提示「修改后的金额不能小于已退款金额 ¥2.00」且编辑弹窗不关闭**；随后点「取消」退回详情弹窗。
     - 接着在详情弹窗点「记录退款」，把预填的可退余额 `4.5` 直接点「确认退款」（默认就是剩余全额 `4.5`）使其全额退款（累计退 `6.5`）。退款完成后回到资产页/首页核对「工商银行」余额，与**建这条测试单之前的最初基准余额**对比：消费与退款已收支相抵，余额应与基准**完全一致**。
     - 点「删除记录」，确认弹窗标题是「确认删除这条记录？」、按钮是「确认删除」，并**显示橙色/红色警告「该账单已关联 … 删除时将一并删除这些退款记录」**；点「确认删除」。
     - 删除后回到资产页核对「工商银行」余额：仍然与最初基准余额**分毫不差**（证明关联退款已被连带软删，没有产生孤儿退款把余额顶高）。
     - 点击底部 Snackbar 的「撤销」：确认原消费与两笔退款**一次性全部恢复**，金额显示 `6.5`、已退款摘要恢复，账户余额依然与基准一致（证明批量恢复原子且正确）。
     - **清理测试现场（重要，务必执行干净）**：上一步点「撤销」把测试单恢复回来后，再次点开这条测试单（或首页左滑它），点「删除记录」→「确认删除」，让它处于**已删除**状态（连带退款也一并软删）。等底部「撤销」提示条自动消失（**绝不再点「撤销」**），回资产页确认「工商银行」余额仍与最初基准**分毫不差**。最后在首页搜索框搜「测试」确认没有任何测试残留（若还有测试期间多建的其他测试记录，全部通过「删除记录」删净并等撤销条消失）。测试完成后清理手机上的 `/sdcard/ui_t.xml` 临时 dump 文件。
- 深色模式抽检：到「我的/设置」页找到 App 内的外观/深色模式开关（先记录当前设置值；若 App 是“跟随系统”再用 `adb shell settings get secure ui_night_mode` 记录系统原值），切到深色后截一张手动记账页与一张「编辑账单」弹窗，确认文字与选中态对比度正常；**测完务必切回测试前的原设置值**（不要遗留深色模式）。

### 6.3 交付物（供老板直接转给第三方审查）
1. **保持未提交状态的工作区改动**：绝不 `git add`、不 `git commit`、不 `git push`。
2. **增量审查包 `D:\AI_workspace\count\review.patch`**：
   - 只包含第 4 节白名单文件相对“动工前基线副本”的差异（未跟踪文件也是和它们自己的基线副本比，绝不混入上一轮改动；新建文件按新文件 diff 全文列出）。
   - 生成方式参考（PowerShell，在仓库根执行；`git diff --no-index` 遇有差异返回 exit code 1 属正常，不是失败）：
     - 对每个基线已存在的白名单文件：比较 `$env:TEMP\folio-review-baseline\files\<rel>` 与 `<rel>`，输出标准 unified diff，并把 diff 头里的临时目录路径规范化为仓库相对路径（`a/<rel>`、`b/<rel>`），方便审查者直接 `git apply --stat` 查看。
     - 对新建白名单文件：生成从 `/dev/null` 到 `b/<rel>` 的新文件 diff（或用 `git diff --no-index -- /dev/null <file>`）。
   - 同时交付一份 `review-summary.md`（或直接放在最终回复里，若放仓库文件需为 `.md` 且在汇报中说明可删；推荐直接放在最终回复正文，不往仓库多写文件）。
3. **基线对比证明**：在最终回复里贴出脚本校验结果——「非白名单 `.kt` 文件总数 N 个，SHA-256 变更数 = 0，新增 `.kt` 文件数（除白名单新文件外）= 0」。
4. **真机验收证据与结论**：列出关键界面的实测结果与关键截图本地临时路径（截图放在 `$env:TEMP` 下展示后可清理，或保留 4~6 张关键截图路径供老板直接查看；测试后清理手机 `/sdcard/ui_t.xml` 等临时 dump 文件）。

---

## 7. 给第三方审查者的审查清单（老板可直接连同 `review.patch` 发给审查者）

请审查者**只审 `review.patch` 里的增量**（不要审仓库里其他未提交旧改动，不要自行改代码），重点检查以下 9 点：
1. **支付渠道是否真断根**：新手工记账、快记文字记账、AI 草稿入账是否一律写 `PaymentChannel.NONE`？`LedgerModels.kt` 副标题、`EditorInputDock` 渠道胶囊、`AnalyticsScreen` 渠道分布卡是否都清干净了？数据库 schema（`Entities.kt`/`FolioDatabase.kt`）与 `core-ledger` 是否确实零改动？
2. **入口唯一性**：资产页是否只剩右上角 `+`（空列表引导按钮除外）？快捷文字页是否只剩左下「手动记账」与右下「保存 / 保存 N 笔」？键盘模式切回入口是否只在键盘上方输入条第 1 行左侧「快记」、右上角重复切换是否已删？
3. **文字/键盘来回切换状态不丢**：`smartText`、`parsedEntries` 等状态未随 `if/else` 模式切换重建；`TransactionEditorSheet` 的 `LaunchedEffect` 是否已避免因为 `primaryAccountId` 变化清空重解析并覆盖用户在预览卡手动微调的分类？
4. **金额大字与键盘逻辑**：手动页 42.sp 金额是否正确处理 `expr.isEmpty()` / `evaluated != null` / 四则算式中三种状态；第 4 行删「再记」后 `0`(weight 1f)、`.`(weight 1f)、`完成`(weight 2.18f) 是否与上方列宽对齐；`submitKeypad` 去掉 `closeAfter` 后，含运算符时按 `=` 求值与按「完成」保存两条路径是否都正常？
5. **孤儿退款事务与云同步安全**：连带软删（`softDeleteWithRefunds`）与批量恢复（`restoreTransactionsBatch`）是否都在 Room `@Transaction` 内执行且更新了 `updated_hlc`？`UndoEvent.undoTxIds` 是否包含全部连带删除的退款 id？`undoEvent` 两个分支是否都补上了 `cloudSyncRepo.scheduleAutoSync()`？「撤销刚才的记账」（非删除撤销分支）有没有被误改成批量恢复？
6. **编辑账单的数据与分录正确性**（重点）：
   - 编辑预填金额是否用 `tx.displayAmount.absolute.formatPlainInput()`（**没有误加 `discount`**）？生成的 `LedgerEngine.expense/income` 草稿 `id` 是否等于 `tx.id`、`paymentChannel` 是否为 `NONE`？
   - `FolioRepository.updateTransaction` 是否在单事务里更新 `transactions` + 全量替换 `postings` + 重设 `transaction_tags`（且 `tagIds` 为空时也调用了 `setTagsForTransaction` 从而真正清空标签）？
   - 是否保留了原 `ledgerId`、`source`、`externalId`（CSV 防重关键）、`postedAt`、`linkedTxId`、`reimburseStatus`、`excludeFromBudget`、`excludeFromStats`，并刷新了 `updated_hlc` 与触发 `scheduleAutoSync()`？有没有把退款/转账等不该支持编辑的类型暴露「编辑」按钮？
   - 有退款的原单金额校验（新金额 ≥ `refundState.refundedAmount`）是否在前端阻止，且保存失败时弹窗不关闭、错误信息显式展示（无空 `catch`、无静默吞错）？
7. **UDF 与回调链纯洁性**：`MainActivity` 是否只加了那 3 行 `onUpdateTx` lambda 传参（没有顺手改其他逻辑）？`ui/` 层是否零 `Room`/`DAO`/`SQL` import？
8. **文件行数与架构红线**：改动文件是否都在第 4 节行数红线内（尤其 `TransactionEditorSheet` <350、`FolioRepository` <400、`FolioViewModel` ≤390 或已按规则拆扩展文件）？函数是否 ≤80 行？
9. **白名单边界与旧测试**：`core-ledger` 与测试文件是否零改动？有没有白名单外的 `.kt` 文件被改？

---

## 8. 老板拍板记录（已全部定案，不再作为待确认问题）

- **Q1（手动记账页金额显示偏小）——已拍板「保持不变」**：
  按原默认方案执行：**把手动记账键盘页的金额改为分类网格上方居中的 42.sp 大金额**（Copilot 风格主视觉），**首页 Hero 卡和统计页顶部汇总卡片保持不动**。
- **Q2（快速记账页标题）——已拍板「保持不变」**：
  标题保持**「快速记账」**四个字不变，不改「记一笔」。只删右上角重复的「手动记账」切换按钮，保留底部左侧「手动记账」。
- **Q3（退款/删除修复与完整「编辑账单」）——已拍板「可以做，之前的规划也可以一起做」**：
  本次施工**一次性做完** 3.1（去渠道）+ 3.2（资产页入口）+ 3.3（快记页）+ 3.4（手动键盘页）+ **3.5 全部**（退款说明文案、「撤销并删除」改名「删除记录」、孤儿退款连带软删与批量恢复）+ **3.6 全部**（支持支出/收入的完整「编辑账单」功能，含原子 DAO 更新、字段保护、标签清空、退款金额下限校验）。
- **执行节奏**：规划在当前对话定稿，**当前对话不写任何业务代码**。由老板新开线程、粘贴启动提示词后开始施工；完工后保留未提交改动与 `review.patch`，由老板自行找第三方审查。

