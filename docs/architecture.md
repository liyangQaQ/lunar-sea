# 架构说明

## 1. 总览

月海采用前后端分离架构。Vue 单页应用负责界面、路由与交互，Spring Boot 提供内容、账号、播放与阅读 API，PostgreSQL 保存作品目录、账号、媒体元数据、图书馆正文与进度。

```text
┌─────────────────────────────┐
│        浏览器 / 移动端       │
│  Vue 3 + Vue Router + Pinia  │
└──────────────┬──────────────┘
               │ 同源 /api/v1        （开发：Vite 代理；生产：Nginx 代理）
               ▼
┌─────────────────────────────┐
│      Spring Boot 4.2.1      │
│  Controller → Service → JPA  │
│  Flyway · Actuator · CORS    │
└──────────────┬──────────────┘
               │ JDBC
               ▼
┌─────────────────────────────┐
│        PostgreSQL 16+       │
│  works · genres · work_genres│
└─────────────────────────────┘
```

设计目标：

- 用一套模型统一电影、电视剧、小说、番剧、漫画的浏览与搜索。
- 前后端独立构建、独立部署，开发期通过代理保持同源。
- 后端只读阶段就能跑通真实数据库与 HTTP 接口，后续扩展账号、片单、评论时不需要推翻目录模块。
- 页面在没有后端时仍可完整预览，但不掩盖 4xx 业务错误。

## 2. 后端

### 2.1 包结构

```text
com.lunarsea
├── LunarSeaApplication
├── common
│   ├── api            ApiResponse / PageResponse
│   └── exception      业务异常 + 全局处理
├── config             CORS 属性与 MVC 配置
├── content
    ├── controller     Home / Work / Taxonomy
    ├── dto            对外响应记录类
    ├── entity         Work、Genre、WorkType、WorkStatus
    │   └── converter  enum ↔ 数据库小写 slug
    ├── repository     Spring Data JPA + Specification
    └── service        ContentService、WorkQuery
├── account          账号、会话、Bearer 拦截器
├── playback         剧集 / 视频源 / 字幕 / 观看进度
├── gallery          图片展室 / 图片作品
└── reading          藏书 / 章节 / 阅读进度（阅海）
```

按功能模块组织代码。`common` 只放跨模块协议与异常；下一个模块（例如 `auth` 或 `library`）可以平行新增，避免把所有 Controller 放进一个巨大的 web 包。

### 2.2 请求流

以 `GET /api/v1/works?type=movie&genre=scifi&sort=rating&page=1&size=12` 为例：

1. `WorkController` 接收原始查询参数，构造 `WorkQuery`。
2. `ContentService.search` 校验：
   - `page >= 1`，`1 <= size <= 48`；
   - `type` / `status` 是否为合法 slug；
   - `sort` 是否在白名单中；
   - `year` 是否在合理区间；
   - `keyword` 长度是否 ≤ 80。
3. `WorkSpecifications.matching` 生成 Criteria 条件：类型、状态、年份、精选、题材 join、关键词 OR 匹配。
4. `PageRequest` 使用白名单映射出的 `Sort`，调用 `WorkRepository.findAll(Specification, Pageable)`。
5. 分页结果在事务内映射为 `WorkCardResponse`；题材集合通过 `@BatchSize` 批量抓取。
6. Controller 包裹为 `ApiResponse`；异常由 `GlobalExceptionHandler` 输出对应的 4xx/5xx。

### 2.3 内容模型

```text
works
  id, slug, type, title, original_title, tagline, summary, cover_url,
  release_year, status, rating, rating_count, creator, region,
  metadata (jsonb), featured, created_at, updated_at

genres
  id, slug, name

work_genres
  work_id → works.id
  genre_id → genres.id
  (work_id, genre_id) 复合主键
```

- **公共列**容纳所有媒介都需要的列表、详情、筛选与排序字段。
- **`metadata JSONB`** 放置媒介特有信息。它与公共列的区别是：公共列参与列表查询/排序，`metadata` 只用于详情展示，当前不参与检索。
- **`genres` 多对多**使题材既能按媒介过滤（`getGenres(type)`），也能在作品上排序展示。
- **索引**覆盖 `type`、`release_year`、`(rating DESC, rating_count DESC)`、`created_at DESC` 与 `featured` 的部分索引。

这种设计的取舍：

| 方案 | 优点 | 代价 |
| --- | --- | --- |
| 每种媒介一张独立作品表 | 各媒介字段强类型、可加独立约束 | 首页/搜索/榜单需 UNION 或多次查询，DTO 难统一 |
| 统一 `works` + JSONB | 统一查询、跨媒介推荐简单、新媒介成本低 | 媒介字段无数据库级类型校验，JSONB 不保留键顺序 |
| EAV 属性表 | 可查询任意属性 | 查询复杂，类型与约束弱 |

当前选择了第二种。对于真正关系复杂、需要强约束的领域（比如小说章节正文、电视剧/番剧剧集与播放源），后续可增加 `novel_chapters`、`tv_episodes`、`anime_episodes` 等子表，通过 `work_id` 关联，而不改动目录模型。

### 2.4 枚举与状态文案

`WorkType`、`WorkStatus` 在 Java 中保存 `slug / label`，通过 `AttributeConverter` 写入数据库小写 slug。状态文案按媒介计算：电影的 `completed` 是「已上映」，电视剧的 `ongoing` 是「更新中」，番剧的 `ongoing` 是「放送中」，小说/漫画的 `ongoing` 是「连载中」。前端直接使用 API 返回的 `statusLabel`，不重复维护这套规则。

### 2.5 错误与校验

- 资源不存在：`ResourceNotFoundException` → 404。
- 参数问题：`BadRequestException` 或 Spring 的参数绑定异常 → 400。
- 未知异常：记录日志、返回 500 与固定文案，不泄露堆栈。
- 响应中保留 `timestamp` 便于日志关联。

Controller 被有意设计得很薄；业务校验集中在 service，方便后续被 GraphQL、内部任务或其他入口复用。

## 3. 前端

### 3.1 目录与职责

| 目录 | 职责 |
| --- | --- |
| `views/` | 路由级页面：首页、故事库、详情、404；包含页面专属布局和样式 |
| `components/` | 可复用的站点壳、卡片、海报、图标、章节标题等 |
| `api/` | Axios 实例、内容接口、离线降级判断 |
| `stores/` | Pinia 状态；目前仅维护 `demoMode` |
| `config/` | 媒介文案/配色、排序选项、元数据标签与展示顺序 |
| `directives/` | `v-reveal` 入场指令（IntersectionObserver） |
| `assets/styles/` | 设计 tokens、重置、全局组件样式与动效 |
| `mocks/` | 由种子数据生成的离线作品数组 |
| `router/` | 路由、滚动行为、标题 |
| `layouts/` | 固定页头、主内容区、页脚与侧边装饰线 |

### 3.2 数据流

**故事库（以 URL 为状态源）**

```text
URL query (type/genre/keyword/sort/page)
        │
        ▼
computed state ──► stateKey（拼接后的原始键）
        │                    │
        │ 类型变化            │ 值变化
        ▼                    ▼
 getGenres(type)        getWorks(filters) ──► /api/v1/works
                                  │
                                  ├── 成功：PageResult<WorkCard>
                                  ├── 网络/5xx：启用 demoMode，返回本地示例
                                  └── 4xx：抛出，页面显示错误或空状态
```

页面顶部的频道标签是 `RouterLink`，浏览器可以直接打开/分享带筛选的 URL。搜索输入使用 340ms 防抖，通过 `router.replace` 更新 `keyword`；排序、题材、分页使用 `push`，因此后退键能恢复上一组筛选。分页或切换筛选时不会触发整页刷新。

**详情页**

`route.params.slug` 变化时并发请求详情与相关推荐。相关推荐失败不会阻断详情展示。404 会进入专门的「故事漂走了」状态，而不是展示空详情。

**页头搜索入口**

`/browse?focus=search` 是一个短生命周期参数：到达页面后聚焦搜索框，再把它从 URL 中移除，保持可分享的 URL 干净。首次进入在 `onMounted` 聚焦；已在故事库内再次点击搜索入口时由 `watch` 处理。

### 3.3 离线降级

`src/api/content.ts` 中的每个读取函数都遵循：

1. 正常请求 API；
2. 捕获 Axios 错误；
3. 仅当 **没有响应（网络失败/超时）或状态码 ≥ 500** 时使用 `mocks/works.json`；
4. 调用 `appStore.enableDemoMode()`，页头与页脚出现演示提示；
5. 400/404 原样抛出，由页面处理。

离线模式也使用与 API 相同的字段结构与排序/筛选语义，因此演示数据不是一套完全不同的页面逻辑。该设计的代价是：构建产物会包含较小的示例 JSON；同时开发者必须保证 mock 与 API 的分页/排序规则一致，当前通过集成测试与共享种子数据降低这个风险。

### 3.4 设计系统

- Designer tokens（[tokens.css](../frontend/src/assets/styles/tokens.css)）：浅灰页面底、纯白面板、深色文字、蓝色主强调色、1px 细线、6–8px 小圆角、轻量阴影与短时动效。
- 主字体：Inter Variable（拉丁与界面）与 Noto Sans SC Variable（中文），评分、年份等数据使用 JetBrains Mono Variable；字体随包自托管，不依赖 Google Fonts 运行时。
- 页面结构：频道用「目录索引行」而不是卡片网格，编辑精选用一大两小的编辑版式，榜单用序号 + 小封面的列表；登录/注册页与账号主页复用同一套表单、卡片、标签与消息样式。
- 入场动效：滚动区域使用 `v-reveal`，只播放一次；`prefers-reduced-motion` 或账号偏好「减少动效」开启时，所有过渡/动画缩短并直接显示。
- 视觉细节：移除旧版暗色主题的颗粒、径向光晕、月亮星轨与装饰性大字；保留电影蓝、小说琥珀、番剧绿、漫画紫、电视剧砖红作为频道标识色，海报本身提供内容色彩。

### 3.5 可访问性与响应式

- 页头为固定定位，主内容顶部预留 `--header-height`；`<main>` 可接收跳转链接焦点。
- 移动菜单使用 `Teleport` 挂载到 `body`，避免固定页头的 `backdrop-filter` 创建包含块导致遮罩被裁剪；打开时锁定滚动、按钮 `aria-expanded` 同步，`Esc` 可关闭。
- 列表选项使用按钮与 `aria-pressed`；分页用 `aria-current="page"`；导航用 `aria-current="page"`。
- 所有封面有中文替代文本，装饰性元素 `aria-hidden`。
- 移动端：≤ 1080px 首页改成单列并重新排布海报堆叠；≤ 760px 故事库卡片变为 2 列；详情页海报居中并放在正文之前；字号通过 `clamp()` 连续缩放，在 320px 宽度下仍保持标题可读。
- 题材的标签与选项、排序控件在窄屏上换成纵向布局；搜索框压缩内边距并隐藏独立搜索按钮，避免横向溢出。

## 4. 数据库与迁移

- `V1__init_content_schema.sql`：表、约束、索引。
- `V2__seed_content.sql`：由脚本生成的 19 个题材、首批 24 部作品（movie / novel / anime / manga）及关联关系；显式 ID 插入后重置 identity 序列。
- `V3__add_tv_type.sql`：把 `tv`（电视剧）加入 `works.type` 的 check 约束，避免改写已发布的 V1/V2。
- `V5__seed_tv_content.sql`：由脚本生成的 6 部电视剧及题材关联（ID 25–30），插入后再次重置 identity 序列。
- `V6__create_accounts.sql`：账号与会话表（`users`、`user_sessions`）；密码以 PBKDF2 哈希保存，令牌只保存 SHA-256 摘要。V4 编号保留未用，让已有数据库可以直接从 V5 前进到 V6。
- `V7__harden_catalog_and_favorites.sql`：`user_favorites` 收藏表（接口/UI 待接入）；启用 `pg_trgm` 并给 `lower(title)`、`lower(original_title)`、`lower(creator)` 建 GIN 三元组索引；给年份、非空标题/简介、昵称/用户名/头像色格式与偏好对象加 CHECK 约束，并把偏好默认值对齐应用默认值。
- `V8__create_playback_tables.sql`：`work_episodes`、`episode_videos`、`episode_subtitles`、`watch_progress`。媒体文件字节不进入数据库：`episode_videos.file_path` / `episode_subtitles.file_path` 是相对于 `app.media.root` 的路径；每个剧集最多一个 `is_default` 视频源（部分唯一索引），字幕按 `(episode_id, language)` 唯一。
- `V9__create_gallery.sql` / `V10__seed_gallery.sql`：图库的两张表与历史占位展（6 个主题展室、24 幅生成图，已被替换）。
- `V12__import_local_gallery.sql`：为 `gallery_images` 增加 `thumbnail_url`、`source_file`、`source_id`、`source_page`、`source_pages`、`file_size`、`file_format`；清空占位展并导入本地只读目录 `shaft` 的 981 幅插画与 5 个按主色划分的色彩展室。图片字节仍不进入数据库，派生 WebP 静态托管在 `frontend/public/gallery/`（展示图）与 `.../gallery/thumbs/`（缩略图）。
- `V13__add_user_role.sql`：`users` 新增 `role VARCHAR(16) NOT NULL DEFAULT 'USER'` 与 CHECK（`USER` / `ADMIN`），并把现有唯一账号 `liyang` 设为 `ADMIN`。角色持久化在数据库，可由 DBA 手工调整；应用接口不提供自助提权。
- `V14__remove_manga_catalog.sql`：移除漫画目录类型与关联数据。
- `V15__create_diary_entries.sql`：私人日记表 `diary_entries`，保存 `user_id`、`entry_date`、`title`、`content`、`source_name`、`content_hash` 与 `created_at`；按账号与内容哈希唯一保证重复导入幂等，`(user_id, entry_date DESC, id DESC)` 索引服务列表排序。
- `V11__create_reading_library.sql`：`books`（藏书、简介、书架分类、封面相对路径、章节 / 字数 / 预计时长、精选与排序）、`book_chapters`（`(book_id, chapter_number)` 唯一，正文为清理后的 HTML 文本）与 `reading_progress`（`(user_id, book_id)` 唯一，保存章节号、章内比例、字符加权全书百分比）。封面字节位于 `app.media.root` 下的 `books/covers/{slug}.jpg`。
- Hibernate 使用 `ddl-auto: validate`：应用不会偷偷修改线上结构；表结构变化必须通过新的 Flyway 迁移。
- 测试环境使用嵌入式 PostgreSQL 启动真实数据库，而不是 H2。这样 JSONB、check 约束、identity 序列、JPQL 与 PostgreSQL 方言都被真实验证。

### 4.1 本地播放链路

1. 媒体根已迁到 `E:/lunar-sea-media`（`MEDIA_ROOT` 可覆盖）：原 D 盘 `books` 与 `makeine` 派生文件已复制到 E 盘，数据库相对路径保持不变。
2. 败犬女主（12 话）是早期一次性流程的产物：E 盘 `E:/番剧/败犬女主` 的 BDRip MKV（HEVC + FLAC×2）由 Python 拷出 HEVC、转 AAC 封装为 faststart MP4，元数据由非 Flyway 的 [database/local/makeine_import.sql](../database/local/makeine_import.sql) 导入。嵌入式测试数据库仍有 30 部种子作品，不依赖本机媒体。
3. 新增电影 / 电视剧 / 番剧走 `MediaAdminService`：管理员提交本地视频文件或剧集文件夹路径 → `MediaTranscoder` 用本机 ffmpeg 探测并转封装（视频流 copy，H.264 用 avc1、HEVC 用 hvc1；音轨优先中文 / AAC，否则转 AAC；faststart），生成封面、剧集缩略图与 UTF-8 外挂字幕副本 → 写入 `works / work_episodes / episode_videos / episode_subtitles`。导入是同步请求，源文件不修改；当前已接入 D 盘两部电影、D 盘《爱情公寓 第五季》2 个已完成分集、E 盘《雾山五行》3 个已完成分集。`.qkdownloading` 未完成下载被忽略。新封面 / 缩略图端点 `/api/v1/playback/work-cover/{slug}` 与 `/api/v1/playback/episodes/{slug}/{season}/{episode}/thumbnail` 从媒体根读 JPEG；旧 Makeine 保留静态封面与缩略图。
4. `GET /api/v1/works/{slug}/playback` 返回作品、剧集和可用片源/字幕轨（不泄露文件路径）；视频接口通过 `StreamingResponseBody` 支持单段 `Range`（206，无效范围 416）；字幕接口把 ASS 中文译文样式转为 WebVTT，若 ASS 无 `*_CH` 中文样式（单语电影字幕）则回退保留全部 `Dialogue`。SRT 导入时统一 UTF-8，运行时按原格式解析。
5. 前端 `PlayView.vue` 是自写播放器（没有视频组件库）：字幕以 cue id 驱动自定义 overlay，登录用户进度写入 `watch_progress`，游客写入 localStorage。HEVC 10-bit 在桌面 Chrome / Edge 上可播放（依赖系统 HEVC 解码支持）；电影 H.264 源兼容性最好。详情页片源提示按实际视频清晰度 / 编码 / 字幕轨动态显示。

### 4.2 阅海本地阅读链路

1. D 盘的 `D:/小说` 存放原始电子书（110 本 EPUB、5 本 TXT、4 本 AZW3、1 本 PDF）。原始文件不被修改，也不随仓库分发。
2. `scripts/import_novels.py` 是唯一的导入入口：EPUB 读取 OPF / Nav / NCX，按书脊文档与 TOC 锚点拆分章节；AZW3 先用 `mobi` 拆成临时 EPUB 再走同一条解析路径；TXT 按「第 N 章 / 数字章节 / 分隔线小标题」分级探测；PDF 用 PyMuPDF 读取书签目录后按页合并段落。章节被清理并转成**仅含安全标签的 HTML**（`p` / `h2` / `h3` / `blockquote` / `pre` / `hr` / `figure` 等），不保留 `script`、样式或外链。
3. 导入会跳过版权页、CIP 数据、目录转储、站点广告段与模板制作说明，合并续页文档，把超长群组按约 1.6 万字的段落边界续分；同时修正标题、作者、简介，生成稳定的拼音 + 源文件哈希 slug。所有改写是幂等的 upsert，只作用于 `books` / `book_chapters` 与插图派生文件，不会删除用户或 `reading_progress`。
4. 封面优先取 EPUB 内嵌封面、AZW3 转换后的封面或 PDF 首页；没有封面的 TXT 由 Pillow 生成 480×720 的「月海藏书」排版封面。最终统一为 480×720 渐进 JPEG（约 8.8 MB / 120 张），写入 `MEDIA_ROOT/books/covers`。EPUB 内的插图同时从 XHTML / SVG 的 DOM 顺序中提取为 WebP（长边 ≤1600，内容哈希即 id），写入 `MEDIA_ROOT/books/illustrations/{slug}/{id}.webp`；文档文字很少的插图页成为正文流中的整页图版，文字较多的内嵌图为小图。
5. 阅读 API 不返回数据库路径：列表 `GET /reading/books` 支持 `q` / `category` / `sort`，详情返回完整章节索引，章节接口只返回当前章正文与前后章号；封面接口以 7 天公共缓存返回 JPEG，`GET /reading/books/{slug}/images/{fileName}` 只接受 16 位小写十六进制哈希 `.webp` 并返回一年 immutable 缓存。章节号从 1 开始。
6. 前端 `/books` 是「阅海」入口（主推、继续阅读、搜索 / 门类 / 排序、响应式封面网格），`/books/:slug` 是书籍详情与可搜索目录（按 60 章一页展开），`/read/:slug/:chapter?` 是阅读路由；`DefaultLayout` 会为带 `meta.immersive` 的阅读路由隐藏全站页头和页脚。
7. `ReaderView.vue` 是一本文库本的屏幕实现：桌面足够宽时显示双页摊开，窄屏或矮屏自动变为单页；用 CSS 多列和实测 `scrollWidth` 分页，按页保存位置。
   - 阅读设置（月白 / 羊皮纸 / 青瓷 / 夜航，宋体 / 黑体，15–25px，三档行距，`auto / spread / single / scroll` 四种模式，60–100% 书本大小）保存在 localStorage；窗口尺寸、字体、字号、书本大小或模式变化后按当前章内比例重新分页或重新定位滚动位置；
   - 每章章题独占一页，图版 `.ln-plate` 以 `break-before/after: column` 独占一页，内嵌图 `.ln-inline` 留在正文列中；右页的页眉与页脚只作视觉层，不进入正文 HTML；
   - 分页模式用鼠标滚轮（36px 阈值 + 460ms 冷却）、方向键、PageUp/PageDown、触屏滑动翻页；`scroll` 模式切换为单张长纸的纵向滚动，滚轮 / 翻页键走原生或按屏滚动，章节进度 = `scrollTop / max(1, scrollHeight - clientHeight)`，底部工具条改为章导航与竖读百分比；
   - 分页章内进度 = 当前可见正文页中最后一页的序号 / `max(1, pageCount - 1)`，全书百分比按每章字数权重计算，前后端使用同一公式；
   - 游客写 `lunar-sea.reading-progress.v1`；`auth.mode === 'api'` 时通过 `PUT /api/v1/account/reading/progress/{slug}` 保存，翻页后本机立即落盘、竖读停止滚动 180ms 后落盘、远程 1.2 秒防抖，`pagehide` / 切到后台 / 卸载与切章前补写；
   - 从详情页进入或刷新当前章时会按页进度恢复并提示；当前章 ≥ 98.5% 时「继续阅读」自动定位下一章；全书 ≥ 99.5% 时回到第一章重读。下一章 / 上一章 / 目录选章用 `fresh=1` 从新章第一页开始，上一章用 `at=end` 打开末页。

## 5. 测试策略

当前有八个测试类，均使用 `@SpringBootTest(webEnvironment = RANDOM_PORT)` 与嵌入式 PostgreSQL：`ContentCatalogIntegrationTest`（7 个内容测试）、`AccountIntegrationTest`（8 个账号测试）、`PlaybackIntegrationTest`（4 个播放测试）、`GalleryIntegrationTest`（5 个图库测试）、`GalleryAdminIntegrationTest`（3 个管理员图库测试：角色默认 / 401 / 403、真实 multipart 上传与派生图、删除与回收目录、WebP 上传）、`ReadingIntegrationTest`（4 个阅读测试）、`MediaAdminIntegrationTest`（3 个管理员媒体测试：权限和参数校验、真实 ffmpeg 导入测试用 MP4 为电影 / 电视剧（字幕、封面、缩略图、Range）、真实 Python 导入测试 TXT 小说到书架）与 `DiaryIntegrationTest`（3 个私人日记测试：管理员专用 / 导入开关、账号隔离、V15 结构），共 37 个测试。内容测试覆盖：

1. Flyway 全部迁移（含 `tv` 约束、电视剧种子、账号表、V7 收藏/搜索对象、V8 播放表、V9/V10 历史图库、V11 阅读库、V12 本地图库导入、V13 用户角色与 V15 私人日记）；
2. Hibernate 校验与实体映射；
3. JSONB 反序列化；
4. 列表过滤、关键词、排序、分页；
5. 详情字段与题材顺序；
6. 推荐不混入其他媒介；
7. 分类计数与题材过滤；
8. 参数错误 400、资源缺失 404；
9. 真实 HTTP 响应包裹、字段、Actuator 健康状态、CORS 预检。

账号测试覆盖注册与重复账号、邮箱/用户名登录、错误密码、未认证/失效令牌、资料与偏好更新、头像格式校验、密码修改后其他会话失效、登出后令牌失效，以及 V7 的 `pg_trgm` / GIN 索引 / 收藏表 / CHECK 约束是否存在、登录时是否清理过期会话。

私人日记测试覆盖普通用户 / 游客被拒绝、`ADMIN` 默认关闭导入、开启偏好后才能导入、Markdown / TXT / JSON 导入后的日期排序与分页、重复导入跳过、关闭开关后仍可读取已有日记，以及不同管理员账号之间的日记隔离。

过期会话清理有两层：每次成功登录时删除已过期行；`SessionCleanupJob` 每小时运行一次（`@EnableScheduling`），避免长期无登录的实例里过期会话无限累积。

播放测试覆盖：播放元数据不泄露文件路径、HTTP Range（206、完整响应、416）、ASS→WebVTT（仅中文译文、cue 类型、时间轴）、观看进度需登录且按用户/剧集持久化并夹紧到视频时长。测试通过 `app.media.root` 指向临时目录，并用小体积合成文件验证流式响应，不依赖 D 盘的大文件。

阅读测试覆盖：目录搜索 / 分类 / 排序与分类计数、章节索引与封面响应、不泄露源文件名或媒体相对路径、章节正文与前后章编号、无效章号 404；进度接口要求登录、按用户隔离、按章节字数加权计算百分比（例如 1000/2000/3000 字三章读完第一章一半得到 8.33%）、非法比例 400 与无效章节 / 书籍 404。测试同样用临时 `app.media.root` 与合成封面字节，不依赖 D 盘书籍。

图库测试覆盖种子迁移、分类 / 画幅 / 关键词 / 精选筛选、排序、分页与错误参数。

前端当前以类型检查、生产构建和浏览器自动化冒烟为主（不是仓库内的测试套件）。已用 Playwright 在 Chrome 无头浏览器里走通真实后端与本地演示两条账号路径、Makeine 的播放 / 字幕 / 续播、图库公开浏览 / 管理员上传删除、资源管理页视觉与小说上传，以及阅海的藏书搜索 / 筛选 / 详情 / 目录 / 设置抽屉 / 游客与账号续读 / 移动端；后续可以把这些流程沉淀为仓库内的端到端测试。

## 6. 部署

- **开发**：Spring Boot 运行在 8080，Vite 运行在 5173，`/api` 代理到后端。本地播放 / 阅读还需要设置 `MEDIA_ROOT`（默认 `E:/lunar-sea-media`）并保证派生媒体与 `books/covers` 存在于该目录。管理员在运行期添加影视需要本机 `FFMPEG_PATH` 指向的 ffmpeg；上传小说需要 `NOVEL_PYTHON` / `NOVEL_PYTHONPATH` / `APP_SCRIPTS_DIR` 与 `NOVEL_DSN`，复用 `scripts/import_novels.py` 和 `scripts/requirements-reading.txt` 依赖（本机使用 `.cache/pydeps`）。仅播放 / 阅读已有内容不需要这些工具在请求路径上。
- **本地片源与小说**：视频、字幕、缩略图、书封不随仓库分发；本机 5 部影视（19 集）、120 本藏书与管理员导入说明见 [README](../README.md)、[docs/media-admin.md](media-admin.md) 与 [database/README](../database/README.md)。当前 Docker Compose 尚未挂载本地媒体卷，容器部署需自行把 `MEDIA_ROOT` 对应的目录挂载进后端容器（管理员导入需要可写），并在导入后把 `books` / `book_chapters` 行写入数据库。
- **Docker Compose**：`db`（PostgreSQL 16）→ `backend`（多阶段 Maven 构建 + JRE 21 运行）→ `frontend`（Node 24 构建 + Nginx 1.27）。Nginx：
  - SPA 历史路由回退到 `index.html`；
  - `/api/` 反向代理到 `backend:8080`；
  - 静态资源长缓存；
  - gzip 与基础安全响应头。
- **独立部署**：前端设置 `VITE_API_BASE_URL` 指向后端绝对地址，并在 `CORS_ALLOWED_ORIGINS` 加入前端域名。前端是本项目 Nginx 配置之外的任意静态站点/CDN 也可以。
- 生产建议：不要直接把数据库端口暴露到公网；后端 8080 如仅由 Nginx 访问，可不映射宿主机端口；Actuator 的 `/actuator` 不要暴露到公网。

## 7. 后续演进

```text
现在                                后续
─────────────────────────────       ─────────────────────────────
content（目录） + account（账号）      library（片单）
  ├── works / genres                    ├── favorites 片单
  ├── 只读 API                          └── 观看/阅读进度
  └── 注册登录 / Bearer 会话 / 资料与偏好

                                     media
                                       ├── movie sources / playback
                                       ├── tv episodes / streams
                                       ├── novel chapters / reader
                                       ├── anime episodes / streams
                                       └── manga pages

                                     social
                                       ├── ratings / reviews
                                       └── comments / reports

                                     admin
                                       ├── 内容 CRUD 与审核
                                       └── 对象存储上传
```

模块边界建议：

- 新模块只依赖 `common` 与自己的包；跨模块查询通过明确的 service 接口，而不是直接访问对方 repository。
- `content` 继续作为作品目录的唯一来源；账号相关表只保存 `work_id` 引用。
- 新增内容字段优先考虑 migration + `metadata` 扩展，强关系字段再建子表。
- 播放/阅读能力属于独立领域，应围绕「来源、地区、版权、清晰度/章节、进度」建模，不要塞进 `works`。

## 8. 已知取舍与后续改进

- **鉴权范围**：账号接口、`/api/v1/admin/**` 与 `/api/v1/diary/**` 由 Bearer 会话与 MVC 拦截器保护；内容接口与公开图库仍然只读。图库管理服务每次都会校验数据库 `users.role = ADMIN`（V13），普通用户 403、匿名 401；`GalleryAdminService` 负责上传影像派生、写入原图 / 静态派生图、删除并把原图移入回收目录。私人日记只对 `ADMIN` 开放，且列表始终按当前账号过滤；导入接口还会校验账号偏好 `diaryImportEnabled = true`。后续片单、评分、评论等写接口必须复用账号鉴权并加入对象级权限校验；目前尚未引入 Spring Security。
- **没有 OpenAPI**：接口文档目前手写在 `docs/api.md`。引入 springdoc 后可从 Controller 自动生成，并作为契约测试输入。
- **封面为本地静态资源**：种子数据用 `/posters/*.svg`；未来接入真实封面时，可将 `coverUrl` 改为对象存储/CDN 地址，前端已通过统一 `resolvePosterUrl` 处理路径。
- **JSONB 键顺序不稳定**：前端在展示层使用 `METADATA_ORDER` 固定顺序，避免不同数据库返回顺序不同。
- **`summary` 不参与搜索**：当前关键词只匹配标题、原名与主创，避免简介里偶然出现的关键词造成低相关结果。若需要全文检索，应引入 PostgreSQL FTS 或独立搜索索引，而不是简单给简介加 `LIKE`。
- **演示降级会掩盖后端宕机**：页面会明确显示「演示数据」，但生产环境建议关闭该降级或接入监控告警，避免真实故障被示例数据静默掩盖。
- **字体资产体积**：中文可变字体按 Unicode 范围分片，构建产物体积较大但浏览器只请求实际用到的字符分片；构建输出里的 CSS 体积也相应增加。若追求极致首屏，可考虑按页面延迟加载字体子集或使用站点字体 CDN。
- **阅海以文字为主**：第一版导入将 EPUB 的可见文本转成安全 HTML，**不还原书内插图 / 图注图片**。以信息图为主的《What If? 2》会丢失一部分图内信息；轻小说的插画也未导入。后续可把书内图片抽到 `MEDIA_ROOT/books/assets` 并给章节 HTML 增加安全的图片标记。
- **电子书解析是启发式流程**：TXT 的章节检测、PDF 的目录分页和个别 EPUB 的导航锚点质量取决于文件本身；导入器会清理版权页、目录页、站点广告与重复标题，但无法保证每本书的章节标题都完美。导入报告会记录每个文件的章节数、字数、简介长度与警告，便于人工复核。
- **只支持本地个人书架**：不包含电子书上传、DRM 解除、在线书城、书签 / 划线 / 批注与跨设备实时协同；正文在导入时已做清理，因此阅读页不需要 `v-html` 之外的富文本编辑器。
