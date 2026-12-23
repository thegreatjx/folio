# 拾厘记账架构与模块化铁律（Anti-Monolith Rules）

本文件为全项目强制执行的工程规范。**严禁像写长篇小说一样把界面、状态、算法、数据库与网络请求堆进同一个巨型文件！**

---

## 1. 零容忍架构黑名单（发现即判重构不通过）

- **严禁 God File（上帝文件）**：任何单个 `.kt` 文件原则上**不得超过 350 行**（若触及 400 行必须立即拆分）；任何单个 Composable 或函数**不得超过 60–80 行**。
- **严禁跨层乱调用**：UI 层（`*Screen.kt` / `*Component.kt`）**严禁**直接 `import` Room DAO、OkHttp、COS SDK、加密库，或直接编写 SQL、正则解析、金额汇总公式。
- **严禁业务内核耦合 Android 框架**：核心纯计算与解析逻辑（一句话解析、退款冲抵、预算节奏、CSV 解析）**严禁** `import android.*` 或 `androidx.compose.*`，必须保持 100% 纯 Kotlin 可单测。
- **严禁硬绑第三方实现**：云同步（腾讯云 COS）、AI 兜底（DeepSeek）、外部账单解析（微信/支付宝）必须面向 `interface` 编程，禁止把具体 SDK/HTTP 细节写死在 ViewModel 或页面里。
- **严禁把所有新功能继续塞进旧的 `MainActivity.kt` 或旧巨型 Screen 文件**。

---

## 2. 标准目录骨架（Feature-First 纵向切片 + 清晰分层）

所有新增与重构代码必须归位到清晰模块目录中，严禁平铺乱扔：

- `core/designsystem/`：`DesignTokens`（`FolioTheme.kt`）与全局原子组件（`FolioComponents.kt`，按类别可拆为 `FolioCards.kt`、`FolioButtons.kt`、`FolioInputs.kt` 等）。
- `core/database/`：Room Database、Entity、DAO 及底层 Repository 接口实现。
- `core/model/`：跨模块共享的纯净领域数据模型（`Transaction`、`Account`、`Category`、`Budget` 等）。
- `feature/quickentry/`：一句话极速记账（`domain/QuickEntryParser.kt`、`domain/CategoryMatcher.kt`、`ui/QuickEntryBar.kt`、`ui/QuickEntryViewModel.kt`）。
- `feature/ledger/`：账单流水、退款冲抵、搜索与即时汇总（`domain/` + `ui/`）。
- `feature/budget/`：分类预算、消费节奏（Pace）、跨月结转（Rollover）、周期待扣（Recurring）。
- `feature/sync/`：腾讯云 COS 同步、CSV 导入导出与 AI 摘要口子（`domain/CloudBackupProvider.kt` 接口 + `data/TencentCosBackupProvider.kt` 实现 + `data/WechatAlipayCsvParser.kt` + `ui/SyncSettingsScreen.kt`）。

---

## 3. 核心架构不变量（必须焊死在代码里）

1. **单向数据流（UDF）与状态提升（State Hoisting）**
   - 页面入口（`*Route`）持有 ViewModel，负责收集 `StateFlow<UiState>`。
   - 真正的界面（`*Screen` 及所有子组件）必须是**无状态纯展示函数**：只接收不可变 `UiState` 与事件回调（`onAction: (UiEvent) -> Unit`），方便预览与独立拆分。
2. **纯逻辑内核优先（Pure Core）**
   - 遇到任何规则判断、文本解析、统计公式，第一时间抽到 `domain/` 目录下的纯 Kotlin 类中，并同步编写 JUnit 单元测试验证，绝不塞进 Composable 的 `remember {}` 块里。
3. **依赖倒置与可替换边界（DIP）**
   - 外部 IO 能力统一抽象为最小接口（例如 `CloudBackupProvider` 只暴露 `uploadSnapshot` / `downloadLatest` / `testConnection`），ViewModel 只认接口不认具体云厂商。
4. **增量解耦原则（童子军法则）**
   - 修改已有旧文件时，如果发现该文件已超过 400 行，**顺手把当前改动涉及的子模块抽离成独立小文件**，让代码越写越干净，但不要擅自停下来重写与当前任务无关的模块。

---

## 4. 每次提交前的强制架构自检（Prove It Works）

每次完成一个 Phase 交付前，必须主动运行静态核查并汇报结果：
1. **行数巡检**：列出本次新增/修改的所有 `.kt` 文件及其行数，确认没有制造新的 400+ 行上帝文件。
2. **依赖纯洁性巡检**：确认 `ui/` 层零数据库与网络底层 `import`，`domain/` 纯逻辑类零 `android.*` 依赖。
3. **结构树汇报**：用简洁的目录树列出本次新增与拆分的模块文件及各自唯一职责（一句话一个文件）。
