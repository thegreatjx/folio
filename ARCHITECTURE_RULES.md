# 拾厘记账架构与模块化铁律（Anti-Monolith Rules）

本文件为全项目强制执行的工程规范。**严禁像写长篇小说一样把界面、状态、算法、数据库与网络请求堆进同一个巨型文件！**

---

## 1. 零容忍架构黑名单（发现即判重构不通过）

- **严禁职责混杂的 God File（上帝文件）与机械拆分**：真正要防的是「一个文件承担多个变化原因」（把无关的页面、状态、存储、业务规则混为一锅），而非机械卡死行号。**行数数字只作自检触发条件，不作硬性验收门槛；严禁为凑行数把高内聚代码硬拆成 `*Support`/`*Helpers` 碎片或压行牺牲可读性。**
  - **业务文件行数信号**（仅适用于 `ViewModel`、`Repository`、`*Engine`/`*Parser`、`*Screen`/`*Sheet` 等业务实现文件）：超过 **400 行**为**软提醒**，只触发一次职责自检（能否用一句话说清职责且不带「并且/还负责」？近期改动是否把不相关需求混进同一文件？），职责单一则不拆；超过 **800 行**为**失控警戒线**，原则上不新建或继续把业务文件推高过此线，确因场景特殊无法避免须说明理由并经确认。
  - **结构信号优先**：相比文件总行数，优先警惕真实结构坏味道——逻辑分支复杂的过长函数/Composable（如 >80 行）、超过 3–4 层的深层嵌套、失控的参数列表、过多对外公开符号，以及**严禁模块级/顶层可变全局状态**（如顶层 `var` 或全局可变集合）。
  - **按类型豁免**：测试文件（`*Test.kt`）、纯数据/模型/枚举/常量/设计 Token、Room DAO 查询声明、数据库迁移脚本、装配/导航注册与自动生成代码，不套用上述业务行数提醒。
  - **拆分准入标准**：只有当拆出部分能起明确业务名、具备独立变化/复用/测试理由且对外接口窄小时才拆；纯数据/常量、直线式流程以及总是同时改动的代码，不要只因超行数而拆。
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
   - 修改已有旧文件时，若该文件已超过 400 行且明显混杂多项职责，仅当本次改动正好涉及边界清晰、可独立命名与演进的子模块时，顺手将其抽离；若旧文件本身职责单一、拆了反而伤内聚，则不要为了降行数硬拆，也不要擅自停下来重写与当前任务无关的模块。

---

## 4. 每次提交前的强制架构自检（Prove It Works）

每次完成一个 Phase 交付前，必须主动运行静态核查并汇报结果：
1. **行数与结构巡检**：列出本次新增/修改的业务 `.kt` 文件及其行数（豁免类型可略过或标注类型）。对超过 400 行的业务文件给出简短职责自检结论（说明为何内聚合理无需拆，或已按职责拆出），确认没有制造新的多职责上帝文件、未经说明的 >800 行失控膨胀，或为凑行数做的机械拆分；同时顺带核查是否存在过长复杂函数、深层嵌套或顶层可变状态。
2. **依赖纯洁性巡检**：确认 `ui/` 层零数据库与网络底层 `import`，`domain/` 纯逻辑类零 `android.*` 依赖。
3. **结构树汇报**：用简洁的目录树列出本次新增与拆分的模块文件及各自唯一职责（一句话一个文件）。
