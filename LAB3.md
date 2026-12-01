# 实验三实现与验证

日期：2026-11-25。工程：AircraftWar2026；实验二基线提交：8839fc4。继续使用本机 Rabbit、Java、minSdk30 和现有 Gradle 工具链。

## 阅读范围与功能边界

已读取《实验3.pdf》37页，查看页面图；检查 HandlerDemo.zip 和 Actvity_SoundPool.zip 中的主Activity、布局、清单与构建配置。示例工程采用旧版AGP/SDK，本项目借鉴消息处理和音频接口的用法，保留现有可构建环境，没有覆盖成旧版示例工程。

第3页列出的四项内容均落实：难度页面、对应场景跳转、音乐开关、游戏音乐音效。第21–23页的独立音频管理及第28–32页的Handler机制也已接入。

课件中“排行榜页面”的Handler示例是线程通信的思考题，本次使用结果对话框承接游戏结束；排行榜和数据存储仍由后续实验实现。第33–34页的Service为知识介绍，没有要求必须建立后台音乐服务；本次音乐仅随游戏前台播放，不创建长期后台Service。

## 要求逐项对照

| 课件内容 | 实现 |
|---|---|
| 第3、4–9页：难度选择页面、XML布局 | activity_main.xml：标题、简单/普通/困难按钮、音乐与音效开关；MainActivity加载布局 |
| 第10–16页：事件机制 | 按钮setOnClickListener；开关setOnCheckedChangeListener；飞机控制保留onTouchEvent回调 |
| 第17页：Intent跳转与传参 | MainActivity显式启动GameActivity，通过difficulty和audio_enabled传递难度、音频状态 |
| 对应难度游戏场景 | EasyGame/NormalGame/HardGame使用原bg/bg3/bg5背景；沿用上学期参数，简单无Boss，普通加快生成与普通敌机速度，困难再增加普通敌机和Boss血量 |
| 第18、21–22页：MediaPlayer与独立封装 | music.MyMediaPlayer管理唯一BGM，使用prepareAsync；music.GameAudio统一控制，不持有Activity |
| Boss音乐互斥 | Boss生成时释放普通BGM并播放Boss BGM；击毁Boss后恢复普通BGM，始终只保留一个MediaPlayer |
| 第20、23页：SoundPool | music.MySoundPool预加载四个音效，OnLoadComplete成功后才播放，限制并发播放数量 |
| bullet_hit.wav | 英雄子弹命中敌机、敌机子弹命中英雄机时播放 |
| get_supply.wav | 拾取非炸弹道具时播放 |
| bomb_explosion.wav（可选项） | 拾取炸弹道具时播放，本次已完成 |
| game_over.wav | 游戏结束时播放，同时停止BGM |
| 添加音乐开关 | 菜单开关经Intent传递；游戏内开关立即生效，同时控制BGM和音效，关闭后停止已播放声音 |
| 第24–25页：Context | UI由Activity持有；独立音频类仅保存Application Context |
| 第28–32页：Handler | GameActivity静态弱引用Handler绑定主Looper，BaseGame发送音频事件及最终分数消息；handleMessage中操作音频和结果UI |
| 结束后的操作 | 主线程显示结果，暂停渲染；“再来一局”重置状态，“返回菜单”结束GameActivity |
| 生命周期与释放 | onPause暂停游戏/声音，onStop释放播放器与音效池，onResume按需要重建，onDestroy清理Handler消息并彻底释放 |

## 关键知识点

Context：Activity适合创建布局和对话框；音频管理使用Application Context以避免持有页面。

进程与线程：应用主线程处理控件和Handler消息，SurfaceView工作线程执行游戏更新和绘制。Service本身并非工作线程，长耗时任务即使放在Service也仍应异步执行。

Handler链路：碰撞导致英雄机生命归零 → BaseGame在工作线程发送结束消息 → 主Looper队列分发 → GameHandler.handleMessage读取分数 → GameActivity在主线程显示结果。若以后加入排行榜，可以在此主线程入口用Intent启动排行榜Activity。退出页面后清除未处理消息，Handler使用弱引用避免旧Activity被消息长期持有。

MVC映射：飞机、子弹、射击策略与难度规则承担Model职责；XML和Canvas呈现View；Activity负责选择场景、接收输入及协调音频/页面。保留原SurfaceView内游戏逻辑结构，没有宣称其为完全解耦的MVC重构。

音频状态：MediaPlayer异步准备完成前不start；暂停后用start恢复，退出后release。SoundPool.load异步完成后才能可靠play，不把尚未加载的命中音效积压到以后补播。背景音乐和短音效分别使用两种API，参照Android官方说明：https://developer.android.com/reference/android/media/MediaPlayer 和 https://developer.android.com/reference/android/media/SoundPool 。

## 设备验证与证据

运行环境：Medium Phone API37模拟器，1080×2400。本次没有在API30真机实测。

本地 `evidence/lab3` 保存构建、测试和Logcat记录，以及菜单/游戏/结果截图。该目录由.gitignore排除，不自动推送；原始PDF页面图也只作本地阅读辅助。

设备检查使用真实MediaPlayer和SoundPool，确认资源解码、播放状态及成功streamId；这不是对扬声器听感的主观验收，实际音量还取决于设备设置。普通模式的Boss生成仍沿用原项目的计时和分数阈值，自动测试通过暂停后布置确定场景验证，不在正式玩法中添加测试入口。

首次测试因为150ms不足以覆盖Activity退出动画，过早检查onDestroy而失败；测试已改为等待实际销毁。页面截图发现顶部控件与状态栏重叠，已添加fitsSystemWindows，并加入系统栏安全边距检查。

最终结果：`assembleDebug`、`assembleDebugAndroidTest`、`lintDebug`全部通过；Lint为0错误、32警告（未建立baseline或关闭检查掩盖错误）。设备测试44项全部PASS，其中11项为实验二玩法回归，其余涵盖本次菜单、传参、音频、线程、系统栏和销毁检查。

截图 `menu.png`、`normal.png`、`hard.png`、`result.png` 已实际查看，菜单与顶部按钮未被系统栏遮挡，结果弹窗文字与操作完整。另通过模拟器实际点击菜单进入普通/困难模式、返回菜单，以及正常游玩触发结束提示；这些截图不是测试入口伪造的页面。原始APK位于 `app/build/outputs/apk/debug/app-debug.apk`。

## 演示顺序

1. 打开菜单，关闭音乐与音效，选择简单，检查静音及触摸玩法。
2. 游戏中开启声音，检查BGM和命中音效；切后台再返回，检查暂停与恢复。
3. 返回菜单，选择普通或困难，查看背景及难度差异。
4. 游戏结束后查看得分对话框，分别演示再来一局、返回菜单。
5. 普通/困难模式达到Boss条件后，验证Boss BGM替换普通BGM，击毁后恢复。

## Git状态

2026-12-01，用户明确授权提交并推送实验三。提交名称：`lab3: add difficulty navigation and lifecycle-safe game audio`。提交范围为本次代码、音频资源、测试源码和说明文档；本机配置、构建产物和原始验证日志不纳入提交。
