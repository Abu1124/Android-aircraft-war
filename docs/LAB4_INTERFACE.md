# 实验四接口与协作交接文档

> 状态更新（2026-12-01，PR #1）：本文保留最初交接时的分工和接口契约。当前工厂已切换为 SqliteRankDao，RankDbHelper/SQLite 持久化已接入；FileRankDao 未实现。本文中“当前内存”“同伴待完成”属于原交接状态，最终实现和审查记录以 LAB4.md、docs/LAB5_NETWORK_INTERFACE.md 为准。SqliteRankDao 额外提供 close()（AutoCloseable）供隔离测试释放连接，不改变三个 RankDao 方法。

版本：1.0；日期：2026-12-01。适用工程：AircraftWar2026（Java，minSdk 30）。共同基线：实验三提交 `ad14390`。本文对应本次新增的实际 Java 接口，不是 HTTP API 文档。

## 0. 同伴先看这里

当前已完成：排行榜页面、BaseAdapter/ViewHolder、空榜/加载/失败提示、按难度查看、添加记录、按ID确认删除、游戏结束姓名录入、异步调用存储接口、重复提交保护和内存联调实现。

你需要完成：同一套 `RankDao` 接口的**文件版本和 SQLite 版本**，随后修改 `RankDaoFactory` 接入。最终运行版本应使用 SQLite。不要重写排行榜 Activity、Adapter、游戏结束 Handler 或音频代码。

**当前默认是 MemoryRankDao，仅当前进程有效。退出进程后成绩丢失；切换页面不会丢失。页面已明确提示，不代表实验四的持久化部分已经完成。**

读取顺序建议：第2节字段 → 第3节DAO契约 → 第4节工厂接入 → 第7/8节实现建议 → 第10节验收。

## 1. 文件归属与开发范围

下列路径均相对仓库根目录，Java源码前缀为 `app/src/main/java/edu/hitsz/`。

| 文件/目录 | 负责人 | 状态与约束 |
|---|---|---|
| `rank/RankRecord.java` | 双方确认，已提供 | 固定DTO及校验规则；修改字段或构造器前先沟通 |
| `rank/RankDao.java` | 双方确认，已提供 | 固定的3个同步方法；两种存储实现完全一致 |
| `rank/RankStorageException.java` | 双方确认，已提供 | 存储错误统一异常类型 |
| `rank/RankDaoFactory.java` | 同伴接入点 | 改create方法和后端说明，不改get方法的共享实例语义 |
| `rank/MemoryRankDao.java` | 我方已完成 | 内存参考实现；不是待提交的文件/数据库成果 |
| `rank/RankRepository.java` | 我方已完成 | 工作线程与主线程回调桥接，同伴不另起一套回调接口 |
| `rank/RankIntents.java` | 我方已完成 | 页面参数常量，同伴不用改 |
| `rank/RankActivity.java` | 我方已完成 | 查询、筛选、确认删除、刷新和错误处理 |
| `rank/RankAdapter.java` | 我方已完成 | 展示数据和删除回调，不直接访问文件或数据库 |
| `rank/RankSubmitActivity.java` | 我方已完成 | 姓名/分数录入、校验、保存与跳转 |
| `application/MainActivity.java`、`GameActivity.java` | 我方已完成 | 菜单入口及游戏结果接入 |
| `res/layout/activity_rank.xml`、`item_rank.xml`、`activity_rank_submit.xml` | 我方已完成 | ListView、行布局、输入页 |
| `rank/FileRankDao.java` | 同伴待新增 | 应用私有文件存储 |
| `rank/RankDbHelper.java` | 同伴待新增 | SQLiteOpenHelper建库和版本管理 |
| `rank/SqliteRankDao.java` | 同伴待新增 | SQLite持久化实现 |
| `src/androidTest/java/edu/hitsz/rank/RankDaoContract.java` | 已提供，双方复用 | 对空的隔离DAO执行契约检查 |

不属于此次同伴接入范围：登录、HTTP服务端、在线排行榜、网络权限、修改碰撞/音效规则。课件第3页的四项功能及第14页的接口隔离是本次范围；分难度和提交去重是结合已有项目约定的工程规则。

## 2. RankRecord数据模型

包名：`edu.hitsz.rank`。类为final，字段不可变。

```java
public RankRecord(long id, String name, int score, long time,
                  int difficulty, String submissionId)
```

| 字段 | 类型 | 约定 |
|---|---|---|
| id | long | 新增草稿必须为0；写入后查询记录必须>0；全榜全难度唯一，不能用显示位置替代 |
| name | String | 非null；构造器执行trim；去首尾空格后1～20个Unicode码点，不得包含ISO控制字符 |
| score | int | 0～2147483647；不允许负数；0分也是合法成绩 |
| time | long | >0；Unix epoch毫秒，实际使用System.currentTimeMillis；存数字，不存显示格式 |
| difficulty | int | EASY=0、NORMAL=1、HARD=2，与GameActivity既有值一致 |
| submissionId | String | 1～64个ASCII字母、数字、下划线或连字符；UI使用UUID字符串，同一次提交重试保持不变 |

getter：`getId/getName/getScore/getTime/getDifficulty/getSubmissionId`。

辅助方法：

- `withId(long id)`：复制同一份内容，仅替换ID；插入成功时可用 `record.withId(newId)`。
- `samePayload(RankRecord other)`：比较姓名、分数、时间、难度、提交标识，忽略数据库ID。
- `requireDifficulty(int difficulty)`：校验0～2，否则IllegalArgumentException。
- `RankRecord.ORDER`：分数降序、时间降序、ID降序，与数据库查询顺序必须一致。

示例（此ID为草稿，不能直接当数据库行使用）：

```java
RankRecord draft = new RankRecord(
    0, "张三", 345, System.currentTimeMillis(), RankRecord.EASY,
    java.util.UUID.randomUUID().toString());
long id = dao.insert(draft);
RankRecord stored = draft.withId(id);
```

不要持久化“第几名”。排名由当前难度的查询结果位置+1计算，同分时也显示连续的1、2、3……，没有并列名次。以后用户删除第一名，剩余记录重新显示排名。

## 3. RankDao：必须保持一致的接口

```java
package edu.hitsz.rank;
public interface RankDao {
    long insert(RankRecord record);
    java.util.List<RankRecord> listByDifficulty(int difficulty);
    boolean deleteById(long id);
}
```

三个方法均为**同步方法**。它们由我方RankRepository的单个工作线程调用，不要在DAO中再创建Handler、弹Toast、操作Activity或异步返回假结果。

### 3.1 insert

输入：非null RankRecord，且 `getId()==0`。

成功返回：实际存储记录的正数ID。不得返回0、-1或列表下标。方法返回时数据应已经完成本次持久化，不能只是排进另一个尚未完成的写入任务。

幂等规则：

1. 找不到同submissionId：新增，分配新ID并返回。
2. 已存在相同submissionId，且samePayload为true：不新增、不修改时间，返回原ID。
3. 已存在相同submissionId，但姓名、分数、时间或难度不同：抛RankStorageException，不覆盖原成绩。

幂等的作用是避免双击、页面重建或失败重试造成重复记录。它不是账号ID，也不是用姓名/分数判断重复。两条姓名、分数、时间完全相同但submissionId不同的记录，必须允许分别存在。

删除某记录后，本契约不要求永久保留其submissionId墓碑；再次提交已删除的key可视为重新添加，分配新ID。删除后不能复用旧的数字ID。

错误：非0草稿ID为IllegalArgumentException，null为NullPointerException；实际读写失败、损坏数据、提交内容冲突等使用RankStorageException。不要吞掉异常后返回“成功”。

### 3.2 listByDifficulty

输入：difficulty为0、1、2之一。

输出：只包含此难度的记录，顺序为：

```sql
ORDER BY score DESC, time DESC, _id DESC
```

没有记录时返回新的空List，不返回null。返回内容应是快照，与DAO内部集合分离；调用者清空或修改这个List不能影响存储。记录本身使用不可变RankRecord。

出错时抛异常，不能返回空表伪装成没有成绩。UI对此会显示“读取失败，请刷新”，与真实空榜区分。

Cursor必须在DAO内部关闭，不能将Cursor或SQLiteDatabase暴露给Adapter。

### 3.3 deleteById

输入：全局唯一的正数ID。

- 找到并成功删除：true。
- ID合法但已不存在：false，这不是存储失败。
- id<=0：IllegalArgumentException。
- 写入/数据库异常：RankStorageException。

必须按ID删除，不按姓名、分数、位置或排序后的下标删除。UI删除回调传入的是当前行记录的ID，同名同分的另一行不得受影响。

### 3.4 一致性、线程和资源

- 实现应线程安全；即使当前Repository串行调用，也不要让实现依赖某个Activity实例或主线程。
- 一次新增/删除应原子完成；失败时不能留下半个文件或半条记录。
- DAO保存Application Context，不能静态持有Activity。
- 工厂与Repository在应用进程内共享DAO。Activity退出不会close共享DAO，也不应因此删除记录。
- 接口没有close方法，不要私自加一个要求Activity调用的生命周期协议。SQLiteOpenHelper可由进程共享；隔离测试中自行管理测试实例。
- Cursor、输入输出流在各次操作内及时关闭。数据库事务务必在finally中endTransaction。

## 4. RankDaoFactory：同伴怎样接入

目前实际代码：

```java
private static RankDao create(Context applicationContext) {
    return new MemoryRankDao();
}
public static boolean isPersistent() { return false; }
public static String backendName() { return "内存联调版"; }
```

文件版完成后替换为：

```java
private static RankDao create(Context applicationContext) {
    return new FileRankDao(applicationContext);
}
public static boolean isPersistent() { return true; }
public static String backendName() { return "应用私有文件"; }
```

最终SQLite版替换为：

```java
private static RankDao create(Context applicationContext) {
    return new SqliteRankDao(applicationContext);
}
public static boolean isPersistent() { return true; }
public static String backendName() { return "SQLite"; }
```

需要你提供构造器 `FileRankDao(Context)`、`SqliteRankDao(Context)`。请保留Factory.get(Context)的共享实例及Application Context转换。

切换后**停止并重新启动应用进程**：Factory和Repository都会缓存实例，不支持运行时悄悄热切换。正常切换不需要“清除应用数据”，否则会把待验证的持久化记录一起清空。

Activity/Adapter无需改动，也不应出现 `new SqliteRankDao(...)` 或“如果后端是SQLite就...”等判断。页面上的后端说明由工厂两个方法自动提供。

## 5. RankRepository与UI调用流程

实际异步接口：

```java
RankRepository.get(context).insert(record, Callback<Long>);
RankRepository.get(context).listByDifficulty(difficulty, Callback<List<RankRecord>>);
RankRepository.get(context).deleteById(id, Callback<Boolean>);

public interface Callback<T> {
    void onSuccess(T value);
    void onError(RuntimeException error);
}
```

执行过程：主线程接收点击 → rank-storage串行工作线程执行DAO → 主Looper回调 → 更新列表、提示、跳转。

因此DAO不需要知道页面，也不需要接收Callback。回调固定在主线程；后台写入一旦接受，不会因页面关闭而强行中断。若页面已销毁，UI忽略回调，但写入本身仍可完成。重新进入排行榜会重新查询。

读取时，RankActivity用请求版本号避免旧难度的慢查询覆盖新难度结果。删除成功后重新查询并notifyDataSetChanged；失败时不假装已经删除。新增时提交按钮和输入框会暂时禁用，失败后恢复重试。

注意：单线程Executor是进程级共享组件，不随单个Activity销毁关闭，否则其他页面就不能继续使用。

## 6. 页面、Intent参数和游戏成绩来源

所有新增Activity均已在AndroidManifest注册为exported=false，不需要网络或外部存储权限。

### 6.1 RankActivity

打开排行榜：

```java
Intent intent = new Intent(context, RankActivity.class);
intent.putExtra(RankIntents.DIFFICULTY, 0);
startActivity(intent);
```

未传难度或值越界时，页面使用简单模式。onResume重新查询；onNewIntent接受新的难度。顶部可切换难度、返回、刷新；底部“添加记录”进入输入页。

### 6.2 RankSubmitActivity

参数常量均在RankIntents中，实际字符串如下：

| 常量 | 字符串 | 类型 | 说明 |
|---|---|---|---|
| DIFFICULTY | edu.hitsz.rank.difficulty | int | 0/1/2；默认0 |
| SCORE | edu.hitsz.rank.score | int | 有此参数则视为真实游戏成绩，分数框不可编辑；未传则允许手动输入 |
| TIME | edu.hitsz.rank.time | long | epoch毫秒；未传时使用打开表单的时间 |
| SUBMISSION_ID | edu.hitsz.rank.submission_id | String | 游戏结束生成并传入；未传则表单自行生成UUID |

表单允许输入姓名，校验1～20可见码点；手动分数须在int非负范围内。保存成功后进入对应难度排行榜，表单finish；保存失败留在表单并显示错误。当前没有编辑已保存记录功能。

### 6.3 真实游戏结束

```text
BaseGame → onGameOver(score) → GameActivity主线程Handler
  → 生成本局submissionId和time → 显示结果框
  → 点击“记录成绩” → RankSubmitActivity（固定本局分数）
  → RankRepository.insert → RankDao.insert
  → 成功后RankActivity查询展示
```

结果框仍保留实验三的“再来一局”和“返回菜单”。取消输入或从排行榜返回游戏时，可以再次打开同一局的成绩输入，仍使用同一submissionId。新一局结束时生成新key。GameActivity与表单都在Bundle中保存相应key/time，以支持页面重建后的同次重试。

不能让DAO根据当前时间偷偷改写传入time，否则同一次提交重试的payload会变化。不能在查询时新增默认演示记录。正常游戏分数取Handler消息，不从玩家填写的数字反向修改游戏模型。

## 7. 文件版建议实现方案（同伴）

该节描述实现建议；FileRankDao尚未由我方编写。编码可使用Android自带org.json，不需要第三方依赖。

路径示例：

```java
File file = new File(applicationContext.getFilesDir(), "rank_records.json");
```

不要硬编码 `/data/data/...` 或桌面records路径，也不要申请公共存储权限。

建议格式：

```json
{
  "version": 1,
  "nextId": 3,
  "records": [
    {"id": 1, "name": "张三", "score": 345, "time": 1796000000000,
     "difficulty": 0, "submissionId": "734150f6-53f2-44ab-95ec-854b704d4fa0"},
    {"id": 2, "name": "李四", "score": 700, "time": 1796000001000,
     "difficulty": 1, "submissionId": "c0efca62-01c1-4b73-acf2-a0581c91da91"}
  ]
}
```

- nextId单独持久化，删除最大ID后也不能回退；不能只用“现存最大ID+1”而造成旧ID复用。
- 文件首次不存在表示空榜，不是错误。格式损坏、读写失败则抛异常，不要静默重建空文件丢掉用户数据。
- insert/delete按“读取完整数据 → 校验/修改副本 → 原子写回 → 返回成功”完成。
- 可使用Android AtomicFile保护替换写入，失败时恢复原文件；内存缓存不能在写入失败后先变成新状态。
- 存储和读取字符统一UTF-8；姓名可能含中文、逗号、引号或emoji，避免无转义CSV分割。
- listByDifficulty筛选后使用RankRecord.ORDER排序；返回新List。
- 同一文件的访问串行化，避免并发写入互相覆盖。

文件版验收通过后保留实现，便于展示“同DAO接口换存储”；最终工厂再切SQLite。

## 8. SQLite版建议实现方案（同伴）

新增RankDbHelper extends SQLiteOpenHelper，数据库名建议 `rank.db`，初始版本1；onCreate建表。示例结构：

```sql
CREATE TABLE rank (
    _id INTEGER PRIMARY KEY AUTOINCREMENT,
    name TEXT NOT NULL,
    score INTEGER NOT NULL CHECK(score >= 0 AND score <= 2147483647),
    time INTEGER NOT NULL CHECK(time > 0),
    difficulty INTEGER NOT NULL CHECK(difficulty BETWEEN 0 AND 2),
    submission_id TEXT NOT NULL UNIQUE
);
CREATE INDEX idx_rank_order ON rank(difficulty, score DESC, time DESC, _id DESC);
```

表字段映射：`_id→id`、`submission_id→submissionId`，其他同名。查询选择列建议固定，不使用Cursor列序号的隐含假设，可用getColumnIndexOrThrow。

查询：

```java
db.query("rank", columns, "difficulty=?",
    new String[]{String.valueOf(difficulty)}, null, null,
    "score DESC, time DESC, _id DESC");
```

删除：

```java
int count = db.delete("rank", "_id=?", new String[]{String.valueOf(id)});
// count==1返回true，count==0返回false；数据库异常必须上抛。
```

新增流程建议：

1. 开启事务。
2. 按submission_id查询是否已有记录。
3. 已有则比较完整payload：相同返回原ID，不同抛RankStorageException。
4. 没有则用ContentValues写入，省略_id字段，让SQLite分配ID。
5. insertOrThrow返回有效ID；事务成功后返回。
6. finally关闭Cursor并结束事务，SQLiteException转换为带cause的RankStorageException。

**不要用INSERT OR REPLACE实现去重**：它可能删除原行再新增，改变ID或覆盖成绩。UNIQUE约束仍需保留，用来防止并发重复写入。SQL条件使用占位参数，不拼接用户姓名。

onUpgrade本次若没有实际版本升级需求，不必制造“清库升级”。以后升级应写迁移策略，不能照抄课件DROP TABLE示例导致全部成绩丢失。

## 9. 文件→SQLite是否需要迁移旧数据

课件要求改用SQLite及界面接口不变，没有明确要求自动导入旧文件。两种实现的契约一致性和各自持久化是必验收内容；自动导入是额外项。

如果你实现自动导入，应另行约定一次性迁移标识、事务、submissionId去重和失败重试；不要擅自把页面首次打开当作每次重导入的入口。不要静默丢掉旧文件，也不要导入时产生重复记录。文件ID与数据库ID不能随意冲突；导入策略需和双方确认。

## 10. 契约检查与联合验收

### 10.1 已提供的检查入口

测试源码：`app/src/androidTest/java/edu/hitsz/rank/RankDaoContract.java`。

```java
RankDaoContract.verify(dao, (condition, message) -> {
    if (!condition) throw new AssertionError(message);
});
```

传入的是**空的、隔离的测试存储**。检查会实际插入和删除记录，不可对真实用户排行榜直接运行。它验证空榜、正数递增ID、筛选排序、姓名trim、查询快照、提交幂等、冲突失败、精确删除、缺失ID和非法难度。

当前Lab4Instrumentation对新的MemoryRankDao运行契约检查，再测试真实页面。文件/SQLite完成后，同伴需要新增各自隔离的测试入口，例如给实现增加仅测试可见的文件名/数据库名构造器。不要把生产数据库清空来凑测试前置条件。

### 10.2 同伴必须补的持久化检查

| 场景 | 预期 |
|---|---|
| 首次没有文件/数据库 | 新建所需结构，空List |
| 新增后重新创建DAO | 数据、ID和时间保留 |
| 强制停止App再启动 | 已保存记录仍存在 |
| 删除后重启 | 被删记录不恢复 |
| 删除最大ID再新增 | 新ID不复用旧ID |
| 两条同名同分不同key | 都能保存，删除只影响目标ID |
| 相同key相同payload重试 | 返回原ID，条数不变，重启后也一样 |
| 相同key不同payload | 明确失败，旧记录不被覆盖 |
| SQLite姓名含引号 | 正常存取，不破坏SQL |
| 文件写入中断/损坏 | 有明确失败或原文件恢复，不悄悄清空 |
| Cursor/流反复打开 | 无未关闭资源警告 |

### 10.3 共同验收顺序

1. 工厂接FileRankDao，启动后添加记录/真实游戏保存，筛选、删除、重启检查。
2. 替换为SqliteRankDao，停止并重启进程；在不改Activity和Adapter的情况下重复操作。
3. 确认第一名高亮、长列表滚动视图复用、删除第一名重新编号、空榜/失败提示。
4. 开始一局游戏，通过结果框“记录成绩”保存，分数不可编辑，进入对应难度榜。
5. 返回原游戏再次提交同一局相同姓名，不能多一条记录；再开一局应允许新增。
6. 检查声音、前后台暂停和实验二/三既有功能没有回归。

构建命令（Windows，JDK路径按各自环境调整）：

```powershell
$env:JAVA_HOME = 'D:\Android development\jbr'
.\gradlew.bat assembleDebug assembleDebugAndroidTest lintDebug --offline
# 首次依赖未下载时去掉--offline
```

当前设备测试runner：`edu.hitsz.application.Lab4Instrumentation`，其中复用了实验二/三回归检查。

我方最终已在API37模拟器通过79项检查（44项既有回归、35项排行榜及契约检查），构建及Lint成功，Lint为0错误、42警告。该结果仅覆盖内存联调版，不替代本节文件/SQLite持久化检查。

```powershell
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w edu.hitsz.aircraftwar2026.test/edu.hitsz.application.Lab4Instrumentation
```

Runner当前包含“内存后端说明”断言；切换持久化版本后，请将这一条改为验证工厂isPersistent为true，不要删掉其他检查来规避失败。不要只看命令退出码，需检查输出中是否出现FAIL，确认所有预期PASS。

## 11. GitHub协作与交付

1. 共同基线先同步到实验三 `ad14390`。本次我方新文件也需以授权后的Git提交或整份源码交接；仅发送本文不足以获得RankRecord/RankDao等实际类。
2. 同伴建议在 `feature/lab4-storage` 开发。我方页面与Adapter尽量不改，模型/接口变动先沟通。
3. 同伴提交应包含两个存储实现、Helper、工厂切换、相关隔离测试和验证记录；不要提交.idea、build、local.properties、APK、临时测试库或个人代理凭据。
4. 本地生成的 `rank.db` 和用户成绩文件是运行数据，不是源码，不应从模拟器导出后加入Git。
5. 合并前检查两个版本均实现同一个接口；最终默认SQLite且页面显示正确的后端说明。
6. 如需由Codex执行commit/amend/rebase，仍按用户规则先获得明确授权。本次代码和文档尚未提交/推送。

工程相邻目录提供 `AircraftWar2026-lab4-handoff.zip` 源码交接包，包含本接口所引用的共享类、页面和测试。包内没有.git、local.properties、.idea、build或evidence；同伴可以先用它联调，之后再与双方约定的Git分支合并。不要将别人电脑的local.properties覆盖到自己的环境。

## 12. 同伴完成后请回传

- 文件版与SQLite版的源码文件及分支/提交号。
- 最终工厂使用哪种实现，数据库名、表名、版本号。
- 新增、删除、重启保留、重复提交的验证结果。
- 是否做旧文件导入；如果没有，直接注明，不要写成已实现。
- 已知限制、失败处理策略，以及是否改过本文接口。

完成这些内容后，我方页面应能直接运行在你的持久化实现上，无需把SQL或文件路径加入界面代码。
