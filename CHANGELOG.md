# Changelog

## 0.19.8 · 应用自动检查更新与失败恢复修复

- 开启自动检查后，启动或回到前台约 3 秒开始检查。持续停留前台时每 5 分钟尝试调度，自动检查完整成功后 24 小时内不再重复请求。手动检查不受此间隔限制。
- 修复断网启动后只能等下次启动才检查更新的问题。检查失败会在前台继续重试，离开前台后停止定时调度。
- 自动检查开关和下载镜像设置变更可在当前前台会话生效，修复首次检查及系统时间回拨时的间隔判断。
- 修复安装包校验文件获取失败后仍被计入每日成功检查的问题，失败后保留重试机会，继续要求安装包通过完整性校验。
- 修复版本信息缓存损坏、为空或缺失时反复复用旧 ETag 的问题，自动清理无效缓存并重新获取，避免误报为最新版本。
- 自动检查失败保留错误状态但不主动弹窗，手动检查仍显示错误。增加版本检查请求的整体超时，补齐自动调度、失败重试及缓存恢复回归测试。

## 0.19.7 · 喜马拉雅听时余额同步与播放、备份稳定性修复

本次更新修复喜马拉雅听时余额显示，以及播放队列、离线播放、备份恢复和安装更新等问题。

- 修复喜马拉雅播放结算后，页面仍显示旧余额的问题。结算返回的余额会同步到账号页、「我的」和书城。
- 余额长时间未刷新或跨过北京时间零点后，重新进入余额页面会尝试查询。账号页支持手动刷新，并显示上次刷新时间。
- 修复长歌单队列保存与恢复、中途播放时后续曲目缺失等问题，减少播放进度更新时的数据写入。
- 改善离线播放的已下载音质查找和完整缓存识别。收藏临时在线播放曲目时保留手动歌词及时间偏移。
- 修复备份恢复中的本地多章节书匹配，补全听歌统计与偏好恢复，恢复后重新安排歌单同步。
- 导出备份时先生成临时文件并回读校验，提前提示超出恢复容量限制的数据。
- 改善喜马拉雅连载旧章节补查和章节排序，修复设置页返回后的滚动位置及部分操作过早提示成功的问题。
- 安装更新前重新核对安装包摘要，安装包被清理后允许重新下载。
- 改善番茄流服务的超时处理，并减少健康检查中的重复扫描。

喜马拉雅听时显示以服务端返回的余额为准。在线播放通常约每两分钟结算一次，暂停或切换章节也会触发结算。断网可能延迟刷新。本次模拟验证了客户端同步，未使用真实账号验证线上扣时。

## 0.19.6 · 乐馆临时播放队列不污染曲库与系统/VPN 代理兼容修复

- **修复乐馆播放自动把整张歌单写入曲库的问题**：
  - 乐馆（推荐歌单、排行榜、专辑、歌手详情及聚合搜索）点击播放单曲 / 播放全部，以及歌曲菜单「下一首播放」，均改为进程内临时队列传递播放，不再将未收藏的在线歌曲批量写入本地曲库（`music_tracks`）；若其中包含已在曲库中的歌曲，仍自动保留自定义歌名、歌手与封面。
  - 只有主动执行 ❤️ 喜欢、加入歌单、导入歌单、订阅更新、下载或本地导入时才会进入「音乐 → 曲库」。
  - 同步补齐临时在线播放曲目的歌词自动匹配、手动选词/导入 LRC/时间轴偏移、桌面歌词显示与听歌时长统计，并在播放中点击喜欢或加入歌单时无缝承接已加载歌词不闪烁。
- **修复开启系统/VPN HTTP 与 SOCKS 代理时音乐无法播放及音乐源无法更新的问题**：
  - 修复 `PluginHttp` 的 `SafeDns` 与 `SsrfNetworkInterceptor` 将 Android VPN「追加 HTTP 代理」（`127.0.0.1`）、本地 SOCKS 代理或 Wi-Fi 局域网代理（`192.168.x.x`）的代理服务器地址误判为私有/本地目标而拦截的问题，覆盖音乐插件播放取链、搜索、歌词下载与音乐源订阅更新全链路。
  - 同时保留完整的 SSRF 防护：对目标 URL 本身及 `301/302` 重定向指向 `127.0.0.1`、`localhost`、局域网或云元数据 `169.254.169.254` 的请求仍在发出代理连接前严格拦截。

## 0.19.5 · 「我的」与设置页真机细节精修与底栏防穿帮优化

- **「我的」页排版与听时展示精修**：
  - 将喜马拉雅听时中的「今日畅听」拆分为独立翠绿状态徽章，彻底消除大字体下 `本月剩余免费听时` 与时长文字碰撞、括号孤字换行的问题。
  - 精简账号卡副标题为完整 `UID`（移除被截断的设备号后缀），减轻右侧管理入口占位，并收紧卡片垂直节奏，让「离线与音源」全部三项首屏即可完整呈现于播放条上方。
- **底部悬浮栏与卡片质感全面打磨**：
  - 为底部悬浮迷你播放条与 5-Tab 胶囊栏增加平滑背景渐变遮罩并提升表面不透明度，根除双胶囊缝隙透字穿帮；将 Tab 激活态胶囊修正为同心圆角（`28dp`）并柔和化填充灰度。
  - 统一「我的」页与「设置」页采用无脏阴影纯平细边卡片（`0dp` 阴影 + `0.5dp` 光学边框）、柔和副标题层级、文字起点对齐（`63dp` 缩进）分隔线与右侧值防挤占宽度保护。
  - 设置页主题预览卡补充标题栏、内描边与缩略底栏轮廓，支持直接点击字号预览区调节应用字体，优化摘要中文排版。

## 0.19.4 · 「我的」与设置页架构重构、视觉美化与连载追更增强

- **「我的」Tab 页与「设置」页逻辑厘清及界面焕新**：
  - 「我的」页精简为纯粹的个人中心与资产管理中枢：顶部保留唯一设置入口（带新版本红点提示），新增喜马拉雅账号状态/听时卡与收听足迹三栏资产概览卡（书架藏书 / 音乐曲库 / 今日收听）；修复「有声书离线缓存」误显示书架总书数的问题，改为实时展示真实已缓存大小与集数/下载中状态。
  - 「设置」页由原先 27 项长列表重构为清晰的 2 级分组架构：首页提供 3 态主题直切预览与 4 组摘要卡片，下钻「个性化与字体」「听书播控与追更」「音乐与音效」「备份与恢复」「应用更新」独立子页；将原放在「我的」页的音效与桌面歌词收口到「设置 → 音乐与音效」，将分散三处的应用更新统一收口至「设置 → 应用更新」。
  - 全面升级视觉质感：采用微雾分组画布 + `20dp` 圆角细边卡片 + 语义色圆角方框图标徽标；9 个点缀氛围色重排为整齐的 3×3 网格；设置内选择器统一为 `TxFloatingSheet` 风格；底部 5-Tab 胶囊栏为激活态增加柔和胶囊底色，统一各顶层 Tab 顶栏高度，书城喜马拉雅子标签「我的」更名为「云端」消除重名混淆。
- **听书连载追更增强**：
  - 支持在「设置 → 听书播控与追更 → 连载书籍追更」自定义自动检查频率（`1 / 3 / 6 / 12 / 24 小时`，默认 6 小时，纳入备份还原）、查看上次检查时间，并支持一键「立即检查全部连载」。
  - 补齐切回前台（`MainActivity.onStart`）超过间隔自动触发追更检查，无需强杀冷启动应用。

## 0.19.3 · 应用内在线更新与完整性校验

- **应用内在线检查更新与下载安装**：
  - 接入 GitHub Releases 最新正式版检测（带本地 ETag 条件请求缓存、24 小时静默检查与「忽略此版本」），可在「设置 → 检查应用更新」或「我的」底部版本号一键手动触发。
  - 支持应用内流式下载安装包并实时显示进度与网速（支持取消下载、收起后台继续下载、复用已下载缓存，以及自动清理旧版缓存 APK）。
  - 下载完成后自动拉取 `SHA256SUMS.txt` 执行官方 SHA-256 完整性校验，通过后自动引导开启「安装未知应用」权限并拉起系统安装器覆盖升级；支持可选配置 `https://` 加速镜像前缀及一键浏览器兜底。

## 0.19.2 · 听书全链路加固、性能解耦与喜马拉雅温和自动补领

- **听书播放引擎与音频管线修复**：
  - 放开 `0.50x–3.00x / 0.05x` 精细倍速归一化与线性刻度对齐，修复倍速弹窗松手回弹与状态分裂。
  - 修复播放出错进入 `STATE_IDLE` 后重试/切章未调用 `prepare()` 导致卡死、缓冲态 `togglePlayPause()` 误判、并发 `playBook()` 竞态、主线程预热读库与查缓存卡顿、以及 `setSkipOffsets()`/`refreshPlaylistAfterRescan()` 线程与状态守卫。
  - 修复仅设跳过片头时提前截断 VBR/远程短估算章节结尾、缺章续播错套旧位置、定时淡出暂停瞬间满音量爆音、息屏摇一摇缺 WakeLock 与碰桌误触发、智能回退跨进程丢失与关闭态冷启动抢跑。
  - 调整听书音频处理链将响度增强后置于跳过静音，修复帧锁立体声压缩与模式平滑过渡；修复 `PinnedCacheEvictor` 遇锁分片停止淘汰与遗留缓存迁移竞态，实现增量脏 key 缓存同步。
- **书架、本地导入、离线下载与数据层优化**：
  - 解耦书架 `RemainingPlaybackIndex` 缓存消除进度更新全库重算，修复冷启动空态闪现、支持取消导入、补齐列表追更角标与搜索自动滚顶。
  - `IN (:ids)` 大书操作按 500 分片消除 SQLite 999 参数崩溃；修复 `multi://` 重扫误判失效、SAF 重授权权限泄漏、内嵌章节负时长与 `elst`/`chpl` 边界、撤销在线元信息丢字段及删书漏删备份封面。
  - 离线下载批量写入事务化、4KB 轻探离线正文头、优化国内/VPN 及非计费网络检测、修复喜马拉雅与番茄分组碰撞并新增分组折叠与全局批控；喜马拉雅追更支持跨页拉取与有限并发故障隔离。
- **书籍详情、播放器与导航体验打磨**：
  - 修复全屏播放器精细拖动退回跳变、文稿页步长/倍速剩余时长割裂、播放错误在文稿页不可见、迷你播放器首帧空白闪烁与右滑 600ms 卡顿、二级页底部导航栏遮挡、Android 13+ 多选态预测性返回穿透、未读更新角标入页秒清与弹窗无副作用「取消」按钮缺失。
  - 喜马拉雅评论失败保留草稿、删评二次确认、弹窗内联报错与防重入；修复单曲收藏回填反复重启与 500ms 高频重组。
- **喜马拉雅温和自动补领、跨 0 点不断播与番茄源关键修复**：
  - 新增应用级主账号温和自动补领调度器：开关开启/恢复即触发、单次随机间隔 `2.5–5.5 秒` 每轮限 3 次防突发、闲置余额充足零空查、无增长自动退避至跨天、瞬时查余额断网不误熔断，账号页实时展示自动补领状态。
  - 播放中北京时间 `00:00:08–00:00:28` 错峰预领 + 结算/起播遇 `insufficient_quota` 单飞同步抢救并自动续接计量，解决过 0 点断播问题。
  - 修复喜马拉雅切章云端进度被 0ms 覆写、`login_expired` 回写过期态（带 `cacheIdentity` 防误杀）、短信复用原 `deviceId` 原地恢复、极验弹窗清全进程 Cookie 及 34 项错误码中文映射。
  - 修复番茄非 faststart MP4 顺序读取/离线缓存泄露未解密 `moov` 字节、JSON `null` 变字面量 `"null"`、`FqPlayInfoResolver` 取消传染与失效竞态及书城 `BackHandler` 跨页劫持。

## 0.19.1 · VPN Fake-IP 音乐源网络兼容热修

- 修复开启 VPN（Clash / Mihomo / sing-box / Shadowrocket / Surge / Tailscale 等 TUN Fake-IP 模式）时，`PluginHttp` 的 SSRF 校验误拦截公网域名解析出的 Fake-IP（`198.18.0.0/15`、`10.0.0.0/8`、`172.16.0.0/12`、`100.64.0.0/10`、`fc00::/7`），导致内置音乐源订阅与插件网络请求失败的问题；对直接 IP 字面量访问、本地域名及回环／元数据／家用局域网目标继续保持严格拦截。
- 优化内置订阅拉取失败时的错误提示文案，明确区分订阅下载失败与单个插件失败。
- 修复 Android 8（API 26）设备集成测试中 MediaStore 导出分支断言兼容性。

## 0.19.0 · 听感播控升级、音乐插件与全链路加固

- **听书核心播控与听感升级**：新增跳过静音（切歌自动关闭）、暂停智能回退（含来电／导航瞬态焦点中断梯度回退 3–10 秒）、自定义快退／快进步长（10/15/30/45 秒，动态显示秒数）、蓝牙／线控按键映射（听书可设为快退／快进，听歌保持切歌）、播放器内书签与短笔记抽屉、跨章或大跨度跳转误触撤销（Undo Seek）、全书通用听感增强（原声／清晰人声／夜间柔声）及宽频原声／导航自动暂停切换开关。
- **音乐聆听质感与桌面歌词升级**：新增 Wi-Fi 与移动网络分档默认播放音质（支持音乐源设置、播放器音质弹窗与全局设置切换）；`MusicVolumeProcessor` 与 `BookLoudnessProcessor` 全面支持 16/24/32-bit 与 Float PCM 消除 Hi-Res 音量突变；睡眠定时按听书／音乐作用域彻底解耦，新增结束前 15 秒平滑淡出与摇一摇续时 10 分钟；桌面歌词新增点击穿透锁定、双语译文第二行、本次临时隐藏（不误关全局开关）、暂停 15 秒自动隐藏与低功耗去重刷新。
- **稳定性、性能与安全全面加固**：
  - 修复音乐最高音质直出与播放期同曲降级边界：禁止反向升档重试、超时／断网及时终止降级、1.5s 音质补全改走独立 `playbackHost` 并透传富化曲目、`packages.js` 移除硬编码 2s 超时并修复 `Set-Cookie` 日期逗号破坏。
  - 修复 Android 12–15 音乐后台下载 `ForegroundServiceStartNotAllowedException` 连环击穿队列、缩小下载文件锁粒度、支持 chunked 封面流式读取与非原子重命名回退、补齐 `getForegroundInfo()` 与 `VIBRATE` 权限。
  - 修复 `PlaybackService` 主线程 `SimpleCache` 初始化 ANR、边播边下线程中断防假死、暂停／息屏 5 秒空转落库耗电、`onDestroy()` 销毁竞态、喜马拉雅换章云端进度错写为 0、听书通知／小组件直达播放器以及小组件报错／播完状态失真。
  - 修复跨 Tab 详情串台（拆出独立 `music/catalog/detail` 二级路由）、`HorizontalPager` 弹窗与 `BackHandler` 冲突、60fps `smoothPosition` 重组风暴、`TxSheetWindow` 强行归零系统无障碍大字、封面取色按 WCAG 2.1 对比度校准、安全区双倍留白／遮挡与主线程扫盘。
  - 插件运行时与网络安全：新增 `PluginHttp` 私网／回环 SSRF 拦截（覆盖重定向）、按平台隔离有界 `CookieJar`、收紧响应／请求体上限、`update()` 跨平台防劫持校验、备用解析失败回退主源、`X-Api-Key` 仅同源附加及重定向 URL 复验。
  - 歌词、本地音乐与同步：修复 `[offset:]` 符号反转、±250ms 双语容差对齐、UTF-8／UTF-16／GBK 解码与三层缓存一致；删除本地音乐同步清理磁盘文件并允许本地封面进系统媒控；歌单同步 `remoteSeen` 改用滚动窗口并消除 $O(N^2)$ 查询。
  - M4B、备份、数据库与 R8：彻底移除外部 `ffprobe` ELF，改用纯 Kotlin 零拷贝 `FileChannel` 解析 Nero `chpl` 与 QuickTime `tref/chap` 内嵌章节，并修复 M4B 重扫唯一键碰撞与 `ChapterMatcher` 线性提速；Backup v6 改用流式读写、移出事务内封面编码并修复 `Long > 2^53` 精度与路径校验；数据库升至 **v19** 补齐 6 个高频查询索引；`KeystoreAccountStore` 区分瞬态异常避免误清账号；补齐 `jaudiotagger` 与 `QuickJS MemoryUsage` R8 规则。
- 修复关闭音量均衡时所有歌曲播放报 `ERROR_CODE_FAILED_RUNTIME_CHECK`：音频处理器忽略 Media3 启动／排空阶段的空缓冲区；播放回归改用服务同一音频处理链，覆盖 MP3、FLAC、AAC 和听书播放。
- 新增本地音乐多选导入、内容去重、内嵌资料读取与离线播放；完成下载可导出到系统音乐目录，旧系统通过文件选择器保存。
- 搜索默认聚合全部来源，保守合并同一录音，对比来源与最高音质；独立处理各源加载、失败、重试和分页。
- 在线歌单／榜单可订阅增量更新，联网时定期补充新歌；保留人工整理、排序和删除，完整分页失败不写入部分内容。
- 歌单支持独立 JSON 导入、导出与系统分享；音乐源显示近期搜索／解析／播放结果，定期检查版本并展示更新提醒。
- 增加音乐均衡器与自定义五段、按输出设备保存预设、持续过响音频衰减；桌面歌词支持授权、双语、拖动、关闭、前台及熄屏隐藏。
- 接入 Listen Time v0.1.3 的 MusicFree 兼容运行时，支持文件/链接导入、订阅更新、启用/停用、排序、用户参数和播放音质。
- 内置用户指定的 7 源常用订阅，首次使用音乐自动安装；显示进度与失败重试，尊重后续停用／移除选择。
- 移除原生 B 站搜索、视频／分享导入、分 P、账号和播放解析，不接入旧曲目播放兼容。
- 搜索显示歌曲最高音质；播放器可切换请求音质并查看实际格式，保留进度、播放／暂停、队列、随机和循环，失败后恢复原音质。
- 修复默认母带高于歌曲最高音质时解析失败：跳过明确不支持的档位，单档超时或失败后继续尝试可用／较低音质，保留全局默认偏好。
- 修复发现页被搜索取消后、歌手标签切换与详情返回后残留加载状态，以及初始化前搜索／收藏写入覆盖旧记录的问题。
- 修复下一首预加载后音质显示为空；按队列条目与请求地址保留解析结果，旧请求不会覆盖当前档位。
- 下载取消立即关闭网络请求；暂停与领取任务使用同一把锁，续传校验 ETag，音频版本变化时从头下载。
- 在线歌单空中间页不再被当作加载完成；歌单导入恢复新歌曲的歌词偏移，同时保留已有歌曲的个人设置。
- 音乐页面增加「发现／我的音乐」、封面网格、分类与排行榜、四类搜索、歌单／专辑／歌手详情；支持在线收藏、分享链接导入和搜索历史，保留来源／类型结果。
- 新增音乐独立缓存与下载队列，优先使用本地音频；支持下载音质、网络偏好、暂停／继续／重试、Range 续传和文件标签。HLS/DASH 仍仅支持播放，下载先保存在应用内部并支持主动导出。
- 播放初始解析尝试可用音质、临近曲末预取下一首，播放失败可跳过并防止无限循环；补充双语歌词、跨源选词与分页只读评论。
- 音乐源支持备用解析和批量管理；本地歌单支持自定义封面与顺序，改进小屏菜单和搜索框。
- 插件音源在解析后选择 Media3 格式，保留插件请求头并支持 HLS/DASH；脚本执行保留原生超时、中断和内存限制。
- 数据库升级至 v18，保留现有歌曲和队列；备份升级至 v6，包含音乐源脚本、订阅、参数、启用／顺序、备用解析、在线收藏、音乐音效偏好、歌单订阅历史和人工歌词，继续读取 v1/v2/v3/v4/v5；音频文件仍需单独迁移。音乐环境可随设置失败重试。
- 补充 AGPL 许可、上游来源记录、第三方组件署名和应用内许可全文。


## 0.18.10 · 产品遗留清理与发布加固

- 移除实验性的 YouTube 支持及 `NewPipeExtractor`/JitPack 依赖，音乐模块聚焦 B 站公开内容与本地歌单；保留既有数据库与备份格式兼容。
- 移除设置里的重复统计入口，统一听书偏好分组；下载与存储使用单一管理页，普通构建隐藏开发验证。
- 书籍详情按本书当前音色显示排队、下载、暂停与失败，支持继续／重试及直达本书下载管理；删除章节下载增加音频与正文范围确认；修复本地重扫弱匹配/歧义匹配弹窗不刷新的问题与书签菜单定位。
- 收听统计增加全部／听书／音乐筛选与统一趋势图，响应数据写入和跨日变化，读取失败可重试。
- 修复播放器与服务稳定性：`PlayerController` 断连自动恢复、`PlaybackService` 任务划除不再提前销毁进度与封面作用域、听书切书不被音乐持久化错误阻塞、睡眠定时防深度休眠漂移、桌面小组件封面限高防 Binder 溢出并补齐状态恢复。
- 加固下载与存储：修复 Android 12+ 后台前台服务退避卡死、通知暂停 ANR 风险、剩余空间不足级联失败、临时缓存清理并发竞争与旧缓存迁移保护；优化多章删除批量提交。
- 加固备份与网络安全：导出备份使用 `"wt"` 截断覆盖、导入校验来源类型/路径/数值范围并限制解析节点数；流媒体鉴权改走 `X-Api-Key` 请求头、启用 `network_security_config` 禁用明文 HTTP、加固 `fqnovel-stream` 下载地址校验与流响应错误处理。
- 音乐解析复用已解析地址减少拖动进度重复请求，网络异常同样回退备用 CDN；B 站账号解密移出主线程且仅在数据损坏时清除；补齐 `release.yml` 校验与版本目录统一。
- 清理旧下载适配器、执行器、废弃接口、无引用资源及多余内部验证文档。

## 0.18.9 · 下载、备份与长期使用优化

- 下载迁移到 Room 持久队列和 WorkManager，支持跨书排队、暂停/继续、失败重试、网络约束及进程中断后恢复；通知可暂停全部任务。
- 新增下载与存储管理，按书籍、音色和状态查看及删除，单独清理临时缓存；移除书籍和切换音色时可保留或删除旧下载，清理等待写入停止，剩余空间不足时明确提示。
- 下载可同时保存正文及对应音色的同步时间轴，支持结束进程后的离线读取，并分别显示音频、正文与时间轴状态。
- 备份增加操作进度、明确的部分成功结果、只重试设置、上次导出时间和日期文件名；可选包含私有书籍封面缩略图，兼容旧格式。
- 恢复后的相同封面可共用文件；删除书籍或重设封面时保留其他书仍在使用的图片。
- 音乐队列按结构变化复用解析结果，暂停后停止轮询并合并相同保存；听书剩余时长改用目录索引。
- 音乐列表使用不含歌词的摘要查询，新增排序、批量加入/移除、取消后续操作和歌单顺序调整；随机队列从全库抽样后限制为 500 首。
- 音色增加短试听及原播放恢复保护；通知权限拒绝后不反复请求，设置中保留通知管理入口。
- 系统媒体通知补充封面底色与 Android 标准着色标记，覆盖缓存命中和封面异步加载后的更新，保留媒体会话与播放操作；荣耀灵动胶囊是否采用该底色仍待真机确认。

## 0.18.8 · 个人使用验收修复

- 修复听书自然切章时把下一章误标为完成的问题；使用 Media3 事件中的离开章节，覆盖自动连播、手动跳章、章末暂停和最后一章结束。
- 歌曲菜单新增“从资料库移除”及确认，清理喜欢、歌单、全部重复队列项、自定义资料、歌词及该曲统计；保留其他歌曲的播放顺序、位置、循环/随机模式和播放/暂停意图。
- 资料库删除与队列保存按顺序执行，等待数据库实际完成后反馈结果；拦截过期恢复请求，并防止延迟收听统计写回已删除歌曲。
- 新导入且尚未播放的书籍从详情顶部展示，不再把默认第一章显示为“收听中”；已收听书籍仍定位当前章节。
- 修复多曲目链接解析后导入弹层高度变化导致保存按钮超出屏幕的问题，固定弹层高度并限制列表可用空间。
- 不自动改写旧版已保存的章节完成状态，以免覆盖人工标记。

## 0.18.5 · 音乐 P2 收尾

- B 站详情请求 HTTP 412 时，对 BV 链接额外读取一次公开分 P 清单，使用真实 CID、标题、时长和首帧封面继续预览；搜索入口保留对应结果的作者与封面，并提示完整信息缺失。其他 HTTP 错误、429、账号切换不触发该备用读取。
- 备用信息只补齐资料库缺失的来源字段，保留已有完整元信息及人工词图修正。
- 本地歌词选择器支持 `application/lrc` 和 `application/x-lrc`，可直接选择 LRC 文件。
- 歌词使用独立可视区域；横屏采用歌词/封面与控制区并排布局，小屏和大字号缩短控制区、取消队列文字换行，保留点行跳播、手动滚动和跟随。

## 0.18.4 · B 站音源请求修复

- B 站网页接口和媒体请求统一使用桌面浏览器标识，修复部分国内音频节点拒绝手机浏览器标识并返回 HTTP 403 的问题。
- 初始音频请求增加 `Range: bytes=0-`，避免国内节点拒绝无范围请求；拖动进度和定长读取仍由 Media3 生成准确的字节范围。
- 增加开头请求与拖动范围的回归验证。

## 0.18.3 · 音乐播放诊断

- 播放错误卡片及更多菜单可直接复制诊断，包含版本、视频身份、音频节点、候选数、请求轮次和 HTTP 状态；不导出账号凭据或临时签名地址。
- 修复音乐播放器在浅色应用主题下继承深色文字，导致深色背景上的标题、时间和图标难以辨认的问题。

## 0.18.2 · 音乐 P2（开发验证）

- 播放修复：保留 B 站同一音频流的备用地址，主地址 HTTP 403/404/410/5xx 时尝试备用地址，耗尽后重新解析一次并保留请求位置；错误提示和诊断记录显示具体 HTTP 状态码。
- 音乐页新增 B 站在线搜索、分页/重试和结果分 P 预览；支持其他应用分享视频链接，再选择播放、下一首或加入歌单。
- 新增歌词页、同步高亮/点行跳转/跟随、字号、歌词偏移、本地 LRC 导入；LRCLIB 歌词和 Deezer 封面候选支持人工修正及保守自动匹配。
- 修正采用来源/人工修订与请求代次保护，更新正在播放的元信息并保留音源、队列和位置；增加单曲自动查找开关和分别重置。
- Room 升级 14，v3 备份扩展词图选择、偏移与本地歌词，兼容旧备份。

## 0.18.1 · 音乐 P1（开发验证）

- 新增正式音乐资料库、链接预览与分 P 选择、喜欢/本地歌单、全屏音乐播放器和音乐迷你播放器。
- 音乐接入同一 Media3 服务的原生队列，支持循环/随机、队列编辑、恢复、通知与小组件；保留听书的进度、倍速与统计隔离。
- 备份升级 v3，增加基础音乐资料、喜欢、歌单和收听时长，继续兼容 v1/v2。

## 0.17.12

- 系统媒体通知与实况胶囊接入 Coil 封面加载器：复用内存/磁盘缓存、合并并发请求、对失败地址做短期负缓存并在无封面时合成书脊渐变兜底封面，消除切章与断网时的封面闪空。
- 升级全局导航与书架、在线找书页：底部导航扩展为「书架 · 在线找书 · 统计」三栏；统一全站 `46dp` 搜索胶囊并支持清空恢复推荐页，书架搜索流式随列表滚动，精简网格封面角标与暗角遮罩。
- 优化书籍详情与章节列表：头部背景随内容自适应并将融底渐变置于白字标签下方，固定单层吸顶筛选工具栏，新增按书籍类型切换的快捷操作栏，暂停时停止章节均衡器律动并适配四位章号。
- 打磨全屏播放器、声文同步与统计设置页：统一倍速、定时、自定义时长、片头片尾与选集浮层的暗色主题，采用内嵌暗色提示胶囊替代系统 Toast；正文页新增逐句聚光、左侧强调线及双行进度与快进退控制；统计页改用紧凑时长与三级窄屏/极大字号自适应排布，清空缓存固定二次确认。

## 0.17.11

- 灵动胶囊的底色、播放按钮和进度环随书籍封面平滑变色；修复取色缓存命中后可能停留在默认颜色的问题，并改善文字和图标对比度。
- 优化书架布局：精简顶部操作，将网格/列表切换移至筛选旁；筛选采用轻量标签，续听卡片使用封面色渐变和更清晰的信息层级。
- 调整书籍标题、封面按钮、进度线和卡片间距，统一底部导航配色，兼顾浅色与深色主题。

## 0.17.10

- 恢复睡眠定时的快捷操作：未开启时单击直接开始 10 分钟，再次单击按原有逻辑切换 30 分钟、本章结束、关闭；长按打开时长选择面板。
- 简化定时面板：统一时长按钮，移除重复的常用标记、装饰图标和教学文案，改用实色背景；运行状态仅显示剩余时间及延长、关闭操作，小屏和大字号下自动调整列数。

## 0.17.9

- 统一裁剪窗口、章节进度、正文时间轴与书签的坐标；迁移旧进度，按音色校验时长回填，切换音色清除旧录音时长。
- 正文、在线搜索和分页按请求身份隔离，取消旧请求，增加正文与发现页失败重试；修正倍速本书/全局范围。
- 备份采用一致数据库快照，恢复前预览并暂停、排空进度写入和清除旧队列，合并本地书签及听书统计；兼容 v1，新增格式 v2 和有界读取。
- 收听时间在播放、暂停、缓冲、切书和销毁时结算，按书籍/当地日期原子累加，修正夏令时跨日与最近七天统计。
- 主动下载持久保护并移入应用文件目录，不受 1 GiB 临时 LRU 淘汰；保留旧版已缓存章节，显式清理解除保护。
- 追更仅成功后保存检查时间，失败短暂退避；TTS 从小说记录刷新上游提供的完结状态，拒绝旧录音的更新结果。
- SAF 查询移到 IO，音频文件丢失不再直接判定整书目录权限失效。
- 小屏与大字号播放器允许滚动，倍速/定时单击打开选择面板并支持返回关闭；保存书架布局和正文字号，统一倍速剩余时间，主题取色跟随应用设置，追更徽标改为“新增”。
- Python 音频服务保护正在准备/传输的文件，限制准备并发及预热队列，回收闲置锁，修正空 Range；新增 JVM、Room/Media3 设备测试及服务端回归检查。

## 0.17.8

- 缓存状态按磁盘中的完整录音校正，覆盖清空缓存、自动淘汰和应用重启；旧音色的下载结果不会标记新音色已缓存，清理失败会显示错误。
- 在线书章节时长未补齐时保留整书总时长，全部补齐后使用章节实际总和；检查更新时可修复旧版保存的部分总时长。
- 下载队列切换等待旧任务清理完成，仅当前任务能够结束服务；取消操作联动底层下载，并保留同时进行的单章下载。
- 增加缓存一致性、下载取消与连续切换、在线时长和音色切换的回归测试。
- GitHub 构建显式安装所需 SDK 包，修复默认安装已下架 `tools` 包导致的构建失败。

## 0.17.7

- **紧急修复播放倍速点击闪退问题**：
  - **补充 1.75x 全局倍速常量**：在 `PlaybackSpeeds.ALL` 核心支持列表中补齐 `1.75f`，使快速步进与悬浮面板中的 `1.75x` 拥有底层完整支持。
  - **增强倍速容错兜底机制**：重构 `PlayerController.setSpeed`，移除抛出致命异常的硬性 `require` 断言，改为自动贴合最近有效倍速与安全兜底，彻底杜绝倍速切换引发的 App 闪退崩溃。

## 0.17.6

- **播放器免滑动自适应单屏与轻量悬浮气泡重构**：
  - **彻底解决播放页底部需上手滑才能看到文字的问题**：将播放页重构为自适应单屏设计（去除 `verticalScroll`），封面区域根据设备屏幕高度弹性自适应拉伸与微缩（`weight(1f)`）；底部进度条、播放控制与最底栏 5 个功能图标及其中文说明（选集、书签、倍速、定时、跳过）100% 稳稳悬停于屏幕底部安全区之上，免去任何手动上滑。
  - **结合「单击直达」与「轻量悬浮气泡」彻底告别沉重抽屉**：
    - **定时关闭**：单击底栏「定时」直接一键开启高频「10 分钟」定时（再次单击在 30 分钟 / 本章结束 / 关闭 循环切换），并实时提示 Toast 与倒计时文案，睡前闭眼即可盲操；长按呼出悬浮毛玻璃轻气泡，直选完整时长或自定义。
    - **播放倍速**：单击底栏「倍速」一键在常用倍速（1.0x → 1.25x → 1.5x → 1.75x → 2.0x → 1.0x）间秒速轮换；长按呼出悬浮轻气泡，按需微调或设为全局默认。
    - 悬浮轻气泡停靠于底栏上方，背景不遮黑，点选即收，轻盈迅捷。

## 0.17.5

- **重构定时关闭与倍速调节面板设计（精雕细琢 UI 与排版）**：
  - **优雅竖向列表重塑「定时关闭」抽屉**：告别挤压折行的多列 FlowRow，全面采用与顶级音频产品一致的通栏竖向列表设计（每行拥有充足大触控区域与平滑交互反馈）。
  - **高频「10 分钟」专属常用标识精致化**：将用户常用的「10 分钟」置于首选位置，内嵌精致的 `[⭐ 常用]` 优雅徽标胶囊，文字与徽标永不换行、永不重叠挤压。
  - **定时运行中状态卡片全面升级**：顶部醒目展示圆形沙漏图标、运行倒计时大字看板，并提供清晰对称的「延长 15 分钟」与「关闭定时」操作。
  - **播放倍速升级为规整 4x2 对称宫格**：消除动态流式换行导致的按钮参差不齐，两行各 4 颗等宽胶囊芯片，对齐更加赏心悦目。

## 0.17.4

- **播放器面板交互现代化与全场景细节深度打磨**：
  - **全新倍速与定时关闭底部抽屉（ModalBottomSheet）**：彻底替换原有局促的下拉浮动菜单，提供大触控药丸胶囊；**定时关闭特别加入高频实用的「10 分钟」专属常用选项**，配合倒计时动态进度展示、一键延长 15 分钟及本章播完停止。
  - **章节播放动态音频律动（Equalizer Wave）**：当前播放章节在选集抽屉与列表中的静态三角图标升级为 3 柱跳动音频声波动画，实时反馈收听律动。
  - **书架封面微浮动播放按钮优化**：采用墨绿色微透毛玻璃（Frosted Glass）质感并搭配极细微光白边，在不遮挡封面精美画面的同时呈现精致温润感。
  - **书籍详情页沉浸式背景无感溶出**：重构顶部艺术背景的三次平滑衰减渐变，消除明暗交界硬线；进度条升级为全圆角药丸胶囊并优化呼吸间距。
  - **听书统计 7 天柱状图动效升级**：柱体加入丝滑的向上生长动画与全圆角胶囊渐变渲染。
  - **在线书籍全量开启实体精装书光影**：发现页与搜索结果书籍全面同步实体书脊高光与压痕质感。

## 0.17.3

- **界面视觉美化与书架交互体验升级**：
  - **精装实体书拟真光影**：为全应用的书籍封面增加了精装实体书质感覆层，包括左侧书脊高光脊线、装订压槽暗部折痕、右侧切口漫反射微光与底部微暗角；重构布纹肌理占位封面，搭配双层立体压印与沉降式衬线大写字模。
  - **书架宫格 / 列表视图切换**：书架顶部栏新增视图模式切换按钮，支持一键在宫格与横向卡片列表间切换并记忆偏好；列表卡片清晰呈现双行书名、作者与分类标签、听书剩余时长及主题色进度条。
  - **播放页质感与跟读动效**：大播放器与 MiniBar 封面统一支持精装书物理边框；播放控制快捷按钮增加微光高亮反馈；正文声文同步跟读高亮升级为圆角微光胶囊，阅读更温润护眼。
  - **书籍详情页信息整合**：元数据（章节数、时长、字数、连载状态等）升级为现代化流式药丸徽标（Pill Badges），长篇简介收纳为支持展开/折叠的独立卡片。

## 0.17.2

- **修复桌面组件在 App 进程已被杀时点了没反应**。上一版的组件按钮只在 App 还活着时有效。
  - 点击广播确实到了，但代码在发出命令后立刻释放了 MediaController。冷启动时这个 controller
    是播放服务唯一的客户端（只被 bind、没有人 start），而 `play()` 触发的是
    `onPlaybackResumption`——要先读数据库把上次那本书恢复回来。等它读完，服务早已因为解绑被
    销毁，所以那一下等于没点。media3 只有在播放真正开始后才会把自己变成前台服务撑住。
  - 现在连接会在广播结束后继续保留一小段时间，跨过“请求播放 → 前台通知建立”这段窗口；
    连点两下也不用重连。
  - 冷启动时点上一章/下一章以前是彻底空操作（队列还是空的）：现在先恢复上次的书，等目录到位
    再执行跳章，然后按真实状态重绘组件。
  - 顺带：开机或添加组件时的刷新不再去连接会话，只用缓存快照重绘——以前它会白白拉起整个播放服务。
  - 一个改不了的边界：把 App 从任务列表划掉等于强制停止的 ROM（小米/华为一类），强停后系统不再
    投递任何广播，只有先打开一次 App 才能恢复。

## 0.17.1

- 正文从底部抽屉改成**播放页的第二页**，就像听歌看歌词那样：左右滑动在封面页与正文页
  之间切换，顶部两个小点标示当前页，右上角图标也能一键往返。
  - 正文页保留上一章/播放/下一章与时间，看字时不用为了暂停切回去。
  - 当前句以外的文字减淡，并把在读的那行停在屏幕上三分之一处（不是顶部）；
    手动滚动即交回控制权，右上角定位图标重新跟随。
  - 书籍详情里仍是抽屉（那里没有播放位置），点句子从那一刻开始播放；
    抽屉标题行与 A-/A+ 之前会重叠，现已分开。

## 0.17.0

- **声文同步（像歌词那样）**。上一版的“看正文”只是一堆不动的字，现在它会跟着声音走。
  - 上游本来就有句级时间轴（`/reading/reader/audio/timepoint/`），不需自己做强制对齐；
    服务端新增 `/audio/timeline` 把时间点与段落文本拼好，客户端只管渲染和高亮。
  - AI 朗读（TTS）的时间轴对得上小说正文，字符级严丝合缝：一章 172 句全部命中，
    末句结束时间等于章节时长。当前句高亮、列表自动跟随（手动滚动即取消跟随）、
    **点句子直接跳到那一刻**，书籍详情里点句子则从那一刻开始播放。
  - 高亮在两次轮询之间插值（播放位置 500ms 一报），否则每一句交界处都能看出滞后。
  - 真人有声不开句级高亮，这是数据决定的：它的时间点对的是旧一版 ASR 文稿
    （实测 15/15 章 `timepoint_item_version` 与 `item_version` 不一致，13/15 章段落数也不同，
    字符总长差约 4%），而上游没有按版本取文稿的接口。高亮错的句子比不高亮更差，
    所以服务端直接返回 `synced=false`，客户端退回普通阅读。
  - 顺带修掉上一版的一个弱点：真人有声现在用自己的文稿（同一个 itemId），不再按章号
    去猜小说的哪一章，“找不到对应正文”这个边界消失，连片头报幕都在文里。

### 服务端

- 新接口 `/audio/timeline/{bookId}/{itemId}`（段落 + 句级时间点 + `synced` 标志）与
  `/audio/timepoint/{bookId}/{itemId}`（原始上游响应）。
- `/chapter` 新增 `?raw=true` 可取带段落索引的原始 HTML；默认响应不变。
- fq 站点开启 JSON gzip：一章时间轴 64KB → 11KB。

## 0.16.0

- **AI 朗读（TTS）全库听书**。以前只有存在真人演播版的书能导入，搜到没有真人版的书就是死路。
  - 服务端一直返回着 `tts_tones`（多角色对话、成熟大叔音…），只是没人读。现在选版本页分两组：
    真人演播版本与 AI 朗读音色，上游推荐的音色带星标。
  - 堵点不在接口而在容器：TTS 流是 Opus in MP4，MP4 无法携带 Opus，旧的 `-c copy → .m4a`
    必然失败（`Could not find tag for codec opus`）。流服务现在先 ffprobe 判编码，Opus 走
    `-f ogg`（仍然 `-c copy`，不重编码，12 分钟的章节约 3 秒完成），AAC 保持 `.m4a`。
  - 同一本书可以换音色：TTS 的章节 item id 来自小说目录，与音色无关，所以进度、书签、
    章节标题全部保留，只有已缓存的录音需重新下载。缓存键因此加上了音色，而真人版（tone 0）
    保留旧键形状，已下载的章节不会被作废。
- **追更**。导入后目录一直是静态的，连载书更新了看不到。
  - 书籍详情菜单新增“检查更新”，并在打开应用时每 6 小时自动扫一次未完结的在线书（可在设置关闭），
    有新章发通知。
  - 只追加新的 item id，现有章节行一律不动，所以章节 id、进度、书签、自定义标题都不会被冲掉。
  - 新章带“n 章未读”徽标，打开章节列表即消。已完结的书不再参与自动检查。
- **时长与目录信息不再靠听完才知道**。以前在线书导入后总时长为空，统计页和“继续收听”卡都无数
  可用；现在导入时就写入全书总时长、章节数、评分、收听人数与完结状态（新接口 `/audio/meta`），
  缓存单章时也顺手回填章节时长（`/audio/duration`，不需下载音频）。
- **预热下一章**。流服务是整章下完 + ffmpeg 才吐第一个字节，冷章节开头要干等。现在播放当前章时
  对后两章发 `/audio/warm`，把那份开销挪到上一章的播放时间里；批量缓存也先预热再下载。
- **边听边看正文**。`/chapter` 接口一直存在但从未使用。播放器右上角新增正文入口，书籍详情
  菜单也能打开当前章，字号可调。真人有声的 item id 与小说不同，所以按章号对齐（复用 0.13.1
  的匹配算法），对齐不上时宁可提示缺失也不上错章。
- **搜索与发现**。以前只有第一页结果和一个固定热门列表。
  - 搜索支持翻页（带 `searchId`，去重后全重复的一页即视为到底）、保留搜索历史。
  - 发现页改为 8 个分区横向列表（热门有声剧/玄幻仙侠/都市/悬疑/历史/科幻/言情/评书），
    每个分区“更多”直接转成搜索。
  - 搜索结果直接标注“真人有声 / AI 朗读”、评分、收听人数和连载状态，不必点进去才发现
    没有真人版。

### 服务端（fqnovel + fqnovel-stream）

- 新接口：`/audio/voices/{bookId}`、`/audio/meta/{audioBookId}`、
  `/audio/duration/{audioBookId}/{itemId}`、`/discover/sections`、`/audio/warm/...`、`/healthz`。
- 搜索结果新增 `hasRealAudio` / `audioBookIds` / `ttsEnabled` / `score` / `listenCount` /
  `finished` / `audioCoverUrl`。
- 流服务缓存从“无上限不淘汰”改为 20 GiB LRU（按最后访问时间），并在 `/healthz`
  暴露缓存大小、命中率与预热中的章节数。
- 可选令牌校验（`FQ_API_TOKEN` / `STREAM_API_TOKEN`，默认关闭）。它不是为了保密，
  而是因为 `/audio/play` 每次调用都消耗上游风控额度，被外部扫到会把设备注册刷废。
  客户端用 `-PfqApiToken=...` 构建时带上。

## 0.15.1

- New launcher icon. The old one was a blue-violet box with a sound wave — a default-template
  look that shared nothing with the app's forest-and-paper palette.
  - The mark is the 匣 as an object: a paper-white box holding three level bars, on a forest
    gradient. One filled shape and two colours, which is what every audiobook icon that stays
    readable on a 48px home screen comes down to; the previous mark was thin line art with three
    competing elements and turned to mush at that size.
  - The bars are holes in the box (evenOdd), not a painted layer, so they carry the background
    gradient and cannot drift out of register at any scale.
  - Geometry sits inside the 66dp safe circle, so no launcher mask — squircle, circle or square —
    can crop it.
  - A real monochrome layer for Android 13+ themed icons. The old adaptive icon pointed its
    monochrome slot at the full-colour foreground, so themed mode rendered a solid blob with the
    pattern gone.

## 0.15.0

- Streaming playback feedback, rebuilt. The player only knew whether it was playing, so a first
  load or a mid-stream stall showed nothing at all and a 500 ms progress poll stepped the bar
  visibly behind the audio — a slow chapter looked like a frozen screen.
  - Two new states: 正在载入 appears the instant a chapter is requested, so the tap is never
    silent, and 缓冲中 only appears after a stall lasts longer than 350 ms, so short network
    hiccups no longer flash a spinner. Pausing during a stall drops the indicator; the buffer
    refilling in the background is not the listener's problem.
  - The scrub bar is drawn rather than a disabled Slider: it now carries the buffered head as a
    second track, and while stalled a highlight travels over the part that is not playable yet.
    Before the duration is known the bar is indeterminate and the timestamps read `--:--`
    instead of a confident 0:00.
  - The playhead is interpolated between polls, so the bar and the mini-player ring move
    continuously; seeks and chapter changes snap instead of sliding across the track.
  - The 76dp transport button gains a loading ring, its glyph cross-fades between play and pause
    and dips on press. The cover keeps breathing while loading, chapter titles cross-fade, the
    mini player's ring spins while loading with 缓冲中 on its second line, and the chapter picker
    spins on the row it is loading.
- Buffering policy for speech streaming: 60s–180s buffer, 1.2s to start a chapter, 2.5s after a
  rebuffer, and a 60s back buffer so a 30-second rewind replays from memory instead of
  refetching. Audio-only playlists make the extra memory cheap, and it is what carries a chapter
  through a tunnel.

## 0.14.0

- Home-screen playback widget, rebuilt:
  - Cover and panel are one object: the cover is a tile beside the panel at its full height, rounded
    on the outer edge and square where the two meet, with the panel running 2dp underneath so no
    hairline can open at the seam.
  - The panel takes its colour from the cover — the artwork's average, chroma pulled halfway to grey
    and luminance forced to one dark level, poured into an alpha gradient with a hairline rim. White
    text stays readable whether the cover is a woodcut or a pastel photograph. Android 12+; below
    that a neutral gradient of the same shape.
  - The strip carries 书名 · 章节 with elapsed/total on the same baseline, three centred controls at
    fixed sizes, and the progress hairline along the bottom. The tall size adds the chapter line with
    its 第 x/y 章 count.
  - Both sizes fill the cell they are given. `OPTION_APPWIDGET_MIN_HEIGHT` is the bottom of the resize
    range, not the box on screen — reading it left the widget short of its cell and the cover cropped
    or letterboxed; portrait now reads `MAX_HEIGHT`, and the cover bitmap is rendered for that box.
  - Covers load through Coil, so online books (https artwork) get their real cover instead of the
    generated placeholder, and the placeholder itself matches the in-app fallback.

- Visual pass over the shelf and shared surfaces:
  - Softer corner ladder (cards 16dp, sheets/buttons 20–28dp, artwork 8–18dp) replaces the
    near-rectangular print look, and cards lost their hairline outline in favour of a soft
    shadow — at the new radii the outline made every card read as a form field.
  - Shelf tiles are larger (adaptive 108dp instead of 88dp) and carry a play button in the
    bottom-right corner: one tap resumes that book, the rest of the tile still opens the book
    page. The progress line moved beside it so the two never overlap.
  - New 继续收听 hero card at the top of the shelf — last book, percent listened, time left and a
    big resume button. It scrolls away with the grid, as does the filter/sort row.
  - Mini player is a floating capsule instead of a full-width bar, with chapter progress drawn
    as a ring around the play button rather than a hairline across the top.
  - The online page shows shimmering placeholder tiles while the hot list is still loading.

## 0.13.1

- Chapter-title alignment for online metadata sync no longer assumes both sides start at the same
  place. A 片头 file, a missing 序章 or a folder that begins at chapter 30 used to shift every
  title by a fixed amount.
  - Default is now number matching: the chapter number is parsed from both the local filename
    /title and the online title (Arabic, full-width and Chinese numerals, `第412章`, `EP412`,
    `001_第412章`), then paired by number. Gaps, extra intro files, mid-book folders and 上/下
    splits all fall out of this for free; chapters whose number cannot be read keep their titles.
  - Manual 漂移 mode is the fallback, seeded with the drift the number matches imply and adjusted
    in ±1 / ±10 steps.
  - Both modes show 已匹配 x / y 章 plus a live preview of the first rows before anything is
    written, and 只同步书籍信息 remains one tap away.

## 0.13.0

- Chapter picker in the player (选集 x/N in the tool row): a bottom sheet that switches chapter
  without leaving playback and without rebuilding the queue, so the play/pause state survives
  the tap. Previously the only way to change chapter mid-listen was to back out to the book page.
  - Header stays put while the list scrolls: total / filtered counts, cached counter for online
    books, search by title or chapter number, ascending↔descending, 未听完 / 已缓存 filters,
    and one-tap 定位到在听.
  - Every chapter is its own lazy item with sticky 第 x–y 章 headers, so a 1000-chapter book only
    composes what is on screen and jumping to the current chapter no longer relies on an
    estimated row height.
  - Long-press starts multi-select: batch cache (one foreground job and one notification for the
    whole selection), clear cache, mark listened / clear listened.
  - Chapter rows moved to a shared component and gained a real third state — started-but-
    unfinished chapters no longer look identical to never-played ones — plus a progress bar on
    the chapter that is actually loaded in the player.
- Book-detail chapter list rebuilt on the same components as the picker:
  - The tab row and the chapter toolbar are pinned (sticky), so search, order, filter, 定位在听
    and the 选集 block strip stay reachable 300 rows down instead of scrolling out of view.
  - One lazy item per chapter with sticky 第 x–y 章 headers replaces the 100-rows-per-card
    layout that composed a whole block at once, and the jump-to-current-chapter scroll now
    addresses an exact index instead of multiplying an assumed 64dp row height.
  - Long-press starts multi-select here too, with the same batch actions plus 编辑章节标题 when a
    single chapter is selected; back exits the selection instead of leaving the screen. The old
    per-row long-press menu is gone, so both lists now behave the same way.

- Online metadata sync for imported local audiobooks (书籍详情 › 同步在线信息): search the
  fqnovel catalogue, pick the matching entry, and its blurb, author, category, word count,
  cover and chapter titles are written onto the local book. Nothing is applied until a
  candidate is confirmed, and audio files are never touched.
  - Chapter titles land in `customTitle`, so the scanned filenames survive underneath.
    A chapter-count mismatch asks whether to align the leading chapters or sync book fields
    only, instead of silently misaligning a shorter or longer online table of contents.
  - 清除在线信息 restores the pre-sync author, cover and chapter titles from a snapshot kept
    in Room v10 (`books.metaSyncSourceId` / `metaSyncedAt` / `metaSyncBackup`). A cover the
    user picked after syncing is kept rather than rolled back. Backups do not carry the
    snapshot, so a restored book keeps the synced values as plain metadata.

## 0.12.0

- Chapter-level cache control in the chapter list: every online-book row gets a
  download icon — tap to cache that chapter, spinner while it downloads, tap a
  cached chapter to evict it. The long-press menu gains 缓存本章 / 清除本章缓存.
  Cache state is persisted in the database (v9) so the list reflects reality.
- Whole-book / next-20 prefetch stays in the book-detail menu, now marking
  chapters as cached as each one lands; playing a book also backfills the
  flags from whatever already sits in the on-disk cache.
- Fix: mini player capsule lost its cover when the book used a local cover
  file — artwork file: URIs are now restored to plain filesystem paths before
  they reach the UI state.

## 0.11.0

- Offline cache for online (fqnovel) audiobooks. Playback now streams through a
  shared ExoPlayer SimpleCache keyed per (audiobook, chapter), so a chapter that
  has played once keeps playing without network; local SAF files bypass the
  cache entirely. LRU eviction caps the cache at 1 GB.
- Prefetch whole books or the next 20 chapters from the book-detail menu. A
  foreground service downloads chapters into the same cache with an ongoing
  progress notification, a cancel action, and per-book status in the menu.
- Settings › 离线缓存 shows current cache usage and a one-tap 清空缓存; the
  book-detail menu also offers 清除本书缓存 for a single title.

## 0.10.0

- M4B embedded-chapter parsing: single-file audiobooks expand into real chapters
  during import and rescan. Chapter titles come from the file's own markers;
  playback uses Media3 clipping composed with per-book intro/outro skipping.
  Parsing runs through a pinned, checksum-verified static ffprobe binary
  (downloaded once, cached) and degrades silently to whole-file chapters when a
  file has no markers or the binary is unavailable.
- Listening statistics (设置 › 听书统计): real listening time is recorded on the
  playback ticker and split across local calendar days — total / last-7-days /
  today, a weekly bar chart, finished-book count, and a top-books ranking that
  links back to each book. Deleting a book also removes its stats.
- The full player now shows time remaining at the current speed: chapter
  remaining by default, tap to switch to whole-book remaining.
- Precision scrubbing: while dragging the seek bar, pull down to drop into
  quarter-sensitivity fine mode (re-anchored so the thumb doesn't jump), with
  a hint label and haptic feedback on mode change.
- Room v8 adds chapter clip windows and the listen_sessions table; backups carry
  clip windows so restored m4b books keep their chapter split.

## 0.9.7

- Fix a 0.9.6 regression: the chapter list again opens at the chapter in
  progress instead of the very bottom (the single-card list defeated the
  initial scroll). Chapters now render as lazy 100-per-card groups.
- Long books gain a 选集 strip under the tabs (1–100, 101–200, …) that
  jumps straight to a chapter block instead of scrolling hundreds of rows;
  it appears only when there is more than one group.

## 0.9.6

- Shelf top bar now lifts to a raised surface while the grid scrolls
  (pinned scroll behaviour), and grid tiles get more breathing room with
  realistic cover shadows no longer clipped by tight cells.
- Chapter and bookmark lists on the book-detail page sit inside a single
  card with consistent inset dividers; the chapter in progress is
  highlighted across the whole row, not just its number tile.
- Shared BookGridTile component keeps shelf and online hot-book grids
  identical in height and rhythm; all empty states (shelf, online search,
  bookmarks) now use one EmptyState look.
- Full player readability: a soft gradient darkens behind the controls on
  bright covers, timestamps gain a subtle text shadow, and the cover
  progress bar track keeps contrast on dark artwork.
- Scrubbing the seek bar shows a floating time bubble tracking the thumb,
  with haptic ticks on drag start/finish; skip buttons shrink and
  ±30s buttons grow so the control hierarchy reads at a glance.
- Active sleep timer swaps its icon to TimerOff and a brighter halo;
  the mini player bar gains a next-chapter button.
- Navigating shelf → book detail slides laterally (push/pop) instead of
  the generic cross-fade, matching the navigation hierarchy.
- Home-screen widget: fallback artwork now renders the same palette-wash +
  book-initial style as the in-app fallback cover, and widget card corners
  match the app's 12dp card radius.

## 0.9.5

- The full player's skip intro/outro button now opens the same settings
  dialog as the book-detail menu instead of sitting disabled; the dialog
  itself is a shared component so both surfaces stay in sync.
- Drop the duplicate book count from the shelf grid header (the app bar
  already shows it) and add a small play badge on the tile currently loaded
  in the player.
- The player now rises from and sinks back into the mini player bar with a
  vertical slide; the mini bar itself slides in/out, gets a filled round
  play toggle echoing the full player's button, and a hairline top divider.
- The 继续播放 button tells you where it will resume (chapter · position),
  and the chapter list opens scrolled to the chapter in progress.
- Cover breathing eases back to rest on pause instead of snapping; active
  player tool buttons get a soft halo that reads on the blurred backdrop.
- Book-detail header grows with long titles (340dp is now a floor, not a
  ceiling); SectionCards gain a hairline outline in light mode; the online
  welcome grid reflows adaptively like the shelf instead of fixed 3-up rows.
- Move all remaining hard-coded UI strings (online catalogue, badges,
  skip-offset toasts) into string resources.

## 0.9.4

- Keep the online book metadata that was fetched but dropped at import:
  blurb, category, and word count now persist on the shelf copy (DB v7),
  ride along in backups, and show up in the app — an expandable 简介
  section, category chip, and word count on the book detail page, plus
  category/word-count metadata on online search cards and the edition
  picker.

## 0.9.3

- Give shelf and detail covers a paperback finish: spine crease with a catch
  light, page edges at the fore-edge, cut-page hairlines at the head, a
  debossed hairline frame, and a warm contact shadow — all theme-aware so the
  effect stays subtle in dark mode.

## 0.8.0

- Rebuild the interface on a real corner ladder (6/10/14/20/28) so badges,
  buttons, cards, and panels finally read as a hierarchy instead of sharing one
  8dp radius, and replace five hand-rolled card containers with a single one.
- Render book artwork at its authored 3:4 instead of cropping it square, which
  had been cutting the tops off covers.
- Add opt-in Material You wallpaper colour (Android 12+, falls back to the
  forest palette), switchable under Settings › 外观.
- Rework the shelf into a 3-up portrait grid with progress on the artwork, and
  make the idle tab visible again instead of matching its own track.
- Rework online search: portrait result cards with aligned rows, a single
  actionable magnifier, and an empty state that leads with a hero and a
  popular-search tile grid rather than half a screen of white space.
- Float the mini player on a rounded, shadowed surface.

## 0.5.0

- Redesign the shelf, book detail, full player, mini player, and settings around
  a quieter local-audiobook interface with clearer visual hierarchy.
- Introduce a neutral light/dark theme with forest controls, restrained copper
  accents, compact shapes, and consistent typography.
- Make search permanently available, surface active filters and sorting, and
  improve book, progress, chapter, and bookmark scanning at a glance.
- Refine playback controls for one-handed use and organize book chapters,
  bookmarks, settings, and feedback into clearer interaction patterns.

## 0.4.5

- Fix live position mapping when a book's intro/outro skip values change: the
  player now converts the current position through source-file coordinates
  instead of reusing the old clip-relative position, so adjusting skip settings
  no longer jumps or rewinds the chapter unexpectedly.
- Keep at least one playable second when a grown outro would otherwise land the
  listener on the clip end and instantly finish the chapter.
- Show an active skip summary in the full player so configured intro/outro
  skipping is visible while listening.
- Lock the skip pipeline in with real-player coverage: MediaItem clipping
  configuration, the controller-to-session bundle round-trip, and audible
  start/end boundaries played through ExoPlayer against a generated audio file.

## 0.4.4

- Rework the playback widget around a larger cover and clearer information,
  progress, and transport-control hierarchy for two-row launcher placements.
- Add an adaptive compact layout for one-row placements and switch layouts as
  the widget is resized.
- Align light and dark widget palettes with the app and replace the busy cover
  placeholder with a restrained book mark.

## 0.4.3

- Redesign the home-screen widget with real book artwork, stronger visual
  hierarchy, custom media controls, and refined light and dark palettes.
- Decode widget artwork off the main thread with bounded memory and bitmap
  caching, preserving playback responsiveness for large cover images.

## 0.4.2

- Add a resizable home-screen playback widget with current book, chapter,
  chapter progress, and previous/play-pause/next controls.
- Keep the widget synchronized with Media3 playback and cache the latest state
  so it remains useful when the app UI is closed.
- Resume the most recent book directly from the widget when no active queue is
  loaded.

## 0.4.1

- Add per-book intro and outro skipping for every chapter, configurable from
  the book detail menu from 0 to 300 seconds.
- Apply updated skip settings to the active queue immediately while preserving
  the current chapter, playback position, speed, and play/pause state.
- Preserve skip settings in backups and add a compatible Room migration for
  existing libraries.

## 0.4.0

- Add versioned JSON backup and restore for books, chapter metadata, progress,
  completion state, bookmarks, and settings.
- Add multi-select audio import through the system document picker without
  copying source audio into app storage.
- Keep restored books available for later SAF reauthorization when the source
  folder is not currently accessible.

## 0.3.1

- Restore the latest book queue, chapter, position, speed, and autoplay behavior
  when Android requests playback resumption after process recreation.
- Add stop or auto-skip handling for damaged chapters. Permission failures always
  stop playback and request folder reauthorization.
- Persist progress every five seconds and on seeks, and remove blocking database
  work from playback service teardown.
- Add bookmark note editing and custom book cover selection/removal.
- Add a tag-driven workflow for signed APK/AAB GitHub Releases.

## 0.3.0

- Add hardened SAF rescans and reauthorization, chapter completion management,
  per-book playback settings, sleep timers, search, sorting, and theme selection.
