# 影院在线选座票务系统

本项目是本科毕业设计的工程实现，使用 Spring Boot 模块化单体、原生
HTML/CSS/JavaScript、MySQL 8 和 Redis 构建影院在线选座与票务管理系统。

系统覆盖用户注册登录、电影浏览与搜索、场次查询、在线选座、锁座下单、
Mock 支付、电子票、退票、改签，以及管理端影片管理、影厅配置、排片、
订单与退款查询、数据看板和一致性对账。

> 重要说明：支付部分为明确标注的 Mock 支付流程，不代表真实支付渠道接入。
> 项目当前没有实现 LLM 排片功能，相关方案只存在于规划文档中，不能作为已完成的
> 毕设成果或论文创新点。

## 项目目标

本项目重点验证以下工程问题：

1. 使用 Redis Bitmap 表示场次座位状态，降低“场次 × 座位”记录带来的存储和查询压力。
2. 使用 Redis Lua 脚本完成多座位原子锁定，避免并发抢座时出现重复售出。
3. 使用数据库唯一索引、订单状态机和补偿任务处理重复请求、支付与释放撞车等异常。
4. 在同一 Spring Boot 应用中提供用户端和管理端，并实施服务端角色鉴权。
5. 形成可以本地复现、可以演示、可以继续补充论文实验的完整票务流程。

## 已实现功能

### 用户端

| 功能 | 说明 |
| --- | --- |
| 注册与登录 | 支持用户注册、BCrypt 密码存储、Session 登录和退出 |
| 电影浏览 | 展示真实电影资料、海报、类型、导演、演员和简介 |
| 电影搜索 | 按片名、导演、演员或类型搜索，并支持类型和语言筛选 |
| 场次查询 | 按日期和影片查看可售场次 |
| 在线选座 | 展示可售、已锁、已售座位以及分区价格 |
| 锁座下单 | 多座位原子锁定，相同 `requestId` 重试返回原订单 |
| Mock 支付 | 走与支付回调一致的订单状态流转和出票流程 |
| 电影票夹 | 查看待支付、即将观影和历史订单 |
| 取消与退票 | 取消待支付订单，按退票规则计算手续费并返还座位 |
| 改签 | 更换场次或座位，需要补差价时进入待补款状态 |

### 管理端

| 功能 | 说明 |
| --- | --- |
| 数据看板 | 查看订单、收入、退款、场次和一致性状态等运营数据 |
| 影片管理 | 新增、编辑、上下架影片并上传海报 |
| 影院与影厅 | 新增影院，按真实行列网格绘制座位、过道和特殊座位，配置银幕尺寸 |
| 排片管理 | 创建和编辑场次，校验同厅时间冲突、影片与影厅状态 |
| 订单中心 | 按状态、用户、订单号和座位筛选订单 |
| 退款记录 | 查看退票金额、手续费、实退金额和处理状态 |
| 对账运维 | 检查重复售出、支付未出票、超时未释放、座位泄漏和补偿任务 |

## 技术栈

| 类别 | 技术 |
| --- | --- |
| 后端 | Java 17、Spring Boot 3.2.6、Spring MVC |
| 数据访问 | MyBatis-Plus 3.5.7 |
| 数据库 | MySQL 8；H2 用于零依赖演示和隔离测试 |
| 缓存与并发 | Redis、Redisson、Lua 脚本、Bitmap |
| 鉴权 | HttpSession、服务端角色校验、BCrypt |
| 前端 | 原生 HTML、CSS、JavaScript |
| 构建 | Maven 多模块，最终打包为一个可执行 JAR |
| 测试 | JUnit、Spring Boot Test、Python E2E 脚本、浏览器冒烟脚本 |

## 系统架构

### 模块划分

项目保持模块化单体结构，不引入 Spring Cloud、注册中心、网关或独立管理后端。

| 模块 | 职责 |
| --- | --- |
| `cinema-common` | 统一返回体、异常、枚举、Redis Key、Lua 脚本、鉴权模型和通用工具 |
| `cinema-cinema` | 影院、影厅和真实座位布局 |
| `cinema-movie` | 影片资料、搜索、上下架和海报存储 |
| `cinema-schedule` | 场次、排片冲突检测和价格规则 |
| `cinema-ticket` | 座位图、Bitmap 座位库存、原子锁座和出票 |
| `cinema-payment` | Mock 支付单、退款和回调入口 |
| `cinema-member` | 注册、登录、Session 身份、会员和优惠券 |
| `cinema-order` | 订单状态机、超时释放、退票、改签、看板和对账 |
| `cinema-app` | 启动类、配置、建表脚本、演示数据和静态前端 |

### 运行结构

```text
浏览器
  |
  v
Spring Boot 单体应用
  |-- 静态前端
  |-- Session 鉴权
  |-- 用户端 API
  |-- 管理端 API
  |
  |-- MySQL / H2：影院、影片、场次、订单、票根、支付和退款
  |-- Redis：场次座位 Bitmap、幂等键、分布式锁和 Lua 脚本
  |-- 调度任务：超时释放扫描、补偿重试和一致性检查
```

## 核心设计

### 座位库存

每个场次使用一条 Redis Bitmap 保存座位占用状态，避免为每个场次预生成大量
座位记录。座位图查询和锁座操作使用同一套行列与 `seatId` 映射规则。

### 原子锁座

多座位锁定在 Lua 脚本中完成。脚本先检查目标座位是否全部可售，再一次性写入
占用位，保证“全部成功或全部不修改”。数据库中的票根唯一索引作为最终防线。

### 订单与补偿

订单通过状态值表达待支付、已支付、已出票、退票中、已退票、已改签和已取消等状态。
需要超时释放时，系统提供延迟任务和扫表补偿；座位释放失败时记录补偿任务，避免
异常只停留在日志中。

### 身份与权限

用户身份从服务端 Session 解析，浏览器提交的 `memberId` 或角色信息不会被直接信任。
普通用户不能访问管理端接口，管理员权限在服务端校验。

## 项目结构

```text
cinema/
  cinema-app/       启动模块、配置、数据库脚本和静态前端
  cinema-common/    公共组件和基础设施
  cinema-cinema/    影院与影厅
  cinema-movie/     影片与海报
  cinema-schedule/  场次与定价
  cinema-ticket/    座位图与座位库存
  cinema-payment/   Mock 支付与退款
  cinema-member/    用户、注册登录和会员
  cinema-order/     订单、退票、改签和对账
  scripts/          E2E、并发和浏览器冒烟脚本
  concurrency-lab/  独立抢座并发实验台，不属于正式业务前端
  showcase/         前端交互原型，不属于正式业务前端
  AGENTS.md         项目约束
  毕设实施规划.md   后续实施与论文计划
```

## 快速开始

### 环境要求

- JDK 17
- Maven 3.9+
- Redis 5+
- MySQL 8 可选；默认演示使用 H2

所有运行方式都需要本地 Redis。默认地址为 `127.0.0.1:6379`。

### H2 演示模式

H2 模式适合快速查看界面和进行功能演示。应用启动时会自动建表并初始化演示数据。

```powershell
mvn clean package

$env:CINEMA_ADMIN_USERNAME = "local-admin"
$env:CINEMA_ADMIN_PASSWORD = "replace-with-your-password"

java -jar cinema-app/target/cinema-app.jar --server.port=8080
```

打开 <http://localhost:8080>。

管理员账号只会在同时配置用户名和密码时创建。普通用户可以直接在登录页面注册。
不要把本地账号、密码或实际密钥写入仓库和提交记录。

### MySQL 模式

```powershell
mysql -uroot -p -e "CREATE DATABASE IF NOT EXISTS cinema DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;"
mysql -uroot -p cinema -e "source cinema-app/src/main/resources/db/schema-mysql.sql"

$env:MYSQL_USER = "root"
$env:MYSQL_PASSWORD = "replace-with-your-password"
$env:CINEMA_ADMIN_USERNAME = "local-admin"
$env:CINEMA_ADMIN_PASSWORD = "replace-with-your-password"

java -jar cinema-app/target/cinema-app.jar --spring.profiles.active=mysql --server.port=8080
```

已有旧数据库时，应按顺序检查并执行 `cinema-app/src/main/resources/db/` 下的
`migration-v*.sql` 脚本。新数据库直接使用 `schema-mysql.sql`。

## 演示流程

### 用户端

1. 在首页注册普通用户并登录。
2. 浏览或搜索电影，进入影片详情选择场次。
3. 打开座位图，选择可用座位并确认锁座。
4. 在订单详情中完成明确标注的 Mock 支付。
5. 在电影票夹查看电子票。
6. 验证取消待支付订单、退票或改签流程。

### 管理端

1. 使用配置好的管理员账号登录。
2. 在运营总览查看订单、收入和退款数据。
3. 新建或编辑影片，上传海报。
4. 创建影厅，绘制座位与过道并设置银幕尺寸。
5. 创建场次，验证同厅时间冲突拦截。
6. 查看订单、退款记录和对账事件，执行允许的修复操作。

## 主要接口

统一返回格式为：

```json
{
  "code": 0,
  "msg": "ok",
  "data": {}
}
```

| 方法与路径 | 说明 |
| --- | --- |
| `POST /api/auth/register` | 注册普通用户 |
| `POST /api/auth/login` | Session 登录 |
| `POST /api/auth/logout` | 退出登录 |
| `GET /api/auth/me` | 获取当前登录用户 |
| `GET /movie/list` | 查询影片列表 |
| `GET /movie/search` | 搜索影片 |
| `POST /movie/poster` | 上传影片海报，管理员权限 |
| `GET /session/by-movie` | 查询影片场次 |
| `GET /session/{id}/seatmap` | 查询座位图和连座推荐 |
| `POST /order/lock` | 原子锁座并创建订单 |
| `POST /payment/{orderNo}/pay` | 执行 Mock 支付 |
| `GET /order/list` | 查询当前用户订单 |
| `POST /order/{id}/cancel` | 取消待支付订单 |
| `POST /order/{id}/refund` | 申请退票 |
| `POST /order/change` | 申请改签 |
| `GET /order/admin/dashboard` | 管理端数据看板 |
| `GET /order/admin/orders` | 管理端订单分页查询 |
| `GET /order/admin/reconcile/issues` | 查询一致性事件 |
| `POST /order/admin/repair` | 执行允许的修复操作 |
| `POST /admin/bitmap/rebuild` | 重建场次座位 Bitmap |

## 构建与测试

### 自动化测试

截至 2026-12-04，当前 Surefire 报告共 23 个测试套件、76 项测试，失败 0，
错误 0，跳过 0。

```powershell
mvn test
```

测试覆盖注册登录、鉴权、价格计算、座位位图、锁座、支付回调、退款、改签、
超时释放、排片冲突、影厅布局、海报存储和补偿任务等核心逻辑。

### 接口 E2E

启动应用后，在配置了本地测试账号环境变量的终端执行：

```powershell
python scripts/e2e_test.py
python scripts/concurrency_test.py 30
```

验证超时释放和支付释放撞车时，需要使用 1 分钟锁座超时重新启动应用：

```powershell
java -jar cinema-app/target/cinema-app.jar --server.port=8080 --cinema.order.lock-timeout-minutes=1
python scripts/e2e_timeout.py
```

### 浏览器冒烟

`scripts/ui_smoke.js`、`scripts/ui_register_smoke.js` 和
`scripts/ui_user_features_smoke.js` 用于检查主要页面、注册流程、搜索、滚动片单、
购票界面和管理端布局。这些脚本依赖本机 Chrome、Playwright 和当前脚本中的本地路径，
属于本地验证工具。

### 结果口径

- Maven 测试通过只代表当前自动化测试覆盖的代码路径通过。
- H2 场景适合演示和单元测试，最终论文证据应在 MySQL 8 + Redis 环境中重新采集。
- 当前并发脚本用于验证“同一座位只能成功锁定一次”，不能代替完整的 TPS、P95、P99 压测。

## 已知边界

- 支付为 Mock 流程，不包含真实渠道签名、异步通知和多渠道对账。
- 没有实现 LLM 辅助排片，规划文档中的相关内容不属于当前成果。
- 尚无完整 OpenAPI 文档、链路追踪和指标监控。
- 未完成 MySQL + Redis 环境下的正式性能对照实验。
- 未实现取票码核销、开场自动流转、操作审计和多租户隔离。
- `showcase/` 是交互原型，不是正式业务前端，也不能作为 Spring Boot 接口已联调的证明。

## 毕设后续工作

1. 固定论文题目和功能边界，确保题目、实现、实验和文档一致。
2. 在 MySQL 8 + Redis 环境重新执行完整 E2E、超时和并发测试并保存原始结果。
3. 完成 Redis Bitmap + Lua 方案与普通数据库扣减方案的并发对照实验。
4. 补充架构图、模块依赖图、ER 图、订单状态机、座位状态机和关键时序图。
5. 整理功能测试、异常测试、并发测试和恢复测试用例表。
6. 将 README、规划文档、论文和答辩材料中的测试数字及创新点统一。
