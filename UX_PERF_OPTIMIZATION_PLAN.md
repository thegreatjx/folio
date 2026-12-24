# 拾厘记账 · 返回手势修复、资产添加交互重构与百倍流畅度优化立项

> **执行说明**：本立项聚焦用户真机实测暴露的三大体验痛点（**全面屏返回手势误退 APP**、**资产页添加银行卡/账户入口不明显**、**交互速度与动画流畅度大幅提速**）。严格遵守 `ARCHITECTURE_RULES.md`（单文件 ≤ 350 行、纯逻辑零 Android 依赖、UDF 状态提升），完成后跑通单测并同时验证 **Debug 与 Release（R8 优化）** 包真机表现。

---

## 问题一：全量修复安卓全面屏侧滑返回手势（零误退 APP）

### 1.1 全仓库审计结果
全项目静态巡检确认：`app/src/main/java` 下当前 **`BackHandler` 使用次数为 `0`**。
除 Material 3 `ModalBottomSheet`（`FolioBottomSheet`）与 `AlertDialog` 自带独立弹窗窗口可拦截返回键外，所有以 `AnimatedVisibility` / 条件渲染叠加的全屏二级页与页内展开态均未拦截返回手势，导致侧滑直接销毁 `MainActivity` 退出 APP。

### 1.2 完整缺失清单（按优先级 / 叠加层级从高到低）
1. **全屏二级页覆盖层（6 处，P0 必修）**：
   - `AiDraftConfirmOverlay`（`FolioOverlays.kt:150` / `AiDraftConfirmOverlay.kt:61`）：可叠加在手动记账页之上，返回必须先关闭 AI 草稿确认页、回到记账页。
   - `TransactionEditorSheet`（`FolioOverlays.kt:116` / `TransactionEditorSheet.kt:55`）：返回需先收起软键盘再关闭记账页。
   - `BudgetHubOverlay`（`FolioOverlays.kt:97` / `BudgetHubOverlay.kt:62`）：返回关闭预算与固定支出中心。
   - `BillImportOverlay`（`FolioOverlays.kt:71` / `BillImportOverlay.kt:49`）：返回关闭账单导入页（处于列映射/预览态时优雅退回）。
   - `CloudSyncOverlay`（`FolioOverlays.kt:60` / `CloudSyncOverlay.kt:52`）：返回关闭云同步设置页。
   - `AddAccountOverlay`（`AccountsScreen.kt:283` / `AccountSheets.kt:39`）：**两步流程**，当 `step == 2`（填写账户信息）时返回必须退回 `step == 1`（选择开户行）；仅在 `step == 1` 时返回才关闭添加页。
2. **页内展开态与主 Tab 兜底（3 处，P1 体验闭环）**：
   - `HomeScreen.kt:57`：当搜索/筛选面板展开（`showSearch || filterActive`）时，侧滑返回优先收起搜索并重置筛选。
   - `AccountsScreen.kt:61`：当资产页搜索栏展开（`showSearch`）时，侧滑返回优先收起搜索并清空关键词。
   - `MainActivity.kt:111`：当处于非首页 Tab（统计 / 资产 / 我的，`currentTab != 0`）时，侧滑返回优先回到「明细」首页；仅在首页且无任何覆盖层时允许退出 APP。

### 1.3 实现要求
- 使用 `androidx.activity.compose.BackHandler(enabled = ...)` 按叠加顺序注册（后注册优先级高于先注册，确保嵌套/多层覆盖层每次侧滑只退最顶层一级）。
- 同步核查 `AddAccountOverlay` 在 `AccountsScreen` 内渲染时是否与底部 `FloatingNavDock` 的 `zIndex(10f)` 冲突，确保添加账户覆盖层层级完全盖过底部 Dock。

---

## 问题二：重构资产页「添加银行卡 / 添加资产」排版（对标 Copilot Money iOS）

### 2.1 当前问题诊断
- `AccountsScreen.kt:126-139` 中，唯一的常驻「+ 添加」按钮被做成 `Color.White.copy(alpha = 0.20f)` 半透明小胶囊放在蓝色渐变顶栏最右上角，对比度弱、位置处于单手盲区，用户心智负担重。

### 2.2 Copilot Money iOS / Apple Wallet 最佳实践映射
Copilot Money 与 Apple Wallet 不依赖用户在蓝色顶栏角落找文字按钮，而是采用 **视线落点内联入口 + 高对比轻捷径**：
1. **分区内联入口（主入口，零心智负担）**：
   - **银行卡分组标题栏右侧**：在「银行卡 · N」同排或筛选行旁放置清晰的浅蓝软按钮 `+ 添卡`（`SoftActionButton` 风格）；
   - **银行卡横滑 `HorizontalPager` 末页**：像 Apple Wallet 一样，在卡片流最后一页追加一张轻量「**+ 添加新银行卡**」卡片（点一下直达开户行选择）；
   - **资产列表底部全宽软卡片按钮**：在「钱包与储蓄 / 往来账目」下方放一张全宽圆角软色入口「**+ 添加银行卡或资产账户**」，顺着页面浏览自然触达，单手大拇指轻松点击。
2. **顶栏右上角降噪提对比（次入口）**：
   - 移除原先低对比度半透明「+ 添加」文字胶囊，改为与搜索/视图按钮视觉统一的 **纯白实底 + 钴蓝 `+` 号圆钮**（高对比度、极简克制），或由用户确认后精简为仅保留正文双入口。

---

## 问题三：全链路速度与动画流畅度深度优化（目标：120Hz 零掉帧跟手体感）

### 3.1 根因定位（代码实测 5 大瓶颈）
1. **`pressScaleClickable` 触发全量重组**（`FolioComponents.kt:48-75`）：
   - 使用了已废弃的 `composed {}` 包装器，且在组合阶段直接读取 `animateFloatAsState` 并传给 `.scale(scale).alpha(contentAlpha)`。全 App 几乎所有按钮、行、胶囊、按键均受影响，每次按压每帧都在重组节点。
2. **滚动渐隐顶栏每帧重组**（`CopilotChrome.kt:35-70`）：
   - `CopilotImmersionHeader` 在组合阶段用 `derivedStateOf` 读取 `listState.firstVisibleItemScrollOffset`，列表滑动时每帧触发背景 Composable 重组。
3. **单一巨型 `FolioUiState` + 4 个 Tab 同步保活导致全屏联动重组**（`MainActivity.kt:276-299`、`FolioStatePipeline.kt`）：
   - 所有 4 个 Tab 同时挂载在组合树上且共享同一个 `FolioUiState`；任意字段变化（如弹 Toast、改搜索词、记一笔账）都会触发 4 个页面同时重组，且 `analyticsReportFlow` / `netWorthSeriesFlow` 在用户未打开「统计」页时也在后台空跑计算。
   - `MainActivity` 启动时还存在人为 `delay(260L); delay(180L); delay(180L)` 预挂载阻塞。
4. **手动记账页高频按键触发整页重组 + 过慢的覆盖层转场**（`TransactionEditorSheet.kt`、`FolioOverlays.kt:57-58`）：
   - `expr` 状态位于 `TransactionEditorSheet` 顶层，每按一个数字键就会导致上方 14 个分类网格跟着重组。
   - `FolioOverlays.kt` 的进出场动画使用布局级 `slideInVertically(StiffnessMediumLow)`，且键盘模式切换有 `175ms` 硬编码延迟，体感发黏。
5. **Debug 包 vs Release（R8）包差距**：
   - Jetpack Compose 在 `debug` 模式下关闭 R8 优化与内联，单帧耗时通常比 `release` 慢 3–5 倍。

### 3.2 专项性能优化方案
1. **重写 `pressScaleClickable` 为零重组 `graphicsLayer` / `Modifier.Node`**：
   - 将缩放与透明度动画彻底下沉到绘制层（`graphicsLayer { scaleX = ...; scaleY = ...; alpha = ... }`），按压响应使用高刚度短弹簧（`StiffnessHigh` / `100ms` 级别），彻底消灭按压帧重组。
2. **`CopilotImmersionHeader` 零重组 GPU 平移**：
   - 删除组合期的 `derivedStateOf`，直接将 `listState.firstVisibleItemIndex` 与 `firstVisibleItemScrollOffset` 读取移入 `Modifier.graphicsLayer { ... }` lambda 内，滚动全程零重组。
3. **拆分热点状态流 + 统计按需计算 + Tab 渲染隔离**：
   - 将高频瞬态（`toastEvent`、`lastInsertedTxId`）与核心账本数据拆分，避免弹 Toast 触发 4 个 Tab 全量重组；
   - `analyticsReportFlow` 与 `netWorthSeriesFlow` 仅在「统计」Tab 激活时（或懒订阅）计算，消除记账时的后台无效算力消耗；
   - 优化 `KeepAliveTabLayer`，移除启动人工 `delay`，非激活 Tab 停止订阅无关重组。
4. **手动记账页局部状态下沉 + iOS 级爽脆转场动画**：
   - 将分类网格抽取为仅依赖 `categories` 与 `selectedCatId` 的独立稳定 Composable，按键输入 `expr` 时分类网格实现 **0 次重组**；
   - 统一全屏二级页转场为高刚度、无拖尾的硬件加速动效（`tween(200, FastOutSlowInEasing)` 或 `spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium)` + `graphicsLayer`），缩短无效 `delay`。
5. **编译配置与真机 Release 验收**：
   - 检查 `app/build.gradle.kts` Compose 编译器稳定性配置（开启 Strong Skipping / 核验 `@Immutable`），构建 `assembleRelease` / `installRelease`（当前 `build.gradle.kts` 已配置 `release` 使用 `debug` 签名且开启 `isMinifyEnabled = true` + `isShrinkResources = true`，可直接真机安装对比流畅度）。

---

## 验收标准
1. `./gradlew :core-ledger:test :app:testDebugUnitTest` 全部通过；
2. 本次新增/修改的 `.kt` 文件单文件 ≤ 350 行；
3. 真机实测全部 6 个全屏覆盖层 + `AddAccountOverlay` 两步返回 + 搜索展开态 + 非首页 Tab 全面屏侧滑手势，**零误退 APP**；
4. 真机截取深/浅双模式下的新版资产页（验证内联添加入口、银行卡末页添卡卡面与顶栏高对比 `+`）；
5. 真机安装 `installRelease`（R8 开启），通过 `adb shell dumpsys gfxinfo app.folio.ledger` 核验滚动与转场掉帧率明显下降并汇报数据。

---

## 新对话直接启动提示词（可直接复制）

> 请阅读 `@UX_PERF_OPTIMIZATION_PLAN.md` 与 `@ARCHITECTURE_RULES.md`，按计划完成三项体验与性能升级：1）全量补齐所有全屏二级页、`AddAccountOverlay` 两步流程、搜索展开态及非首页 Tab 的 `BackHandler` 全面屏返回拦截；2）按 Copilot Money 风格重构资产页「添加银行卡 / 添加资产」排版（卡片流末页添卡 + 分区/底部内联入口 + 高对比顶栏 `+`）；3）落地 5 项 Compose 零重组与动画提速优化（`pressScaleClickable`、`CopilotImmersionHeader`、状态流隔离与按需统计、记账页按键局部重组隔离、高刚度硬件加速转场）。完成后跑通单测，并执行 `installRelease` 在真机深/浅双模式下验证返回手势、截屏与 `gfxinfo` 帧率表现。
