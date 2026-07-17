# word2sql - 多Agent智能数据分析助手

基于 Spring Boot 3.x + LangChain4j 的 Agentic 多 Agent 协作数据分析系统，
支持自然语言转SQL、数据查询、图表生成、报告撰写全流程自动化。

## 技术架构

```
Spring Boot 3.2 + LangChain4j 0.35 + MySQL 8.0 + Redis 7
     │
     ├── 5个Agent角色（规划/查询/可视化/报告/校验）
     ├── 有限状态机编排（FSM驱动Agent流转）
     ├── 共享上下文池（Redis持久化）
     ├── 任务快照与回溯（每个节点自动快照）
     └── 全链路追踪（记录每个Agent执行详情）
```

## 快速启动

### 方式一：Docker Compose（推荐）

```bash
# 一键启动（MySQL + Redis + 应用）
docker-compose up -d

# 查看日志
docker-compose logs -f app
```

启动后访问 http://localhost:8080

### 方式二：本地开发

#### 1. 启动依赖服务

```bash
# 仅启动 MySQL 和 Redis
docker-compose up -d mysql redis

# 初始化数据库（Docker会自动执行sql/init.sql）
# 如手动初始化：
mysql -h localhost -u root -proot123456 word2sql < sql/init.sql
```

#### 2. 配置大模型

编辑 `src/main/resources/application.yml` 中的 `langchain4j.model` 配置：

```yaml
# 方式A：使用OpenAI
langchain4j:
  model:
    base-url: https://api.openai.com/v1
    api-key: sk-your-key
    model-name: gpt-4o

# 方式B：使用DeepSeek（国内推荐）
langchain4j:
  model:
    base-url: https://api.deepseek.com/v1
    api-key: sk-your-key
    model-name: deepseek-chat

# 方式C：使用Ollama本地模型
langchain4j:
  model:
    base-url: http://localhost:11434/v1
    api-key: ollama
    model-name: qwen2.5:14b
```

#### 3. 编译运行

```bash
# 编译
./mvnw clean package -DskipTests

# 运行
java -jar target/word2sql-1.0.0-SNAPSHOT.jar
```

## API 接口

### 1. 提交分析任务（同步）

```bash
curl -X POST http://localhost:8080/api/analysis/execute \
  -H "Content-Type: application/json" \
  -d '{"request": "分析最近30天的销售趋势，按品类统计销售额占比，并生成分析报告"}'
```

响应包含完整的分析结果：查询数据、ECharts图表配置、分析报告、执行链路。

### 2. 提交分析任务（异步）

```bash
# 提交任务，返回taskId
curl -X POST http://localhost:8080/api/analysis/execute/async \
  -H "Content-Type: application/json" \
  -d '{"request": "对比各城市的用户数量和消费金额"}'

# 查询任务状态
curl http://localhost:8080/api/analysis/status/{taskId}
```

### 3. 查看执行链路追踪

```bash
curl http://localhost:8080/api/analysis/trace/{taskId}
```

返回每个Agent的输入输出、思考过程、耗时、成功/失败状态。

### 4. 查看任务快照历史

```bash
curl http://localhost:8080/api/analysis/snapshots/{taskId}
```

### 5. 恢复/重试任务

```bash
curl -X POST http://localhost:8080/api/analysis/resume/{taskId}
```

### 6. 获取数据库元数据

```bash
curl http://localhost:8080/api/analysis/metadata
```

### 7. 查看状态机定义

```bash
curl http://localhost:8080/api/analysis/fsm
```

## 测试示例

```bash
# 示例1：销售趋势分析
curl -X POST http://localhost:8080/api/analysis/execute \
  -H "Content-Type: application/json" \
  -d '{"request": "分析最近30天每天的订单总金额和订单数量趋势"}'

# 示例2：品类销售分析
curl -X POST http://localhost:8080/api/analysis/execute \
  -H "Content-Type: application/json" \
  -d '{"request": "统计各商品品类的销售总额和销售数量，找出最畅销的品类"}'

# 示例3：用户画像分析
curl -X POST http://localhost:8080/api/analysis/execute \
  -H "Content-Type: application/json" \
  -d '{"request": "分析VIP用户和普通用户的消费差异，各等级用户的数量和消费总额"}'

# 示例4：城市分布分析
curl -X POST http://localhost:8080/api/analysis/execute \
  -H "Content-Type: application/json" \
  -d '{"request": "统计各省份的用户数量和订单金额分布"}'
```

## 项目结构

```
word2sql/
├── pom.xml                          # Maven配置
├── Dockerfile                       # Docker镜像构建
├── docker-compose.yml               # Docker编排
├── sql/
│   └── init.sql                     # 数据库初始化（含模拟数据）
└── src/main/
    ├── java/com/word2sql/
    │   ├── Work2SqlApplication.java # 启动类
    │   ├── config/
    │   │   ├── LangChain4jConfig    # LLM模型配置（多模型切换）
    │   │   └── RedisConfig          # Redis序列化配置
    │   ├── model/
    │   │   ├── TaskState            # 状态枚举（9种状态）
    │   │   ├── TaskContext          # 共享上下文（核心数据模型）
    │   │   ├── SubTask              # 子任务
    │   │   ├── AgentResult          # Agent执行结果
    │   │   ├── TaskSnapshot         # 任务快照
    │   │   └── TraceRecord          # 追踪记录
    │   ├── fsm/
    │   │   ├── TaskStateMachine     # 有限状态机（流转+回退）
    │   │   └── StateTransition      # 状态转换定义
    │   ├── context/
    │   │   └── ContextManager       # 共享上下文管理器（Redis）
    │   ├── snapshot/
    │   │   └── TaskSnapshotService  # 任务快照服务
    │   ├── agent/
    │   │   ├── BaseAgent            # Agent基础接口
    │   │   ├── PlanningAgent        # 任务规划Agent
    │   │   ├── DataQueryAgent       # 数据查询Agent（Text-to-SQL+自修正）
    │   │   ├── VisualizationAgent   # 可视化Agent（ECharts生成）
    │   │   ├── ReportAgent          # 报告生成Agent
    │   │   └── ValidationAgent      # 结果校验Agent
    │   ├── sql/
    │   │   ├── SqlValidator         # SQL安全校验（DML拦截+注入检测）
    │   │   └── MetadataService      # 数据库元数据服务
    │   ├── trace/
    │   │   └── TraceService         # 全链路追踪服务
    │   ├── orchestrator/
    │   │   └── AgentOrchestrator    # Agent编排器（核心调度）
    │   └── controller/
    │       └── AnalysisController   # REST接口
    └── resources/
        ├── application.yml          # 主配置
        └── application-docker.yml   # Docker环境配置
```

## 核心设计

### 有限状态机流程

```
CREATED → PLANNING → DATA_QUERYING → VISUALIZING → REPORT_GENERATING → VALIDATING → COMPLETED
              ↓            ↓                                    ↓
           FAILED     自动重试(×3)                         不通过→ROLLBACK→回退到对应节点
                                                                  ↓
                                                            最多回退2次
```

### 5个Agent角色

1. **PlanningAgent** - 需求拆解，生成执行计划
2. **DataQueryAgent** - Text-to-SQL + 安全校验 + 失败自修正（最多3次）
3. **VisualizationAgent** - 根据数据特征自动选择图表类型，生成ECharts JSON
4. **ReportAgent** - 基于数据和图表撰写结构化分析报告
5. **ValidationAgent** - SQL安全复核 + 数据逻辑校验 + 报告完整性检查

### SQL安全保障

- DML/DDL操作全面拦截（INSERT/UPDATE/DELETE/DROP/TRUNCATE等）
- SQL注入模式检测
- 自动添加LIMIT防止大结果集
- 多语句执行拦截
- JOIN数量限制
- 表结构元数据注入提升Text-to-SQL准确率

## 模拟数据

数据库包含8张业务表，预填充：
- 30个用户（覆盖全国主要城市）
- 40个商品（电子产品/服装/食品/家居/美妆5大品类）
- 14个分类
- ~500条订单（近6个月，含完整订单项）
- 用户统计、每日统计、销售排行等聚合表
