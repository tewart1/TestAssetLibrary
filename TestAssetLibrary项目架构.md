# 项目架构

## 整体框架

### 前端

**独立仓库，前后端分离**：`/Users/jason/Trae/test-asset-library-ui`。

- 技术栈：Vue 3 + Element Plus + Vite 6 + axios，Node 24
- 页面：项目选择/新建 → 上传（意图二选一：新建逻辑文档 / 上传新版本）→ 判重结果提示 → 版本列表
- 联调约定：开发期 Vite 代理 `/api` → `http://localhost:8080`，浏览器同源访问，**后端无需配置 CORS**；axios 拦截器统一拆 `ServiceResult`，非 SUCCESS 弹错
- 启动：`npm install && npm run dev`（端口 5173）
- 消费接口：`GET/POST /api/projects`、`GET /api/documents?projectId=`、`POST /api/documents/upload`、`GET /api/documents/{id}/versions`

### 后端

1. 业务层：**Java 21 (LTS) + Spring Boot 3.5.x**
2. AI接入层：**当前不引入**。1.1 全为确定性逻辑，无需模型能力；待 1.2 结构化需求落地时再评估是 Java 直调模型 REST 还是独立 Python 服务

技术约定参考 `med-operation-center`，但**只复用约定，不照搬其基建规模与技术版本**。

#### 版本选型依据

| 项 | 选择 | 理由 |
| --- | --- | --- |
| JDK | **21 (LTS)** | JetBrains 2025 调查中占 40%，已超过 Java 17（39%）成为市占率第一；虚拟线程可降低同步上传与后续 LLM 阻塞调用的线程成本 |
| Spring Boot | **3.5.16**（3.5.x） | 中文教程、博客与问答覆盖率最高，踩坑成本最低，便于聚焦业务与 Agent 设计本身 |
| MyBatis Starter | **3.0.5** | 官方对应表：starter 3.0 支持 Boot 3.2–3.5；starter 4.0 要求 Boot 4.0+，不可混用 |
| Druid Starter | `druid-spring-boot-3-starter` **1.2.28** | 官方按 Boot 大版本分别提供 2/3/4 三套 starter，Boot 3.x 不可用默认的 `druid-spring-boot-starter` |
| 对象存储 SDK | `ve-tos-java-sdk` **2.9.19** | Maven 中央仓库可得，无需公司私服；SDK 自带的 jackson-databind 2.12.5（含已知 CVE）由 Boot parent 仲裁至托管版本 |

<br />

## 工程结构

### 模块划分

```
test-asset-library/
├── asset-web/     Controller、Query/VO、启动类、application.yml；唯一打可执行 jar 的模块
├── asset-biz/     Service、Param/BO、解析器、规范化、哈希、TOS 配置与封装
└── asset-dao/     Entity、Mapper、MyBatis XML、建表 SQL；MyBatis / Druid / MySQL 驱动仅在此声明
```

依赖方向：`asset-web → asset-biz → asset-dao`（web 不直接声明 dao，经 biz 传递获得）。

**拆 dao，不拆 api**（初稿曾判定不拆 dao，实施时修订）：

### 沿用参考项目的约定

| 项 | 约定 |
| --- | --- |
| 持久层 | 原生 MyBatis + XML 映射（非 MyBatis-Plus），Druid 连接池 |
| Service | 接口 + Impl（`service` / `service.impl` 包）。本项目无 RPC 消费方，此举为与参考项目约定一致，非技术必需 |
| 实体 | 纯 POJO + Lombok，无 BaseEntity；`Long id` 数据库自增 |
| 返回包装 | `ServiceResult<T>`，分页 `PagedVO<T>` |
| 对象链 | Query → Param → BO → VO |
| 参数校验 | Query 自带 `checkQuery()` 返回错误串 |
| 建表 | InnoDB + utf8mb4；下划线命名；`uk_` / `idx_` 前缀；**不建外键约束**，关联完整性由应用层保证 |
| 对象存储 | 火山 TOS，复用 `TosUtil` 封装（`tosPutBytes` / `getUrlByKey`） |

### 有意偏离参考项目的两处

**1. 增加全局异常处理 `@RestControllerAdvice`**

参考项目在每个 Controller 内 try-catch `BizException`。1.1 的校验失败分支密集（格式伪造、编码非法、体积超限、解析超时），逐个捕获会产生大量重复且易遗漏。统一收口为 `ServiceResult.fail(code, msg)`，**返回结构不变，对前端完全兼容**。

**2. 文件上传采用后端中转，不用 STS 前端直传**

参考项目两种模式并存，本项目必须选中转，原因是硬性的：1.1 需在服务端完成 magic number 校验、编码判定、解析与双哈希判重。前端直传会使文件先落 TOS，服务端仍需下载回来才能校验，多一次网络往返；且判重命中时文件已进 TOS，违反"命中不写 OSS"的约定。<1MB 文档后端中转无压力。

### 暂不引入的基建

Dubbo、Apollo、XXL-Job、RocketMQ、Redisson、网关 SDK 均不引入。配置用本地 `application.yml`，鉴权初期从简。

> **演进映射（重要）**：参考项目的 `ark_video_task` 任务表 + XXL-Job 轮询补偿 + Redis 分布式锁 + MQ 后处理，是为"提交远程 AI 任务 → 异步执行 → 结果回调"场景设计的。**1.1 无任何外部异步依赖，不需要其中任何一件**；但 1.2 的 LLM 调用恰好属于该场景，届时可整套复用其字段设计（`queryCount` / `lastQueryTime` 退避、终态结算、重试上限）。现在不实现。

<br />

## 1.1 组件划分

```
asset-web
  DocumentController          上传入口、版本列表
  DocumentUploadQuery         checkQuery()：上传意图、projectId、documentId

asset-biz
  DocumentService             逻辑文档的新建与查询
  DocumentVersionService      ★ 1.1 主流程编排（PRD 1.1.1 十步）
  ├─ FileValidator            体积 / 后缀 / magic number / 编码
  ├─ DocumentParser           策略接口：MdParser / TxtParser / DocxParser
  ├─ TextNormalizer           规范化 + normalizer_version
  ├─ HashCalculator           raw / normalized SHA-256
  ├─ TosConfig / TosProperties  TOS 客户端 Bean 与配置绑定
  └─ TosUtil                  对象存储读写

asset-dao
  DocumentVersionEntity       document_version 表映射
  DocumentVersionMapper       插入 + 三类唯一键查询（接口 + XML）
  db/schema.sql               project / document / document_version 建表
```

`DocumentParser` 采用策略模式：三种格式差异真实存在且会扩展（未来可能加 PDF）。其余组件保持朴素实现，不做多余抽象。

### 当前实现进度（2026-11-27）

**1.1 全链路已实现**，`mvn clean test` 全绿（41 条用例，1 条 TOS 连通用例按环境变量门控跳过）。

已实现：

- 三模块 Maven 骨架、根 POM 版本仲裁、`application.yml`（数据源 / Druid / multipart 上限 / TOS 环境变量占位 / `app.current-user` / 上传阈值）
- `asset-dao`：三个 Entity、三个 Mapper 接口 + XML、`db/schema.sql`（三张表，可重复执行）
- `asset-biz`：`TextNormalizer`、`HashCalculator`、`TosConfig` / `TosProperties` / `TosUtil`、`FileValidator` / `EncodingDetector`、`MdParser` / `TxtParser` / `DocxParser`（策略）、`CurrentUserProvider` + `ConfigCurrentUserProvider`、`ProjectService` / `DocumentService` / `DocumentVersionService` 接口与 `service.impl` 下对应实现（十步编排在 `DocumentVersionServiceImpl`）
- `asset-web`：启动类、`ServiceResult`、全局异常处理、`ProjectController`（新建 / 列表 / 删除）、`DocumentController`（上传 / 文档列表 / 版本列表 / 删除）、Query / VO
- 删除操作：文档软删（`deleted = 1`，版本与 TOS 原件保留）；项目删除守卫（有活文档拒绝，`PROJECT_NOT_EMPTY`），均记录 `update_by`
- 测试：全部位于 `asset-biz/src/test`（含迁回的两个既有测试），编排层用 Mockito 隔离 DB 与 TOS
- 前端：独立仓库 `test-asset-library-ui` 已建立，页面编译与 `/api` 代理链路已验证（后端未启动时代理返回 5xx，前端统一弹"无法连接后端服务"）

**端到端已验证（2026-11-27，真实 MySQL + TOS，经前端代理 5173）**：新建项目 → 新建文档 v1 → 同文件重传命中 `IDENTICAL_FILE` → 全角逗号噪声命中 `CONTENT_UNCHANGED` → 真实变更生成 v2 → 版本/文档列表 → 非法后缀与伪造 docx 拒绝 → 项目删除守卫 → 文档软删 → 项目软删，13 步全部符合预期；库内确认软删标记与版本不可变。

待实现：第二章变更维护（第 10 步分流当前只返回 `versionNo`，v≥2 提取被明确拒绝）；前端浏览器手工验收。1.2 已实现，见下节。

### 本轮实现决策（保守默认，待审查确认）

1. **document 行落库时机**：文件校验与判重全部通过后、TOS 上传之前插入（对象键含 `document_id`，必须先有 id）。后续步骤失败时补偿物理删除本次创建的空文档。已知代价：TOS 上传成功但版本落库失败时留下孤儿对象（TOS 无事务，量小接受，后续可加清理任务）。
2. **跨文档相同拒绝（2026-11-27 变更，已确认）**：新建文档命中项目内 normalized 判重时抛 `DOCUMENT_CONTENT_DUPLICATED`，message 携带对端文档名，引导用户到该文档下上传新版本。拒绝发生在 document 落库与 TOS 上传之前，零副作用、无需补偿。已知接受：跨文档判重为先查后插，唯一索引只保护同文档，并发下可能漏判（单用户练手，不加锁）。返回体 `notice` 字段保留为预留位，不再填充。
3. **空文件（0 字节）拒绝**：`FILE_EMPTY`（PRD 未规定，取保守默认）。
4. **编码白名单**：UTF-8（含 BOM）/ GB18030，严格解码，两者皆非法即拒绝；UTF-16 等暂不支持。
5. **解析超时**：`parse-timeout-ms` 配置位保留，未启用强制超时（文件可信、毫秒级解析，练手阶段不引入执行器复杂度）。

<br />

## 1.2 结构化需求（2026-11-28 已实现）

**形态：LLM 增强型 Workflow，不是 Agent。** 管道固定：切块 → 逐块提取 → 三道校验闸门 → 重试 → 落库。分工原则：原文定位由代码确定性生成，语义提取交给 LLM，输出由程序校验。

### 组件划分

```
asset-ai/（独立 Python 服务，Maven 不管理，自带 .venv）
  app/chunker.py     确定性切块：标题路径 + 1-based 行号 + 逐字原文，块 ID B1..Bn
  app/extractor.py   OpenAI 兼容端点封装，PROMPT_VERSION=1 冻结
  app/pipeline.py    三道闸门（schema / 引文子串 / 覆盖率）+ 每块重试 2 次 + 整体失败
  app/main.py        FastAPI，POST /extract、GET /health

asset-biz
  ai/AiExtractionClient          JDK HttpClient 同步调用，异常转译三类错误码
  service/RequirementExtractionService  编排：版本校验 → TOS 取原件解析 → 调 AI → 复核 → 事务替换

asset-web
  RequirementController          POST /api/documents/versions/{id}/extract（同步长超时 300s）
                                 GET  /api/documents/versions/{id}/requirements

asset-dao
  requirement_item               需求条目（uk_version_seq），重跑整版本替换
  requirement_extraction         执行记录只增不改，失败也落 FAILED
```

### 关键约定

- **定位契约**：`lines = text.split("\n")`，块文本 = 行区间逐字回放；LLM 只引用块 ID，禁止产出行号。Java 落库前按同一契约复核（防跨进程漂移与幻觉）
- **仅 v1 开放**：v≥2 抛 `EXTRACTION_VERSION_UNSUPPORTED`，跨版本需求对应留给第二章
- **重跑语义**：事务内先删后插 + 追加执行记录；失败不写半份需求数据，版本本体零影响
- **不确定性一等公民**：MISSING / AMBIGUOUS / CONFLICT，宁可标注缺失，禁止模型补写
- **触发分离**：上传保持毫秒级；前端上传成功后自动调提取接口，版本行点击可手动重跑

### 启动与配置

```bash
cd asset-ai && uv venv .venv && uv pip install -r requirements.txt --python .venv/bin/python
LLM_BASE_URL=... LLM_API_KEY=... LLM_MODEL=... .venv/bin/uvicorn app.main:app --host 127.0.0.1 --port 8000
```

三个 LLM 环境变量缺任一即 503，Java 转译为 `EXTRACTION_FAILED` 并落 FAILED 记录。后端连接配置在 `app.extraction`（base-url / timeout-ms）。

### 验证状态

- Python 23 测全绿（切块契约 / 三道闸门 / 重试 / 整体失败，mock LLM）；Java 59 测全绿（含复核拒绝、事务替换顺序、FAILED 记录）
- 真实链路已验证：上传 v1 → 提取 → TOS 读取 / 解析 / 跨进程调用 / 失败记录落库与查询均符合预期
- **未验证**：真实 LLM 提取（待配置 API key）；黄金样例端到端与浏览器手工验收待 key 就绪后执行

<br />

## 1.3 测试用例草稿生成（2026-11-30 已实现）

**形态：LLM 增强型 Workflow，不是 Agent。** 读取已成功提取的需求条目和数据库中的测试规范配置，调用 asset-ai 生成固定字段的测试用例草稿，Java 复核后整版本替换草稿并追加执行记录。

### 组件划分

```
asset-ai/（独立 Python 服务）
  app/case_generator.py     固定 prompt、输出 schema 闸门、覆盖 / 追溯校验、重试
  POST /generate-cases      生成测试用例草稿，整体失败转 422

asset-biz
  ai/AiGenerateCasesClient          JDK HttpClient 同步调用，异常转译错误码
  service/TestSkillService          测试规范配置：只增版本、active 查询
  service/TestCaseDraftService      生成编排：读需求 / 规范 → 调 AI → 复核 → 事务替换

asset-web
  TestSkillController      POST /api/test-skills、GET /api/test-skills/active、GET /api/test-skills/{id}
  TestCaseController       POST /api/documents/versions/{id}/test-cases/generate
                           GET  /api/documents/versions/{id}/test-cases

asset-dao
  test_skill                测试规范版本；content_json 固定结构
  test_case_draft           用例草稿；重跑生成整版本替换
  test_case_generation      生成执行记录；失败也落 FAILED
```

### 关键约定

- **测试规范必须手动创建**：没有 active 配置时生成直接失败，不自动初始化默认值
- **生成入口手动触发**：需求提取成功后由版本详情页调用生成接口
- **固定用例字段**：`title / preconditions / steps / expected_result / priority / case_type / risk_points / requirement_seq / requirement_title`
- **需求追溯由快照落库**：`requirement_title / requirement_quote / requirement_block_id` 来自已存需求条目，生成服务不信任模型自报标题
- **覆盖最小闸门**：有需求条目时，每个需求至少生成 1 条用例；无需求条目则允许空草稿
- **失败保留旧草稿**：AI 失败或复核失败只落 FAILED 执行记录，不删除上一版草稿

### 验证状态

- Python 57 测全绿：新增评审 Agent 循环 / 闸门 / 步数上限 / 协议纠错测试（mock LLM）
- Java `mvn test` 全绿（113 测）：新增评审编排、审核门禁、草稿指纹、单条编辑测试

<br />

## 1.4 待审核与人工确认（2026-12-03 已实现）

**形态：这一步内部两件事性质不同——「评估报告」是真 Agent，「展示与确认」是纯 Workflow。**
「评一份用例集好不好」没有固定管道可写：查什么、查多深、先查哪条取决于数据本身，由模型自主规划；代码只提供工具与缰绳。人工确认（接受 / 驳回 / 门禁）是状态机 + 程序校验，引入自主性零收益。

### Review Agent（asset-ai）

```
app/review_agent.py   Agent 循环：每轮输出 {"tool":...} 取证或 {"final_report":...} 交卷
  工具（只读，内存上下文）：list_requirements / get_requirement /
                        get_block_text（原文由 chunk 确定性重切，与提取侧同一契约）/
                        find_cases / get_case
  缰绳：MAX_TOOL_STEPS=15 工具步数、MAX_TURNS=25 总轮次、
        报告闸门（schema / 引用存在性 / 证据子串 / 覆盖完整性 / 风险来源）
  输出不合规以对话反馈退回模型自纠，耗尽即整体失败（ReviewError → 422）
  单轮输出小（工具调用/增量结论），天然规避中转端点对长生成的掐流
app/extractor.py      LlmClient.chat：通用多轮对话，流式聚合 + JSON 输出模式
POST /review-cases    入参 version_id/file_type/text/requirements/cases（Python 无状态）
```

初始上下文只给需求与用例**摘要**，细节由模型经工具自取——与固定管道一次性全量输入的本质差异，也是 Agent 的体现点。

报告主体：`overall`（PASS / PASS_WITH_CONCERNS / NEEDS_REWORK）、`coverage`（每需求一条）、`findings`（case_seq / requirement_seq 二选一 + issue_type + severity + 逐字 evidence_quote + 建议）、`uncertainty_risks`（只能来自 1.2 已有不确定性，模型只做关联）、`unchecked_items`（声明未取证项，不猜）。`prompt_version = 1` 冻结。

闸门分工：证据子串（转义等价，复用 pipeline._quote_supported）只在 Python 侧；Java 复核引用存在性、枚举与覆盖完整性（ReviewReportServiceImpl.verify）。报告是参考性产物，核心幻觉风险是批评不存在的用例 / 漏评需求，Java 守最后一道门。

### 人工确认（确定性 Workflow）

```
asset-biz
  service/ReviewReportService   评估编排：门槛 → 读需求/草稿 → TOS 取原文（同 1.2 形态，含 NBSP 清洗）
                                 → 调 Agent → 复核 → 落报告（只增不改，失败也落 FAILED）
  service/ReviewService         审核页聚合视图 + 提交审核（门禁 + 审核记录）
  hash/DraftFingerprintCalculator  草稿集 SHA-256 指纹（seq 升序 + 字段定序 + \u0001 分隔，硬契约）
  service/TestCaseDraftService.updateDraft  单条草稿编辑（只更新可编辑字段，追溯快照锁定）

asset-web
  ReviewController    GET  /api/documents/versions/{id}/review（聚合视图）
                       POST /{id}/review-report（触发评估，同步长超时）
                       POST /{id}/review-submit（提交审核）
  TestCaseController  PUT  /{id}/test-cases/{seq}（单条草稿编辑）

asset-dao
  test_case_review_report   评审报告执行记录，只增不改，携带 draft_fingerprint
  test_case_review_record   人工审核记录，一次提交一条（第 5 步发布的数据来源）
```

### 关键约定

- **报告-草稿指纹绑定**：草稿被编辑或重跑生成后指纹变化，旧报告即失效；提交审核被门禁拦下（`REVIEW_REPORT_OUTDATED`），必须重新评估。防的是用户基于针对旧草稿的报告做出发布决定
- **提交门禁三条**：报告未过期；每条需求至少保留一条未驳回用例（全部驳回须重新生成）；每条用例 requirement_seq 指向存活需求（重跑提取后追溯断裂的草稿不得过审）
- **报告 findings 不作硬门禁**：报告是参考，带着问题发布由人决定（PRD：人工确认）
- **驳回必填意见**：整体 REJECTED 与单条驳回都要意见，落审核记录供追溯
- **审核记录只增不改**：重复提交 = 追加新记录，最新一条即当前状态
- **风险项直接消费 1.2 不确定性**：MISSING / AMBIGUOUS / CONFLICT 映射到受影响用例，模型只做关联与解读，不得自造风险

### 验证状态

- Python 57 测、Java 113 测全绿（Agent 循环 / 闸门 / 门禁 / 指纹 / 编辑，mock LLM）
- **未验证**：真实 LLM 端到端评审（待启动 asset-ai 后触发）；前端审核页待联调（独立仓库）
- 存量库需执行 `db/migrate-1.4-review.sql`（新库直接跑 schema.sql）

## 数据表结构

### document（逻辑文档）

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| id | BIGINT AUTO_INCREMENT | 主键 |
| project_id | BIGINT | 归属项目 |
| name | VARCHAR(255) | 逻辑文档名，如《登录模块 PRD》 |
| create_by / create_time / update_by / update_time | | 审计字段 |
| deleted | TINYINT DEFAULT 0 | 0 正常 / 1 删除 |

索引：`idx_project_deleted (project_id, deleted)` —— **普通索引，非唯一**

**同名唯一性由应用层保证**：新建/改名前查询 `(project_id, name, deleted=0)` 是否已存在。

不建唯一键的原因：`deleted` 只有 0/1 两个取值，若纳入唯一键，则同名文档删除第二次时会与已有 `deleted=1` 记录冲突，导致无法删除。改用应用层查重后，`deleted` 保持直观布尔语义，`WHERE deleted = 1` 可正常使用。

> 已知缺陷（接受）：并发创建同名文档时可能插入两条活记录。与 version_no 的取舍一致——当前单人场景不做并发控制。

### document_version（文档版本）

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| id | BIGINT AUTO_INCREMENT | 主键 |
| document_id | BIGINT | 所属逻辑文档 |
| version_no | INT | 内容的第几次演进，从 1 起 |
| raw_sha256 | CHAR(64) | 原始文件字节哈希 |
| normalized_text_sha256 | CHAR(64) | 规范化文本哈希 |
| normalizer_version | INT | 规范化规则版本 |
| tos_key | VARCHAR(512) | 原件对象键 `project_id/document_id/version_no` |
| original_filename | VARCHAR(255) | 仅用于展示，不参与对象键 |
| file_type | VARCHAR(16) | md / txt / docx |
| file_size | BIGINT | 字节数 |
| source | VARCHAR(64) | 来源 |
| create_by / create_time | | 审计字段 |

索引：
- `uk_doc_raw (document_id, raw_sha256)`
- `uk_doc_norm (document_id, normalized_text_sha256)`
- `uk_doc_version (document_id, version_no)`

**设计说明**：
- **无 status 字段**：判重命中不落库、处理失败不落库，表中每条记录必然是有效新版本，单值字段无信息量（见 PRD 1.1.3）
- **无 update_time / deleted**：版本是不可变资产，只增不改。将来若需软删再补
- 三个唯一索引是数据正确性的最终防线

#### version_no 分配策略（当前阶段）

**采用 `SELECT COALESCE(MAX(version_no), 0) + 1`，不做并发控制。**

这是明确接受的已知缺陷，不是遗漏：

- 并发上传同一文档的不同内容时，两请求可能算出相同版本号，后者插入撞 `uk_doc_version` 并报错
- **不会产生脏数据**——唯一索引拦住了错误写入，失败方只是收到错误提示
- 当前为单人学习场景，同一文档的并发更新概率极低

**升级路径（需要时再做）**：捕获唯一键冲突后，重查 raw / normalized 两类哈希以区分冲突来源——命中则为并发判重，幂等返回；未命中则为版本号争用，重读 MAX 后重试（上限 3 次）。该方案不改表结构、不引入行锁，避免把 TOS 网络 IO 关进事务。

> 不采用 `document.next_version_no` 行锁自增：PRD 规定「先 OSS 后 DB」，行锁会将 TOS 上传的网络耗时包含在锁持有期内。

### project（项目 / 工作空间）

**定位：带归属的工作空间，同时是资产隔离边界。**

它承担三项职责，均由已确定的设计反推而来：

| 职责 | 来源 |
| --- | --- |
| 文档命名的唯一性作用域 | 应用层查重 `(project_id, name, deleted=0)`，见 document 表设计 |
| 内容相似度提示的比对范围 | PRD 1.1.1「项目内 normalized 内容相同提示」 |
| **RAG 检索的隔离边界** | 跨项目资产严格隔离，见下 |

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| id | BIGINT AUTO_INCREMENT | 主键 |
| name | VARCHAR(128) | 项目名 |
| description | VARCHAR(512) | 描述，可空 |
| owner_id | BIGINT | 归属人 |
| create_by / create_time / update_by / update_time | | 审计字段 |
| deleted | TINYINT DEFAULT 0 | 0 正常 / 1 删除 |

索引：`idx_owner_deleted (owner_id, deleted)` —— **普通索引，非唯一**

同名唯一性由应用层保证，理由同 document。

#### 关键约定

**1. 资产严格隔离**

A 项目的需求生成用例时，**只能检索 A 项目内的已审核资产**。向量库写入与检索必须携带 `project_id` 过滤条件，缺失即视为越权。

理由：不同业务线的需求混检会产出张冠李戴的用例，且这类错误在人工审核中不易察觉。隔离是安全边界，不是性能优化。

**2. 逻辑删除统一约定**

`project` 与 `document` 的 `deleted` 均为 TINYINT 0/1，**不纳入任何唯一键**。同名唯一性由应用层查重保证。

原因：0/1 只有两个取值，纳入唯一键后同名记录最多容纳两行（一活一死），第二次删除必然冲突。

实现注意：查活记录用 `deleted = 0`，查已删用 `deleted = 1`，Mapper 层统一，不得混用其他写法。

**3. 有文档时禁止删除项目**

删除前校验该项目下是否存在未删除的 document，存在则拒绝并提示先处理文档。

不允许级联软删（误删代价过大），更不允许产生查不到的孤儿文档。实现只需一次 count 查询。

**4. 不设 project_key**

TOS 对象键已使用数字 id（`project_id/document_id/version_no`），无需人类可读标识。增加该字段只会多一个唯一性约束需要维护。

#### 已知局限（接受）

**本项目无访问控制。** `owner_id` 仅表达归属事实，接口层不做权限校验——任何知道 `project_id` 的人都可访问。当前架构不引入用户体系与网关鉴权，故无法实现真正的权限控制。

单人学习场景下可接受。**转为多人使用前，必须补齐用户身份认证与 `project_member` 成员角色模型**，否则 `owner_id` 只是装饰。

<br />

## 当前用户身份

### 问题

`project.owner_id` 与各表 `create_by` / `update_by` 均需"当前用户是谁"。参考项目通过 `com.med.gateway.sdk.context.GatewayContextHolder.getUserId()` 获取，依赖公司网关注入身份。**本项目不引入网关 SDK，该上下文不存在。**

### 方案：配置固定单用户 + 可替换 Provider

```yaml
app:
  current-user:
    id: 1
    name: jason
```

```java
public interface CurrentUserProvider {
    Long getUserId();
    String getUserName();
}
```

当前唯一实现 `ConfigCurrentUserProvider` 从配置读取。所有 Service 通过该接口取值，**禁止在业务代码中硬编码用户 id**。

### 为什么留这个接口

它不是抽象层，是**替换点**：将来接入真实鉴权时，新增 `GatewayCurrentUserProvider` 并切换 Bean，Service 层无需改动。

反面做法是各处直接 `setCreateBy(1L)`——届时需全项目搜索修改，且必然遗漏。一个接口两个方法的成本，换取未来零散改动。

### 边界（重要）

- **Provider 只回答"我是谁"，不回答"我能否访问"**。引入它不等于有了权限控制，上文「无访问控制」的局限依然成立
- 不从请求头取用户 id：header 可任意伪造，会使 `owner_id` 的归属语义变得虚假，比配置写死更差
- 这是**显式的桩**，诚实表达"当前系统只有一个用户"，而非填充假数据

