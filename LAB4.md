# 实验四：排行榜与 SQLite 持久化

日期：2026-12-01；基于实验三ad14390。详细接口以 [docs/LAB4_INTERFACE.md](docs/LAB4_INTERFACE.md) 为准。

## 我方已实现

- 菜单排行榜入口、独立排行榜Activity及清单注册。
- ListView、自定义BaseAdapter、ViewHolder、行复用、排名/姓名/分数/时间展示及第一名高亮。
- 按简单/普通/困难查看、空榜/加载/失败状态、刷新按钮。
- 行末删除按钮与确认对话框，按稳定记录ID删除，成功后重新查询并刷新；失败不假装删除。
- “添加记录”表单、姓名与整数校验、防重复点击。
- 游戏结束结果框增加“记录成绩”，传递实际分数、难度、时间与固定提交标识；真实游戏分数在表单中不可编辑。
- 统一RankRecord/RankDao、异常类型、工厂、工作线程Repository，数据和展示分离。
- 无默认虚假成绩的MemoryRankDao用于独立联调，支持本进程内新增、查询、筛选、排序、精确删除与提交去重。
- 可复用的RankDaoContract及实验四页面集成检查，保留实验二/三回归检查。

## 同伴接入及 PR 审查结果（2026-12-01）

PR #1 新增 RankDbHelper、SqliteRankDao，并将工厂默认实现切为 SQLite。数据库 rank.db 版本1，提交标识唯一，查询按难度筛选并按分数、时间、ID降序；使用事务完成去重与新增，Cursor 自动关闭。

FileRankDao 未实现；最终交付使用 SQLite。原交接文档中的文件实现为早期分工建议，以下列表保留作历史交接记录，不代表当前仍使用内存后端。

审查修正：页面集成测试使用 rank_ui_test.db，契约测试使用 rank_contract_test.db，均不删除正式 rank.db；SqliteRankDao 实现 AutoCloseable，测试关闭连接后再重开验证持久化。页面、Adapter、Repository 继续依赖原 RankDao 接口。

## 原交接任务（历史）

- FileRankDao：应用私有目录文件读写、排序、删除、原子更新、重启保留。
- RankDbHelper与SqliteRankDao：SQLite建表及相同接口的读写、提交去重、Cursor/事务管理。
- RankDaoFactory切换、后端说明与文件/数据库隔离测试。
- 真正的跨进程持久化验收，以及双方联合检查。

最终页面显示“存储方式：SQLite”。早期交接版本使用内存联调；当前默认实现已替换为 SQLite。

## 本地验证

构建和设备检查的原始记录位于本机evidence/lab4（由.gitignore排除）。最终assembleDebug、assembleDebugAndroidTest和lintDebug均成功；Lint为0错误、42警告。API37模拟器的79项检查全部PASS，其中包括实验二/三的44项回归，以及共享DAO契约、空榜、录入校验、防双击、行高亮复用、删除取消/确认、难度筛选和游戏成绩保存链路。

已查看空榜、首条成绩高亮、游戏成绩录入三类截图，并修正浅色页面系统栏图标的对比度。部分模拟器连接曾中断，恢复并等待启动完成后重跑验证；最终结果不使用中断时的失败输出。

源码交接包（位于工程相邻目录AircraftWar2026-lab4-handoff.zip）包含本次源码、接口文档及测试源码，不含.git历史、本机配置、构建产物或运行成绩。可解压打开，或在共同Git基线应用源码差异；接收方仍需配置自己的SDK。

内存后端不会验证或承诺“强制停止后保留”。同伴接入持久化后需按接口文档第10节补测，而不是把内存检查结果充当文件/SQLite验收。

## 提交与交接

同伴已通过 PR #1 提交完整界面、共享接口、SQLite 和网络功能；本次审查在 PR 分支修复生命周期与测试隔离问题，通过验证后合并。原始接口文档保留作为双方协作契约。

## 合并前最终验证

- Windows Rabbit / JBR25，API37模拟器：assembleDebug、assembleDebugAndroidTest、lintDebug 均通过；Lint 0错误、54警告，未关闭检查或新增baseline。
- 默认 Lab5Instrumentation：127项PASS，0FAIL；保留游戏/音频和SQLite契约回归，增加HTTP、登录与中文昵称、云榜筛选、上传失败保留本地记录、WebSocket重连/过期回调、断线退出、后台结算恢复与页面销毁检查。
- 网络测试连接设备内独立MockWebServer，实际执行HTTP与WS握手/消息；它验证客户端行为，不替代与同伴真实Spring Boot服务的现场双端联调。
- 独立手动检查：通过正式页面新增4321分记录，强制停止，运行完整127项检查，再次强制停止后打开，正式成绩仍在；测试前后rank.db的SHA-256相同。随后从页面删除该测试记录，重新打开确认不再出现。
- 已知边界：FileRankDao未实现，默认SQLite；登录/HTTP沿用课程的无令牌与明文约定；对战结算不自动上传云榜，邀请无超时，真实服务重启会丢失内存对局。

本地证据保存在原工程 evidence/review/pr1-*，由.gitignore排除；不将设备成绩库、构建产物或个人配置加入提交。
