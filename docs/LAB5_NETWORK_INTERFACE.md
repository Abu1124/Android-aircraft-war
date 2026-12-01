# 实验五网络功能交接文档

版本：1.0；日期：2026-12-01；适用工程：AircraftWar2026（Java，minSdk 30）。
后端实现方：张昊昊；Android 工程交接方：吴振邦。
本文描述账号登录、云端排行榜、WebSocket 联机对战及 SQLite 接入。HTTP 使用系统 API；WebSocket 使用 OkHttp 4.12；androidTest 使用 MockWebServer 4.12，不打入正式 App。

## 0. 同伴先看这里

本次新增：

- 账号注册 / 登录页面，登录态保存在本地；
- 云端排行榜页面，按难度查询服务端榜单；
- 提交成绩时可选「同时上传到云端」，本地保存成功后自动调用后端。
- 联机大厅邀请、实时比分及结算（第10节）；本地排行榜默认使用 SQLite（第9节）。

继续复用的接口和页面：

- RankActivity、RankAdapter、RankRepository 和 RankDao 契约保持不变；工厂切换到 SqliteRankDao。
- RankSubmitActivity 保留本地优先保存，再可选上传云端。
- GameActivity、BaseGame 增加对战比分及结算协调，音乐封装和碰撞算法继续复用。

也就是说，实验四的页面和实验二/三的游戏逻辑仍然可以独立运行，断网也不受影响。

需要注意的两点：

1. 工程路径含中文时 Gradle 会直接拒绝构建，`gradle.properties` 已加 `android.overridePathCheck=true`，**不要把这一行删掉**；若你把工程挪到纯英文路径，这一行保留也无害。
2. 模拟器里的服务器地址填 `http://10.0.2.2:8080/api/v1`，不能填 `127.0.0.1`（那指向模拟器自己）。

## 1. 文件归属

Java 源码前缀均为 `app/src/main/java/edu/hitsz/`。

### 1.1 新增文件（我方，无需你修改）

| 文件 | 职责 |
|---|---|
| `net/ServerConfig.java` | 服务器地址的唯一存储点（SharedPreferences，key `server_base_url`），每次请求重新读取 |
| `net/Session.java` | 登录态：`userId / username / nickname`，提供 `isLoggedIn()` / `clear()` |
| `net/ApiClient.java` | 全 App 共用的 HTTP 客户端，`get()` / `post()`，负责建连、超时、拆包、切线程 |
| `net/ApiException.java` | 统一的失败类型：后端业务码，或传输层错误（-1 连不上、-2 返回格式不对） |
| `net/CloudScore.java` | 云端榜单的一行：名次、昵称、分数、对局时间 |
| `account/LoginActivity.java` | 服务器地址 + 测试连接 + 登录/注册切换 |
| `cloud/CloudRankActivity.java` | 云端排行榜页面：难度筛选、加载/空/失败状态、刷新 |
| `cloud/CloudRankAdapter.java` | 云端榜单的 BaseAdapter，行复用与第一名高亮 |
| `res/layout/activity_login.xml` | 登录页布局 |
| `res/layout/activity_cloud_rank.xml` | 云端排行榜布局 |
| `res/layout/item_cloud_rank.xml` | 云端榜单行布局（无删除按钮） |

### 1.2 修改的既有文件（改动都很小）

| 文件 | 改了什么 |
|---|---|
| `AndroidManifest.xml` | 加 `INTERNET` 权限、`android:usesCleartextTraffic="true"`、注册两个新 Activity（均 `exported="false"`） |
| `application/MainActivity.java` | `onCreate` 加两个按钮的跳转；`onResume` 刷新登录状态文字 |
| `res/layout/activity_main.xml` | 排行榜下方加「云端排行榜」「登录 / 注册」两个按钮和一个状态 TextView |
| `rank/RankSubmitActivity.java` | 新增「同时上传到云端」勾选框；本地保存成功后再调 `POST /scores`；页面导航等原有逻辑未改 |
| `res/layout/activity_rank_submit.xml` | 分数输入框下方加一个 CheckBox 和一行说明文字 |
| `res/values/strings.xml` | 追加网络相关中文文案 |
| `gradle.properties` | 加 `android.overridePathCheck=true` |

### 1.3 明确未动的文件

`rank/RankActivity.java`、`rank/RankAdapter.java`、`rank/RankRepository.java`、`rank/RankDao.java`、`rank/MemoryRankDao.java`、`music/*`、`aircraft/*`、`bullet/*`、`items/*`、`shooting/*`、`observer/*`。

## 2. 网络层设计

### 2.1 线程模型

安卓有两条硬约束：主线程不能联网，工作线程不能碰 UI。`ApiClient` 用一个单线程池加一个主线程 Handler 同时解决：

```text
主线程   Activity 调用 ApiClient.get/post（立即返回）
           ↓
工作线程 HttpURLConnection 发请求 → 读响应 → 解析统一响应包
           ↓
主线程   Handler.post 切回 → callback.onSuccess / onError
```

页面侧只有回调，不需要自己 `new Thread`，也不需要自己写 `runOnUiThread`。

### 2.2 错误表示

所有失败都收敛成 `ApiException`：

| 情况 | code | 页面表现 |
|---|---|---|
| 后端返回 `code != 0` | 后端业务码（40001 / 40101 / 40901 …） | 直接显示后端给的 `message` |
| 连不上、超时 | -1 | 「连接服务器失败，请检查地址、网络与防火墙」 |
| 返回的不是合法 JSON | -2 | 「服务器返回格式不正确」 |

### 2.3 HTTP 与 WebSocket 的分工

HTTP 使用系统 HttpURLConnection 和 org.json；WebSocket 由 OkHttp 4.12 提供。首次构建需要下载 OkHttp 及其传递依赖，后续缓存完整时可离线构建。页面不直接执行阻塞网络操作。

## 3. HTTP 接口契约

后端是独立的 Spring Boot 工程（8080），接口文档由张昊昊维护。前端只用以下 5 个接口，基础地址统一由登录页的输入框提供。

### 3.1 统一响应包

客户端同时处理 HTTP 成功流与错误流，业务成败以统一 JSON 中的 code 为准；非 JSON 错误响应会显示格式错误。

```json
{ "code": 0, "message": "success", "data": { } }
```

`code = 0` 为成功，其余为失败，`data` 可能为 `null`。

### 3.2 使用的接口

| 方法 | 路径 | 用途 | 前端调用位置 |
|---|---|---|---|
| GET | `/health` | 测试连接 | `LoginActivity` 的「测试连接」 |
| POST | `/auth/register` | 注册 | `LoginActivity` 注册模式 |
| POST | `/auth/login` | 登录 | `LoginActivity` 登录模式 |
| POST | `/scores` | 上传一局成绩 | `RankSubmitActivity` 勾选云端后 |
| GET | `/scores?level=&page=&pageSize=` | 查询榜单 | `CloudRankActivity` |

### 3.3 关键字段

登录 / 注册成功返回：

```json
{ "userId": 2, "username": "zhh", "nickname": "昊昊" }
```

上传成绩请求（`gameTime` 格式必须是 `yyyy-MM-ddTHH:mm:ss`）：

```json
{ "userId": 2, "level": "level1", "score": 860, "gameTime": "2026-12-01T10:35:00" }
```

上传成功返回当前名次：

```json
{ "scoreId": 1024, "rank": 7 }
```

榜单返回（`level` 取 `level1 / level2 / level3`，对应简单 / 普通 / 困难）：

```json
{ "list": [ { "rank": 1, "userId": 3, "nickname": "振邦", "score": 1860,
              "gameTime": "2026-11-10T20:12:00" } ],
  "pagination": { "page": 1, "pageSize": 50, "total": 1 } }
```

## 4. 三个接入点

### 4.1 主菜单

`MainActivity` 在排行榜下方新增两个入口。「登录 / 注册」进 `LoginActivity`，「云端排行榜」进 `CloudRankActivity`。`onResume` 会把底部状态文字更新为「未登录 · 云端功能需先登录」或「已登录：昵称」。

登录是**可选**的：不登录照样能玩单机、用本地排行榜，只有上传成绩和查看云端榜单才需要账号。云端榜单本身不要求登录也能浏览。

### 4.2 成绩上传

`RankSubmitActivity` 在分数下方加了「同时上传到云端排行榜」勾选框：

- 已登录：默认勾选，旁边提示「将以昵称「某某」上传」；
- 未登录：勾选框置灰，提示「未登录，仅保存到本地；登录后可上传云端」。

保存流程是本地优先：先走原来的 `RankRepository.insert`，成功后再发 `POST /scores`，然后提示「本地已保存，云端第 N 名」并进入排行榜。**云端失败不会影响本地保存**，只多弹一条失败提示。

### 4.3 清单

两个新 Activity 都以 `exported="false"` 注册，只有 App 内部能启动。

## 5. 服务器地址与演示

地址存放在 SharedPreferences（`aircraftwar_net` / `server_base_url`），登录页顶部可改，**改完下一个请求立即生效**，不用重启 App。

| 场景 | 填写内容 |
|---|---|
| 模拟器 + 本机后端 | `http://10.0.2.2:8080/api/v1` |
| 真机 + 电脑热点 | `http://<电脑局域网IP>:8080/api/v1`，手机与电脑连同一热点 |
| 真机 + 云服务器 | `http://<公网IP>:8080/api/v1`，安全组放行 8080 |

演示前先点「测试连接」，出现「连接正常，服务器时间 …」再往下走。这一步能排掉地址写错、防火墙拦截、后端没启动三类问题。

## 6. 构建与验证

构建命令（工程路径含中文，靠 `gradle.properties` 里的 `overridePathCheck` 放行）：

```powershell
$env:JAVA_HOME = '<你的 JDK 17+ 路径>'
.\gradlew.bat assembleDebug
```

首次构建需要联网下载依赖（仓库已配阿里云镜像）。离线构建会因缺少 `kotlin-stdlib` 失败，这不是代码问题。

安装与手动验证：

```powershell
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

建议顺序：测试连接 → 注册或登录 → 回主菜单确认状态 → 本地排行榜「添加记录」并勾选云端 → 打开云端排行榜确认数据。

本次已在 API 37 模拟器 + 本地后端完成联调：测试连接、登录、成绩上传、云端榜单均正常。

## 7. 已知限制与未做

1. **本地排行榜已切换到 SQLite**，见第 9 节。`FileRankDao` 没有实现：课程只要求最终使用 SQLite，文件版是过渡形态，这里直接做了最终形态。
2. **联机对战已实现**，见第 10 节。
3. **无令牌。** 后端登录只返回 `userId`，前端存在本地；上传成绩时带上它，服务端不校验归属。
4. **明文 HTTP 与明文密码。** 课程演示环境，仅局域网使用，不要用于任何真实场景。
5. **无重试、无缓存。** 连不上就提示用户改地址重试，不做自动重试。

## 8. 如果要继续做联机对战

前端可以复用本次的 `ServerConfig`（把 `http://` 换成 `ws://`）和 `Session.getUserId()` 作为连接参数；网络线程模型也可以照 `ApiClient` 的写法。具体协议以后端接口文档第 3 节为准。

## 9. 本地排行榜切换到 SQLite（实验四补齐）

新增两个文件，实现的是原有的 `RankDao` 接口：

| 文件 | 职责 |
|---|---|
| `rank/RankDbHelper.java` | `SQLiteOpenHelper`，数据库 `rank.db`、版本 1，建表与索引 |
| `rank/SqliteRankDao.java` | `insert` / `listByDifficulty` / `deleteById` 的 SQLite 实现，含提交去重与事务 |

`RankDaoFactory.create()` 改为返回 `SqliteRankDao`，`isPersistent()` 返回 `true`，`backendName()` 返回 `SQLite`，页面顶部会自动显示「存储方式：SQLite」。

要点：

- 数据库文件位于 `data/data/edu.hitsz.aircraftwar2026/databases/rank.db`，属于应用私有存储：**进程退出、手机重启都还在，卸载 App 时随应用一起删除**；
- 主键用 `AUTOINCREMENT`，删除最大 ID 后不会复用旧 ID，符合契约；
- `RankActivity`、`RankAdapter`、`RankRepository`、`RankRecord` 一行未改，正好对应课件「同一 DAO 接口换实现、界面不动」；
- 未实现 `FileRankDao`。它只是从内存到数据库的过渡形态，课程验收最终看 SQLite；
- 仪器测试使用独立数据库 rank_contract_test.db 和 rank_ui_test.db，不删除正式 rank.db；契约测试关闭连接再重新打开检查，工厂 isPersistent 断言为 true。

本机验证：API 37 模拟器 90 项检查全部 PASS、0 FAIL（原 79 项加新增 11 项）。

以上90项是同伴原始验证记录。合并前审查新增 Lab5Instrumentation，覆盖真实 HTTP/WS 本地连接、中文 JSON、登录页、云榜筛选、上传失败保留本地成绩、旧连接迟到回调、断线退出与结算恢复；最终结果见 LAB4.md。

## 10. 联机对战（WebSocket）

### 10.1 服务端（独立 Spring Boot 工程）

| 文件 | 职责 |
|---|---|
| `ws/WebSocketConfig.java` | `@EnableWebSocket`，把处理器注册到 `/ws` |
| `ws/BattleWebSocketHandler.java` | 连接生命周期：解析 `userId`、转发消息、断线回调 |
| `ws/BattleService.java` | 内存态：连接表、房间表、消息路由、结算落库 |
| `ws/BattleRoom.java` | 一次对局：双方 id、分数、阵亡标记 |
| `entity/Battle.java`、`mapper/BattleMapper.java` | 对局结束后写 `battle` 表 |

依赖新增 `spring-boot-starter-websocket`。要点：

- 连接地址 `ws://{host}:8080/ws?userId={id}`；`userId` 必须在 `user` 表里存在，否则直接关闭连接；
- 同一账号重复连接时挤掉旧连接；每条连接有独立 `connectionId`，**旧连接迟到的关闭回调不会踢掉新连接**（没有这个保护，重连后会被旧连接的 close 事件误伤）；
- `WebSocketSession.sendMessage()` 非线程安全，所有 session 用 `ConcurrentWebSocketSessionDecorator` 包装后再保存；
- 分数只更新内存，双方都阵亡（或一方掉线）时才比较分数并写一行 `battle`；
- 掉线判负：连接关闭回调里直接把另一方判为胜者，不等剩余一方死亡。

### 10.2 Android 端

| 文件 | 职责 |
|---|---|
| `net/BattleClient.java` | OkHttp WebSocket 客户端，进程内单例；回调统一切主线程 |
| `net/OnlineUser.java` | 大厅里的在线玩家 |
| `battle/BattleLobbyActivity.java` | 大厅：连接、在线列表、发起邀请、接收邀请 |
| `res/layout/activity_battle_lobby.xml` | 大厅布局 |

改动：

- `app/build.gradle.kts` 新增 **okhttp 4.12**——这是本项目唯一新增的第三方库。安卓没有内置 WebSocket 客户端，HTTP 部分仍然走零依赖的 `HttpURLConnection`；
- `BaseGame.Events` 新增 `onScoreChanged(int)`，分数一变就回调；
- `GameActivity` 增加对战模式：实时把比分发给服务端、顶部显示「对手 昵称：分数」、阵亡后等待结算、结算弹窗、退出判负确认；
- 主菜单新增「联机对战」入口；清单注册大厅 Activity；
- 结算消息 `RESULT` 带 `reason` 字段（`NORMAL` / `OPPONENT_LEFT`）。对方掉线判胜时，弹窗标题显示「对方掉线」、正文写明「对方已掉线，判你获胜」，避免出现「0 : 400 却判我赢」这种看不懂的结算。

### 10.3 连接地址怎么来

复用登录页的服务器地址，只把 scheme 换成 `ws` 并去掉 `/api/v1`：
`http://10.0.2.2:8080/api/v1` → `ws://10.0.2.2:8080/ws?userId=4`。

### 10.4 验证

- 服务端：Java 双客户端探针跑完整流程（在线列表 → 邀请 → 接受 → 实时比分 → 阵亡 → 结算 → 错误码 → 掉线判负），14 项全部 PASS；
- 客户端：API 37 模拟器上的 App 与探针联调通过——大厅正确显示对方、邀请与开局、比分实时刷新、对方掉线后弹出「胜利」。

### 10.5 已知限制

- 不做并发与幂等：同一时间只能有一局；
- 邀请没有超时自动取消，需要对方手动拒绝或掉线；
- 房间只存在内存里，服务端重启会丢失进行中的对局；
- 对局成绩不自动上排行榜，前端收到 `RESULT` 后需要自己调 `POST /scores`（当前未接）。

### 10.6 合并前生命周期修正

- BattleClient 用连接代次隔离旧连接消息、失败和关闭回调，已排队的过期 UI 回调也失效；关闭握手会应答。
- 大厅只在前台接收事件，系统返回键断开连接，销毁时按所有者释放 Listener，进入对局时保留连接。
- GameActivity 收到断线后停止游戏和声音，提供返回菜单按钮，不将未收到服务端结算的断线擅自判为胜负。
- 服务器结算会停止游戏和音乐；后台收到结算先保存，回前台显示结果，不恢复已结束的游戏。
- 旧对话框的 dismiss 回调不能清空新对话框引用。
- 服务器地址不合法时显示错误，不在主线程抛出未捕获异常。
