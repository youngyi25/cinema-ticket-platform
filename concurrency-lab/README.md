# Seat Rush Lab

这是一个与正式影院业务前端分开的并发抢座实验台，用来在答辩现场直观展示：

- 同一场次、同一座位同时收到多个真实锁座请求。
- 每单可自定义 1–8 个座位，并发请求会争抢同一组座位。
- Spring Boot 通过 Redis Lua 原子锁座，只允许一个请求成功创建订单。
- 成功订单随后通过订单详情接口再次回读，并复查座位图，证明订单已落库且座位已锁定。
- 页面显示每个请求的成功/拒绝状态、端到端耗时、P50/P95/Max 延迟和拒绝原因。

它不会修改正式业务页面、数据库表结构或订单代码。正式前端仍是
`cinema-app/src/main/resources/static/`，本工具只放在独立的
`concurrency-lab/` 目录。

## 为什么不是纯静态 HTML

浏览器自身对同源并发连接数有限制，而且真实 Session、Redis 锁座和数据库落库都必须
经过 Spring Boot。因此这里采用“单页界面 + 单文件 Python 服务”的最小结构：

- `index.html`：全部界面和交互，无 npm、无前端框架、无构建步骤。
- `server.py`：只使用 Python 标准库，负责 Session 登录、并发发令和结果回读。

不需要安装任何 Python 包。

## 启动

先启动正式影院系统，确认下面两个地址可用：

- Spring Boot：`http://127.0.0.1:8080`
- Redis：`127.0.0.1:6379`

然后在项目根目录运行：

```powershell
python concurrency-lab/server.py
```

打开 <http://127.0.0.1:8099>。

如果后端不在默认地址：

```powershell
python concurrency-lab/server.py --backend http://127.0.0.1:8080 --port 8099
```

页面内输入本地测试账号登录。建议使用专门的普通用户账号，不要使用生产凭据。
账号密码只在当前实验服务进程中用于建立 Session，不写入仓库，也不会返回给页面。

## 判据

一轮实验只有同时满足以下条件才显示 `PASS`：

1. N 个并发锁座请求中恰好 1 个成功。
2. 成功订单能通过 `GET /order/{id}` 回读。
3. 当前用户的订单列表能命中该订单。
4. 再次查询座位图时，目标座位组中的每个座位状态都为 `已锁`。

同一账号在同一场次有未支付订单时，业务接口会拒绝再次锁座。实验台在新一轮开始时会
自动取消上一轮遗留的实验订单；也可以点击控制区的释放按钮手动释放。

## 数据核验

页面“数据库回读”区域会显示数据库订单 ID、订单号、订单状态、请求 ID 和座位复查结果。
如果使用 MySQL，可在答辩时补一条只读查询：

```sql
SELECT id, order_no, member_id, session_id, seat_ids, status,
       request_id, created_at
FROM `order`
WHERE request_id LIKE 'lab-%'
ORDER BY id DESC
LIMIT 20;
```

不要把本地数据库密码、测试账号或导出数据提交到仓库。

## 边界

这个工具验证的是同一座位的并发互斥与持久化结果，不替代正式性能压测。论文中的 TPS、
P95/P99 数字仍应在固定的 MySQL 8 + Redis 环境、固定机器和固定并发阶梯下单独采集。
