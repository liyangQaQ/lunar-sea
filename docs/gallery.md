# 图片库（Gallery）

图片库是月海在故事目录之外的一条**视觉收藏线**。它现在收录的是本地文件夹 `C:\Users\liyang\Pictures\shaft` 里的私人插画收藏：**981 幅**作品，按每幅图的画面主色归入 **5 间色彩展室**，每幅都有一张由原图派生的灯箱展示图、一张瀑布流缩略图和一份如实记录来源的藏品档案。公开访问只读；数据库里唯一的现有账号 `liyang` 已在 V13 被设为管理员，登录后可直接添加或删除图片。

旧版 V10 的 24 幅占位原创图（夜色 / 潮汐 / 静物 / 筑物 / 几何 / 字间）只保留在历史迁移里，线上数据已由 `V12__import_local_gallery.sql` 替换。

入口：

- 顶部主导航：**图库**（`/gallery`）
- 移动端抽屉菜单：**图库 / Gallery**
- 页脚「发现」：**图片库**

## 功能

- **月海图像志刊头**：衬线大标题「给眼睛，一片海。」+ 三张略微倾斜的纸质照片拼贴（`featured=true` 的 3 幅精选：`风景`、`空へ`、`Summer Night`，正好覆盖竖幅 / 横幅 / 方图）；下方实时显示馆藏 981 幅、色彩展室 05 间、画幅 03 种。
- **五间色彩展室**：全部藏品 / 绯红 345 / 琥珀 156 / 青绿 49 / 靛蓝 220 / 墨白 211；展室的英文名、描述、主色 `tone` 与浅色底 `tint` 来自数据库，数量由真实分组统计得出。
- **搜索**：标题（来自原文件名前缀）、副题、简介、原文件名 `sourceFile`、原编号 `sourceId`、作者、收藏夹；输入防抖 320 ms，也可回车立即搜索；最多 80 字符。搜索「スズラン」会返回 10 幅标题含该词的藏品，搜索 `1709094406581.gif` 可以按原文件名找到唯一一幅动图，搜索 `114478166` 可以找到该组 3 幅组图。
- **画幅筛选**：横幅 217 / 竖幅 718 / 方图 46，由后端按去 EXIF 旋转后的 `width` / `height` 实时计算 `orientation`。
- **排序**：策展顺序（默认，`sort_order` 轮转色彩展室，让首屏颜色与画幅错落）、最近入藏（按原文件 mtime）、标题 A—Z。
- **瀑布流**：5 / 4 / 3 / 2 / 1 列响应式（≥1080 → 5 列，≥840 → 4 列，≥620 → 3 列，≥340 → 2 列），保留每张图原始长宽比；卡片优先加载 `thumbnailUrl`（长边 ≤ 520 px 的 WebP，懒加载），标题过长时单行省略，悬停显示放大镜；卡片副信息为色系色点、原始格式、组图页码与编号。
- **分页与连续浏览**：每页 **48** 幅，底部观察哨兵进入视口前 900 px 时自动加载下一页（`IntersectionObserver`），同时保留「继续浏览」按钮作为手动入口；页脚显示「已展开 n / 981 幅」与进度条。筛选或排序变化会回到第一组并从 URL 重建状态。
- **灯箱**：暗场展示，背景光晕由 5 色取色卡中最深的色与最鲜艳的色实时计算；上一幅 / 下一幅、计数器、标题、`SHAFT · No. xxx` 副题、藏品档案、5 色取色卡、标签与「保存展示图」。上一幅 / 下一幅只在当前已加载的结果集中循环。
- **藏品档案字段**：作者（文件名没有作者信息时如实显示「未署名」）、收藏夹 `shaft`、入藏年份（取文件 mtime）、原始画幅与画幅标签、原始文件格式 / 大小、组图第几幅（单幅显示「单幅」）；正文包含原始文件名。不虚构作者、地点或创作年份。
- **键盘与无障碍**：`←` / `→` 切换、`Home` / `End` 跳首尾、`Esc` 关闭；打开后焦点进入关闭按钮，`Tab` 被困在对话框内；关闭后回到触发卡片 / 拼贴；灯箱打开时锁定页面滚动；卡片整张可点，带画幅、格式与像素尺寸的无障碍名称。
- **离线降级**：API 不可达时自动切换到 `src/mocks/gallery.json`（由同一份种子生成的完整 981 条离线索引），仍可筛选、加载与查看灯箱，页头显示「演示数据」；静态图片文件与在线时相同。
- **空状态 / 错误状态**：无结果时显示「这一格，暂时留白。」并可一键回到全部藏品；加载失败提供重新加载；未知展室参数会自动清理回全部藏品。
- **管理员管理**：只有服务端返回 `role=ADMIN` 的登录账号才会在图库页看到管理员条：「添加图片」支持多选并逐张上传（显示进度 / 成功 / 失败原因），「管理图片 / 退出管理」切换卡片右上角的删除按钮；删除弹出二次确认（「取消」默认获焦、`Esc` 关闭）。详见下文 [管理员图库管理（V13）](#管理员图库管理v13)。
- **源文件策略**：Python 导入脚本只读原图目录，不移动、不重命名、不删除、不覆盖原图；管理员上传时会把新原图写入源目录，删除时把原图移入 `GALLERY_TRASH_DIR` 回收目录（不直接永久删除）。没有内容审核或自动 NSFW 识别，本地有什么就展示什么。

## 数据模型

`V9__create_gallery.sql` 建立 `gallery_categories` 与 `gallery_images` 两张表，`V10__seed_gallery.sql` 是已发布的旧占位展。`V12__import_local_gallery.sql` 为 `gallery_images` 增加本地文件元数据列、清空旧展、重新写入 5 个色彩展室与 981 幅作品。

### `gallery_categories`

| 字段 | 说明 |
| --- | --- |
| `slug` | 展室标识：`crimson` / `amber` / `verdant` / `indigo` / `mono`，唯一 |
| `label` / `english_label` | 中文名与英文名（如 绯红 / CRIMSON） |
| `description` | 展室的一句导语，显示在展室索引右侧 |
| `tone` / `tint` | 展室主色与浅色底（`#RRGGBB`，带 CHECK） |
| `sort_order` | 展室显示顺序（暖 → 冷 → 中性） |

### `gallery_images`

| 字段 | 说明 |
| --- | --- |
| `slug` | 作品标识，同时是静态文件名。有原编号的文件用 `post-{sourceId}` 或 `post-{sourceId}-p{page}`；无编号的 133 个文件用 `local-{sha1(原文件名)前10位}`；管理员上传用 `upload-{12位随机}` |
| `title` | 原文件名去掉 `_{编号}` 后的前缀；数字时间戳 / 哈希文件名统一显示为「无题」 |
| `subtitle` | `SHAFT · No. {sourceId}`（组图追加 `· 02/03`）；无编号导入为 `SHAFT · 本地收藏`；管理员上传为 `SHAFT · No. id` 或 `SHAFT · 管理员上传` |
| `description` | 如实描述：格式、字节大小、像素尺寸、是否组图，以及「原文件名：xxx」；上传图片还会注明「由管理员上传」 |
| `image_url` | 展示图静态路径：批量导入为 `/gallery/{slug}.webp`，管理员上传为 `/gallery/{slug}.jpg`（长边 ≤ 1800 px） |
| `thumbnail_url` | 缩略图静态路径：批量导入为 `/gallery/thumbs/{slug}.webp`，管理员上传为 `/gallery/thumbs/{slug}.jpg`（长边 ≤ 520 px） |
| `width` / `height` | 去 EXIF 旋转后的原始像素尺寸（不是派生图尺寸） |
| `category_id` | 指向 `gallery_categories`（由画面主色归类） |
| `author` / `location` | 作者固定为「未署名」（文件名不含作者）；收藏夹为 `shaft` |
| `year` | 入藏年份（文件 mtime 的本地年份） |
| `palette` | JSONB 数组：对派生图量化得到的 5 个颜色，`#RRGGBB` |
| `tags` | JSONB 数组：画幅标签、原始格式，组图追加 `组图 2/3`，动图追加 `动图`，长边 ≥ 4000 追加 `高清` |
| `featured` | 是否进入刊头拼贴候选；当前 3 幅 |
| `sort_order` | 策展顺序：各色彩展室按原编号从新到旧排序后，按展室顺序轮流取出一幅组成；管理员新上传的图片取当前最小值 − 1，因此出现在默认排序最前 |
| `created_at` | 原文件 mtime（UTC，用于「最近入藏」） |
| `source_file` | 原图文件名（含扩展名），例如 `スズラン_101167191_p1.png` |
| `source_id` | 从 `_{数字}` / `_{数字}_p{页码}` 解析的原编号，可空 |
| `source_page` / `source_pages` | 同一编号组图中的第几幅 / 共几幅（取该组最大页码） |
| `file_size` | 原图字节数 |
| `file_format` | 按文件头识别的原始格式：JPEG / PNG / GIF / WEBP（不盲信扩展名） |

索引：分类、发布时间、策展顺序与 `featured` 部分索引。实体位于 `backend/src/main/java/com/lunarsea/gallery/`，`palette` 与 `tags` 以 `@JdbcTypeCode(SqlTypes.JSON)` 映射为 `List<String>`。

### 色彩分室规则

每幅图在导入时取一张 128×128 的分析缩略图（透明区域合成到暖纸白），在 RGB → HSV 后只统计 `S > 0.15 && V > 0.12` 的像素，以 `S × V` 为权重做色相直方图：

- **墨白 `mono`**：带色像素占比 `< 0.10` 或平均权重 `< 0.035`（即画面以黑白灰或低饱和为主）。
- **绯红 `crimson`**：色相 `< 15°` 或 `≥ 290°`（红、粉、品红）。
- **琥珀 `amber`**：`15° – 68°`（橙、金、棕）。
- **青绿 `verdant`**：`68° – 198°`（绿、青、蓝绿）。
- **靛蓝 `indigo`**：`198° – 290°`（蓝、蓝紫、紫）。

这是基于真实像素的确定性启发式，不等于题材分类；想换分室只需调整 `scripts/import_local_gallery.py` 中的 `CATEGORY_DEFS` / `HUE_BOUNDS` 后重新生成种子与迁移。

## API

基础路径 `/api/v1/gallery` 公开只读；管理员写操作在 `/api/v1/admin/gallery`，需要 `ADMIN` 角色的 Bearer 会话。两者沿用统一 `ApiResponse` / `PageResponse` 约定。完整字段表见 [API 参考的图片库一节](api.md#图片库)。

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET` | `/api/v1/gallery` | 图片列表；支持 `category`、`orientation`、`keyword`、`featured`、`page`、`size`、`sort` |
| `GET` | `/api/v1/gallery/categories` | 5 个色彩展室及各自藏品数量（按 `sort_order`） |
| `GET` | `/api/v1/gallery/{slug}` | 单幅作品详情（含原文件元数据） |
| `POST` | `/api/v1/admin/gallery` | 管理员上传单张图片（`multipart/form-data`：`file` 必填、`title` 可选；≤ 40MB） |
| `DELETE` | `/api/v1/admin/gallery/{slug}` | 管理员删除藏品（数据库行 + 派生图 + 原图移入回收目录） |

筛选规则：

- `sort`：`curated`（默认，`sort_order, id`）、`latest`（`created_at desc, id desc`）、`title`（`title asc, id asc`）。
- `orientation`：`landscape` / `portrait` / `square`。
- `keyword`：最多 80 字符，忽略大小写，匹配 `title`、`subtitle`、`description`、`sourceFile`、`sourceId`、`author`、`location`（LIKE 通配符会被转义）。
- `page` ≥ 1，`1 ≤ size ≤ 48`，默认 `size=12`。空结果的 `totalPages` 为 0。当前共 981 幅，`size=48` 时共 21 页。
- 未知展室、未知画幅、未知排序、越界分页和超长关键词返回 400；未知 slug 返回 404。错误提示与项目其他模块一致，见 `GlobalExceptionHandler`。

## 管理员图库管理（V13）

### 角色与鉴权

- `V13__add_user_role.sql` 为 `users` 增加 `role VARCHAR(16) NOT NULL DEFAULT 'USER'` 与 CHECK（`USER` / `ADMIN`），并把现有唯一账号 `liyang` 设为 `ADMIN`；之后注册的账号默认都是 `USER`。
- 角色只读地出现在 `UserResponse.role`（`/api/v1/auth/me`、登录 / 注册返回）；资料更新接口不能修改角色。前端 `AccountUser.role`、`auth.isAdmin` 仅在 `mode === 'api'`、非离线演示、`role === 'ADMIN'` 时为真。
- `/api/v1/admin/**` 全部挂在 `AuthInterceptor` 下：缺失 / 过期令牌返回 `401`；已登录但不是 `ADMIN` 返回 `403`，消息「只有管理员可以管理图库」。角色由 `GalleryAdminService.requireAdmin` 再校验一次，不依赖前端隐藏按钮。
- 账号页：管理员会看到「管理员」徽章、侧栏「账号权限：图库管理员」以及「图库管理」导航项（跳转 `/gallery?manage=1`）；普通用户和离线演示账号看不到这些入口。

### 上传添加

`POST /api/v1/admin/gallery`（`multipart/form-data`）：

| 字段 | 说明 |
| --- | --- |
| `file` | 必填，单张 JPG / PNG / GIF / WebP，最大 40MB（`spring.servlet.multipart.max-file-size: 40MB`） |
| `title` | 可选，最长 200 字符；缺省时与批量导入相同，从原文件名解析前缀（`..._{5位以上数字}` 取前缀，否则用文件名主体；纯时间戳 / 哈希命名为「无题」） |

服务端处理（`GalleryAdminService` + `GalleryImageProcessor`）：

1. 按文件头识别格式（不盲信扩展名）；使用 TwelveMonkeys `imageio-webp` 读取 WebP 原图，metadata-extractor 读取 EXIF Orientation 并真正旋转 / 翻转像素（无 EXIF 默认 1）。
2. 生成展示 JPEG（长边 ≤ 1800，quality 0.86，透明区域合成到白底）与缩略 JPEG（长边 ≤ 520，quality 0.78）。JVM 原生不能写 WebP，所以管理员新增的两张派生图是 `.jpg`，原始 `fileFormat` 保持识别结果（JPEG / PNG / GIF / WEBP）；`imageUrl` / `thumbnailUrl` 随之使用 `.jpg`。
3. 以 128 px 分析图计算 5 色调色板和色彩展室（与导入脚本相同的 HSV 色相规则）；动图标记「动图」，长边 ≥ 4000 标记「高清」。
4. 原图以 `CREATE_NEW` 写入 `app.gallery.source-dir`；若同名文件已存在，自动加 `-{slug 后 6 位}` 等后缀。展示 / 缩略图写入 `app.gallery.public-dir` 与 `thumbs/`。数据库写入全部原文件元数据，`author=未署名`、`location=shaft`、`createdAt=now`、`featured=false`、`sortOrder=当前最小值-1`。
5. 任一步失败时回滚事务并清理本次已写入的文件；成功返回 `201` 与完整 `GalleryImage`（含新 `slug` 和 `/gallery/upload-xxx.jpg` 路径）。空文件 / 非图片返回 `400`，超过 40MB 返回 `413`。

前端管理员条：「添加图片」打开多选文件对话框，客户端按 MIME / 扩展名预筛，逐张串行调用上传接口（显示 `uploadDone/uploadTotal` 与当前文件名），每张超过 40MB 会直接跳过并列出原因；全部结束后刷新第一页与展室计数（如当前有筛选会回到全部藏品 · 策展顺序，方便立即看到置顶新图），并显示「已添加 N 幅图片」或逐条失败信息。输入框也接受 `.jpg/.jpeg/.png/.gif/.webp`，最终由服务端校验内容。

### 删除

`DELETE /api/v1/admin/gallery/{slug}`（管理员 Bearer）：

1. 按 slug 查库（不存在 404），删除数据库行并 flush；展室计数与列表立即更新。
2. 删除 `imageUrl` / `thumbnailUrl` 指向的本地静态文件（只处理 `/gallery/` 开头且规范化后仍位于 `GALLERY_PUBLIC_DIR` 内的路径，拒绝 `..` / 反斜杠）。外链 URL 不会被动到。
3. 把 `sourceFile` 从 `GALLERY_SOURCE_DIR` 移到 `GALLERY_TRASH_DIR/{epochMillis}-{8位随机}/{原文件名}`（先尝试 `Files.move`，跨卷时 copy + delete）；原图不存在也不阻塞删除。回收文件可人工移回源目录后重新导入；没有自动「回收站 UI」。
4. 成功后返回 `data:null`。前端从管理模式卡片右上角删除按钮触发，确认框说明「原图会移入回收目录，不会立即永久删除」，确认后刷新图库与计数并提示「已删除《标题》」；`Esc` / 点击遮罩是取消，删除中禁用按钮。

配置（`application.yml` 的 `app.gallery.*`，可用环境变量覆盖）：`GALLERY_SOURCE_DIR`（默认 `C:/Users/liyang/Pictures/shaft`）、`GALLERY_PUBLIC_DIR`（默认 `C:/Users/liyang/Desktop/lunar-sea/frontend/public/gallery`）、`GALLERY_TRASH_DIR`（默认 `C:/Users/liyang/Desktop/lunar-sea/.cache/gallery-trash`）。这是本地单机部署的写入模型：后端直接写本机文件夹；如改 Docker / 多机部署，需要把这三个目录挂到后端，并确保前端静态服务器能看到 `GALLERY_PUBLIC_DIR` 的新文件（或改成对象存储上传）。

## 前端实现

| 文件 | 职责 |
| --- | --- |
| `frontend/src/types/gallery.ts` | 分类、图片、筛选类型；包含 `thumbnailUrl`、`sourceFile`、`sourceId`、`sourcePage(s)`、`fileSize`、`fileFormat` |
| `frontend/src/api/gallery.ts` | 三个 API 方法与离线 mock 降级、mock 过滤排序分页 |
| `frontend/src/api/galleryAdmin.ts` | 管理员上传（FormData）与删除接口（带 120s / 30s 超时，Bearer 由全局 axios 拦截器附加） |
| `frontend/src/views/GalleryView.vue` | 刊头、色彩展室索引、搜索/画幅/排序工具栏、结果条、骨架屏、空/错状态、加载更多、自动加载观察器、灯箱状态 |
| `frontend/src/components/GalleryMasonry.vue` | 用 `ResizeObserver` 测量每张卡真实高度，以 `grid-row-end: span n` 实现保留长宽比的紧凑瀑布流；卡片用缩略图；`manage` 模式渲染右上角删除按钮并 emit `delete` |
| `frontend/src/components/GalleryLightbox.vue` | `Teleport` 到 `body` 的灯箱：展示图切换、真实档案、取色、保存展示图、键盘、焦点陷阱和滚动锁 |
| `frontend/src/mocks/gallery.json` | 由种子生成的完整离线索引（981 条，含嵌套 `category` 与派生字段） |
| `frontend/src/router/index.ts` | `/gallery` → `GalleryView`（标题「图片库」） |
| `frontend/src/types/account.ts` / `utils/account.ts` / `stores/auth.ts` | `AccountRole`、`AccountUser.role` 归一化与 `auth.isAdmin` 计算属性（API 模式 + 非演示 + ADMIN） |
| `frontend/src/views/AccountView.vue` | 管理员徽章、「图库管理」入口（`/gallery?manage=1`）与「账号权限：图库管理员」 |

状态流：筛选与排序同步到 URL 查询参数（`category`、`orientation`、`keyword`、`sort`）；`filterKey` 变化时重新加载第一组并关闭灯箱。`keywordInput` 与 URL 中的 `keyword` 双向同步，输入先防抖。图片每页 48 幅；追加后把观察哨兵重新挂到「继续浏览」按钮上。所有列表与分类的 API 失败（网络错误或 5xx）都会回退到 `mocks/gallery.json`，并让 `appStore.demoMode` 生效。管理员操作（上传 / 删除）成功后，前端清掉分类缓存，`loadFirst()` 重新拉第一页与展室计数；上传时若有筛选会重置到全部藏品 · 策展顺序，确保新图置顶可见。管理员轮询 / 查询 URL 的 `manage=1` 会自动打开管理模式（仅 `auth.isAdmin` 为真时生效；匿名与普通用户带此参数也不会有任何管理控件）。

### 视觉说明

- 沿用月海浅色、克制的界面语言，但把图库做成一面**轻量的私人画墙**：衬线刊头、错落相纸拼贴、色彩展室卡片、低干扰的紧凑瀑布流与暗场灯箱。
- 卡片不再需要厚重边框：图片圆角、柔和阴影、悬停轻抬；标题与元信息足够小，让画面本身成为主角。相册密度在桌面为 5 列、手机 390 px 宽度为 2 列。
- 灯箱左侧是暗场「画框」，右侧是白底藏品档案。原始画幅、格式、大小、入藏年份与组图页码全部来自真实文件元数据。
- 管理员条沿用蓝 / 白的克制配色：管理员徽章为深靛蓝胶囊、「添加图片」是主操作按钮、「管理图片 / 退出管理」在激活时变为红色描边提示；管理模式卡片右上角为白色胶囊删除按钮（手机仅显示图标），确认框为白底圆角 + 红色危险按钮。后端角色不匹配时前端永远不渲染这些节点。
- 画幅与色系都有文字标签，不只靠颜色/形状区分；所有装饰均有 `aria-hidden`；动效遵守全站的 `prefers-reduced-motion` 与「减少动效」账号偏好。

## 内容与素材生产

初始数据源是 [`database/seed/gallery.json`](../database/seed/gallery.json)（约 0.9 MB）。它由 [`scripts/import_local_gallery.py`](../scripts/import_local_gallery.py) 从本地图库扫描生成，再由 [`scripts/generate_gallery_assets.py`](../scripts/generate_gallery_assets.py) 生成 `V12__import_local_gallery.sql` 与 `frontend/src/mocks/gallery.json`。原图保留在 `C:\Users\liyang\Pictures\shaft`，仓库里保存批量导入的派生 WebP；管理员运行期新增的是原图 + JPEG 派生图：

| 位置 | 内容 | 当前体积 |
| --- | --- | --- |
| `frontend/public/gallery/{slug}.webp` | 灯箱展示图：长边 ≤ 1800 px，WebP quality 82 | 981 张，约 142.7 MB |
| `frontend/public/gallery/thumbs/{slug}.webp` | 瀑布流缩略图：长边 ≤ 520 px，WebP quality 74 | 981 张，约 22.5 MB |
| `frontend/public/gallery/upload-*.jpg` / `thumbs/upload-*.jpg` | 管理员上传产生的 JPEG 派生图（仅运行期出现；删除时一并移除） | 按管理员实际上传数量 |
| `.cache/gallery-build/features.json` | 缓存：每张图的宽高、调色板、色相权重、原文件 mtime / 大小，用于增量重跑 | 已忽略 |

工作流（在仓库根目录执行）：

```powershell
# 重新扫描图库，增量生成缺失/过期的派生图与 seed（默认源目录可用 --source 或 GALLERY_SOURCE_DIR 覆盖）
python scripts/import_local_gallery.py

# 从 seed 重新生成 V12 迁移与前端 mock（同时校验派生图都存在）
python scripts/generate_gallery_assets.py
```

- 默认源目录：`C:\Users\liyang\Pictures\shaft`；当前扫描到 981 个图片文件（扩展名 656 jpg / 1 jpeg / 323 png / 1 gif；按文件头识别实为 JPEG 647、PNG 332、GIF 1、WEBP 1），合计约 2.63 GB。
- 标题解析规则：`^(前缀)_(5位以上数字)(?:_p(页码))?$`；带 `_pN` 的连同后缀构造成组图。未匹配的 133 个文件保留原文件名主体作为标题（纯时间戳 / 哈希 / `img-...` 文件名显示「无题」），slug 用文件名 SHA-1 前 10 位。
- 所有派生图由 Pillow 批量生成：先按 EXIF 旋转，保留透明通道（全不透明的 RGBA 降为 RGB），GIF 取首帧（标记「动图」），产出展示图、缩略图、5 色量化调色板与色相直方图。脚本使用线程池（Pillow 的编码/缩放释放 GIL；也避免 Windows 受限环境下多进程管道不可用的问题）。首次全量约 3–4 分钟，之后按 `.cache/gallery-build/features.json` 的 mtime / 大小增量跳过；`--force` 可强制重做，`--no-assets` 仅从缓存重建 seed。
- 精选 `FEATURED_FILES` 在导入脚本中固定为 `风景_108539003.png`（竖幅）、`空へ_5290131.jpg`（横幅）、`Summer Night_119301060.png`（方图），均来自该本地收藏。
- 旧版 `scripts/generate_gallery_art.py` 与 `scripts/gallery_art/` 只为历史 V10 占位展保留，不再参与当前内容生产；`V9` / `V10` 已发布，不要改写它们。`V12` 已执行，`V13` 是用户角色；之后结构性迁移从 V14+ 新建（不要覆盖已应用的迁移，否则 Flyway 校验和会报错）。运行期管理员上传 / 删除直接改数据库与磁盘，不会回写 `database/seed/gallery.json` 或迁移；如要重新运行导入脚本，它只重算初始种子，不会识别管理员删改历史，请先用 pg_dump 备份或另建新种子。

## 测试与验证

- 后端 `GalleryIntegrationTest`（5 个测试，嵌入式 PostgreSQL 14.25 + 随机端口真实 HTTP）覆盖：Flyway 建表与 V12 种子（5 个色彩展室、345/156/49/220/211、共 981 幅、21 页）、策展分页首末页、展室 / 画幅 / 原标题 / 原文件名 / 原编号筛选、精选 3 幅、`latest` 与 `title` 排序、详情中的新文件元数据、参数错误 400 与缺失 404、统一响应包裹与内容类型。运行：`mvn -q -Dtest=GalleryIntegrationTest test`（在 `backend` 目录）。
- 前端以 `npm run build`（`vue-tsc -b && vite build`）验证类型与生产构建。
- 后端 `GalleryAdminIntegrationTest`（3 个测试，独立嵌入式库 + 临时存储目录）覆盖：新注册账号默认 `USER` 且匿名 401 / 普通用户 403；数据库提权后 `/auth/me` 返回 `ADMIN`；真实 multipart PNG（1200×2400）上传 201、`/api/v1/gallery` 置顶且总数 982、绯红 346、展示 900×1800 / 缩略 260×520 原图保留；删除后详情 404、数据库 / 派生图移除、原图完整移入回收目录、总数 / 绯红恢复 981 / 345；空文件与非图片 400；真实 WebP 原图上传成功并正确生成 `.jpg` 派生图。全量 `mvn test` 为 33 个测试（内容 7 + 账号 7 + 图库 5 + 图库管理 3 + 播放 4 + 阅读 4 + 媒体资源管理 3）。
- 浏览器自动冒烟（Playwright + 本机 Chrome）覆盖公开页：桌面 1440×1000 首次 48 幅、5 列无横向溢出、滚动到底自动追加至 96 幅并显示进度、琥珀展室 156 幅、琥珀 + 方图 9 幅、清空筛选、关键词 `1709094406581.gif` 命中唯一动图、灯箱标题/档案/取色/方向键/`Home` `End`/`Esc` 与焦点归还、手机 390×844 两列无溢出与灯箱；全程无 console error、无 4xx/5xx 请求。
- 管理员浏览器实测（真实 V13 后端 + 临时管理员会话；测试后临时用户 / 会话 / 测试图片 / 回收文件已全部清理）：账号页显示「管理员」徽章与「图库管理」入口；`?manage=1` 自动进入管理模式；真实 PNG 上传后 981→982、新图置顶、灯箱显示「由管理员上传」/ PNG 38KB / 900×1350，保存链接为 `.jpg`；卡片删除确认后 982→981、数据库 404、磁盘派生图消失、原图字节完整移入回收目录；退出管理模式删除按钮 0、重新进入恢复 48；390×844 管理条高度 120.6 px 无横向溢出、两列 + 圆形删除按钮；匿名与普通 `USER` 页面上管理条 / 删除按钮均为 0，普通用户调用上传 / 删除 API 均 403；无 console error。

## 边界与后续

- 公开图库只读；管理员可上传 / 删除，但暂不提供在线编辑标题 / 改色系 / 更换封面 / 批量删除 / 回收站恢复 UI / 多管理员授权界面（角色可手工在数据库设置）；`user_favorites` 仍只用于故事收藏。
- 图片以静态文件托管在 `frontend/public/gallery/`（批量导入为 WebP；管理员上传为 JPEG，因为 JVM 无 WebP 编码器）；若要接入对象存储 / CDN，需要同时调整导入脚本与管理员上传写入目标，前端不依赖固定域名。
- 原始高分辨率文件（部分 4000–8800 px、数 MB 至近 30 MB）没有被复制进仓库；灯箱的「保存展示图」保存的是长边 1800 px 的派生展示图（WebP 或管理员上传的 JPEG）。原图仍在源目录中（管理员删除时移入回收目录，可人工恢复）。
- 作者信息无法从现有文件名可靠推断，所以统一标为「未署名」；标题是文件名前缀而不是人工整理的图题，后续可在 seed / 数据库里补录。色彩展室是像素启发式而非题材策展，且不包含任何内容安全过滤。
