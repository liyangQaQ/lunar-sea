# 管理员资源管理（电影 / 电视剧 / 番剧 / 小说）

月海的媒体资源分两层：公开的播放 / 阅读接口只读；所有写入都在 `/api/v1/admin/**` 之下，需要 `ADMIN` 角色的 Bearer 会话。当前数据库里唯一现有账号 `liyang` 由 V13 迁移设为管理员，普通注册账号都是 `USER`。前端入口是账号主页「资源管理」或直接访问 `/admin/resources`。

## 入口与界面

- `/admin/resources`（`AdminResourcesView.vue`）：一页两张卡片。
  - **01 / VIDEO 添加影视资源**：电影 / 电视剧 / 番剧三选一；标题、本机视频文件或剧集文件夹路径（必填）；原名、自定义 slug、年份、评分、导演或监督、地区、状态、语言、主演或声优、制作公司或播出平台、题材多选、推荐语、简介（可选）。提交按钮会显示「正在导入…」，成功后展示新作品标题、集数、片源数、字幕轨数与警告，并提供「去播放」「查看详情」。
  - **02 / NOVEL 添加小说资源**：选择 EPUB / TXT / AZW3 / PDF 文件（≤120MB），点击「导入到阅海」；成功后显示书名、作者、章节数、字数与「去阅读」链接。
- 账号主页侧栏只有 `auth.isAdmin`（API 模式、非演示、`role === 'ADMIN'`）时才显示「图库管理」「资源管理」。
- 路由守卫：`/admin/resources` 标记 `requiresAuth` + `requiresAdmin`；未登录跳到 `/login?redirect=/admin/resources`，已登录的普通用户回到账号主页。前端隐藏只是体验，后端始终校验角色。

## 权限与错误

- `/api/v1/admin/**` 全在 `AuthInterceptor` 保护下；匿名 / 失效令牌 `401`「请先登录」，普通用户 `403`「只有管理员可以管理资源」（`MediaAdminService.requireAdmin` 再校验一次）。
- 参数 / 内容错误返回 `400`（JSON 包裹与全站一致）；作品 slug 已存在返回 `409`；超过上传限制 `413`。
- `spring.servlet.multipart.max-file-size: 128MB`，`max-request-size: 132MB`；图库后台还会单独把单张图片限制在 40MB（`GalleryAdminService` 返回 413），小说由 `MediaAdminService` 限制 120MB。

## 影视资源

### 接口

```http
POST /api/v1/admin/media/videos
Authorization: Bearer <admin-token>
Content-Type: application/json
```

```json
{
  "type": "movie",
  "title": "料理鼠王",
  "originalTitle": "Ratatouille",
  "slug": "ratatouille-2007",
  "tagline": "人人都能烹饪，但只有无畏者才能成为厨师。",
  "summary": "一段简短简介……",
  "releaseYear": 2007,
  "region": "美国",
  "creator": "布拉德·伯德",
  "status": "completed",
  "rating": 8.7,
  "genres": ["family", "comedy", "adventure", "healing"],
  "metadata": { "language": "英语", "cast": "帕顿·奥斯瓦尔特 / 卢·罗马诺 / 伊安·霍姆" },
  "sourcePath": "D:\\电影\\[料理鼠王]...\\Ratatouille.2007...x264-Le.mkv"
}
```

| 字段 | 说明 |
| --- | --- |
| `type` | 必填，`movie` / `tv` / `anime` |
| `title` | 必填，≤200 字符 |
| `sourcePath` | 必填，本机绝对路径。`movie` 必须是**单个视频文件**；`tv` / `anime` 必须是**剧集文件夹** |
| `slug` | 可选，`^[a-z0-9][a-z0-9-]{1,158}$`；留空时从 ASCII 标题派生，否则 `{type}-local-{10位随机}` |
| `releaseYear` | 可选，1800–2200 |
| `status` | 可选：`completed` / `ongoing` / `upcoming`；电影默认 `completed`，剧集默认 `ongoing` |
| `rating` | 可选，0–10，数据库一位小数；不传默认 0，`rating_count` 始终 0 |
| `genres` | 可选，题材 slug 数组（见 `/api/v1/meta/genres`）；未知 slug 返回 400 |
| `metadata` | 可选；前端会按类型填 `language`、`cast` 或 `voiceCast`、`studio` 或 `network`；服务端再写入实际 `runtimeMinutes`（电影）或 `episodes` / `episodeMinutes`（剧集） |
| `originalTitle` / `tagline` / `summary` / `region` / `creator` | 可选文本；`summary` 为空自动生成「来自本地媒体库的…资源《标题》。」 |

成功返回 `201`：

```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "slug": "ratatouille-2007",
    "title": "料理鼠王",
    "type": "movie",
    "episodeCount": 1,
    "videoCount": 1,
    "subtitleCount": 3,
    "warnings": []
  },
  "timestamp": "2026-12-26T09:04:53Z"
}
```

请求在服务端**同步**完成：接口返回时已可公开访问 `/api/v1/works/{slug}`、`/api/v1/works/{slug}/playback` 与 `/watch/{slug}`。4K 源文件较大时可能需要几分钟（见「性能与注意」）。

### 扫描与剧集识别

- 视频扩展名：`.mkv .mp4 .m4v .mov .webm .ts .m2ts .avi`；名字以 `.qkdownloading` 结尾的未完成下载会被忽略，并在 `warnings` 里提示忽略数量。
- 电影：接受单文件；同目录的全部 `.srt/.ass/.ssa/.vtt` 作为该电影的字幕候选。
- 电视剧 / 番剧：递归扫描文件夹（最多 5 层），优先识别：
  1. `SxxEyy` / `SxxEPyy`（如 `Ipartment.S05E01...`、`Fog.Hill...S01E01...`）
  2. `第 N 集 / 话 / 期`
  3. `E01` / `EP01`
  4. 其余文件按文件名排序自动编为第 1、2… 集
- 同一 `(season, episode)` 有多个文件时保留体积最大的一个；最终按季、集排序入库。只扫到 2 集时就是「已收录 2 集」，不会伪造缺失的集数；`warnings` 会列出跳过的未完成文件。当前 `PlayView` 以 `episodeNumber` 导航且显示「话」，对多季同名集号暂未做独立季切换 UI（本次接入的《爱情公寓 第五季》单独一季 S05，不受影响）。

### ffmpeg 处理（`MediaTranscoder`）

1. `ffmpeg -hide_banner -i <source>` 解析时长、首个视频流编码 / 宽高、所有音轨。音轨选择：优先中文（`chi/zho/cmn/yue/zh`）；同语言类别下优先默认音轨；条件相同则优先可直接复制的 AAC；否则取第一条音频。
2. 转封装命令（不重新编码视频）：

   ```text
   ffmpeg -hide_banner -loglevel error -y -i <source>
     -map 0:v:0 -map 0:<audioStreamIndex>
     -dn -sn -map_chapters -1 -c:v copy
     [-tag:v hvc1 | -tag:v avc1]
     [-c:a copy] 或 [-c:a aac -b:a 192k -ac 2]
     -movflags +faststart -metadata title=<标题> <target.mp4>
   ```

   H.265/HEVC 源打 `hvc1` 标签，H.264 打 `avc1`；视频码流原样保留。AAC 音轨直接复制（例如 4K 电视剧 / 番剧自带的 AAC），DTS / AC3 / TrueHD 等转 AAC 192k 双声道（例如两部 BluRay 电影）。源文件不被修改。
3. 封面 / 缩略图：从源视频 25% 处（短片段自动取 1/3 处）抽帧。竖版封面 `scale=480:720:force_original_aspect_ratio=increase,crop=480:720`；剧集缩略图 `scale=640:360:...pad=640:360`。生成失败只记入 `warnings`，不阻塞入库（前端用占位图）。
4. 字幕：电影取同目录全部字幕；剧集取与视频文件名同前缀的字幕。按文件名识别标签：`chs&eng` / `双语` → `简英双语`（`zh-en`）、`chs` / `zh-hans` / `简体` → `简体中文`（`zh-Hans`，默认）、`cht` / `zh-hant` / `繁体` → `繁体中文`（`zh-Hant`）、`eng` / `en` / `english` → `English`（`en`），其余为「原字幕」（`und`）。自动识别 BOM（UTF-16LE/BE、UTF-8）与无 BOM 的 UTF-8 / GB18030，统一写成 UTF-8 副本；扩展名 / 格式保留 `srt/ass/ssa/vtt`。
5. 字幕运行时仍由 `SubtitleConverter.toWebVtt` 转换：双语 ASS 只取 `*_CH` / `Comment` 样式；**新增回退**——当文件完全没有中文样式（如《海底总动员》的单语 `Default` ASS）时，保留全部 `Dialogue`，不再生成空字幕轨。

### 派生文件布局

所有路径相对 `app.media.root`（默认 `E:/lunar-sea-media`，环境变量 `MEDIA_ROOT`）：

| 相对路径 | 内容 |
| --- | --- |
| `library/{movie|tv|anime}/{slug}/s{season2}e{ep2}/video.mp4` | 可播放 faststart MP4；`episode_videos.file_path` 即此相对路径 |
| `covers/{slug}.jpg` | 480×720 竖版封面；`works.cover_url = /api/v1/playback/work-cover/{slug}` |
| `thumbnails/{slug}/s{season2}e{ep2}.jpg` | 640×360 剧集缩略图；`work_episodes.thumbnail_url = /api/v1/playback/episodes/{slug}/{season}/{episode}/thumbnail` |
| `subtitles/{slug}/s{season2}e{ep2}.{language}.{ext}` | UTF-8 外挂字幕；`episode_subtitles.file_path` 即此相对路径 |
| `novel-uploads/{uuid}/{原文件名}` | 管理员上传的小说原件（保留，供追溯 / 重建；不进入公开 API） |

`MediaStorage` 仍只接受位于 `MEDIA_ROOT` 内、规范后不越界的相对路径；公开响应不暴露原始路径。

### 新增只读图片端点

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET` | `/api/v1/playback/work-cover/{slug}` | 新导入作品的封面 JPEG（`covers/{slug}.jpg`）；作品不存在 / 文件缺失 404 |
| `GET` | `/api/v1/playback/episodes/{slug}/{season}/{episode}/thumbnail` | 剧集缩略图 JPEG，要求作品与该集存在 |

两者返回 `Cache-Control: public, max-age=604800`。原有 Makeine 仍使用静态 `/posters/makeine.jpg` 与 `/media/makeine/ep*.jpg`，不受影响。

## 小说资源

```http
POST /api/v1/admin/media/novels
Authorization: Bearer <admin-token>
Content-Type: multipart/form-data

file=@D:\小说\某本书.epub
```

- 支持 `.epub`、`.txt`、`.azw3`、`.pdf`，单文件 ≤120MB（超过 413）。扩展名不符 400。
- 流程：保存到 `MEDIA_ROOT/novel-uploads/{uuid}/{filename}` → 调用 `python scripts/import_novels.py --source <该目录> --match <filename> --media-root <MEDIA_ROOT> --dsn <NOVEL_DSN> --report <report.json>` → 从报告取 slug → 返回新书。
- 复用导入器全部能力：EPUB 书脊 / 目录切章、EPUB 封面、TXT 规则章节、AZW3 转 EPUB、PDF 书签；封面写入 `E:/lunar-sea-media/books/covers/{slug}.jpg`，EPUB 插图写入 `media/books/illustrations/{slug}/`，正文写入 `books` / `book_chapters`（幂等 upsert：同一 slug 再次上传会更新该书）。无需重新执行全量导入。
- 依赖环境：`NOVEL_PYTHON` 指向的 Python 需要能导入 `scripts/requirements-reading.txt` 的全部包；本机配置 `NOVEL_PYTHONPATH` 指向此前已安装依赖的 `.cache/pydeps`。若环境缺失，接口返回 500 / 400 并提示检查 `NOVEL_PYTHON` / `NOVEL_PYTHONPATH` / `APP_SCRIPTS_DIR`。导入器子进程有 120MB 上限与后台运行时间，页面显示「正在解析并导入」。
- 成功返回 `201`：`{ slug, title, author, chapterCount, characterCount, readingMinutes, sourceFormat }`。之后 `/books` 目录、`/books/{slug}` 详情、`/read/{slug}/{chapter}` 立即可用；`created_at` 等字段由导入器写入，新书排在书架「全部」中的靠后位置，可按书名 / 作者搜索。

## 本次实际接入的片源

| 类型 | 标题 | slug | 原始路径 | 入库结果 |
| --- | --- | --- | --- | --- |
| 电影 | 料理鼠王 | `ratatouille-2007` | `D:\电影\[料理鼠王].Ratatouille.2007...x264-Le.mkv` | 1 集；`1080P H.264`（1920×800，111 分钟）；字幕 简体中文（默认）/ 简英双语 / English；封面 `covers/ratatouille-2007.jpg` |
| 电影 | 海底总动员 | `finding-nemo-2003` | `D:\电影\[海底总动员].Finding.Nemo.2003...x264-Le.mkv` | 1 集；`1080P H.264`（1920×1080，101 分钟）；字幕 简体中文（默认，ASS 单语） |
| 电视剧 | 爱情公寓 第五季 | `ipartment-season-5` | `D:\电视剧\爱情公寓 第五季 (2020) 4K 高码` | S05E01、S05E02（4K HEVC，AAC 音轨复制）；E05 / E07 的 `.qkdownloading` 被忽略；状态 ongoing |
| 番剧 | 雾山五行 | `fog-hill-of-five-elements` | `E:\番剧\雾山五行 2季全 4K` | S01E01–S01E03（4K HEVC 10-bit，AAC 音轨复制）；S02E04–E07 的 `.qkdownloading` 被忽略；状态 ongoing |
| 番剧 | 败犬女主太多了！ | `makeine-too-many-losing-heroines` | `E:\番剧\败犬女主\...` | 既有 12 话 1080P HEVC + 简繁字幕记录，媒体根迁移到 E 后继续有效 |

## 性能与注意

- 视频是**复制**不是转码，输出体积与原视频码流近似。本机 D → E 的 1080P H.264 电影（约 14GB 源、其中多条无损音轨与 PGS 字幕）初次实测约 4–6 分钟（主要是音轨转 AAC 与写入 E 盘）；4K HEVC 复用 AAC 音轨时明显更快（约 1–2 分钟 / 集，取决于磁盘与文件大小）。期间后端请求线程保持占用，属同步导入；请保持页面打开，不要重复提交同一 slug。
- 磁盘：E 盘 476.9GB，复制旧媒体根 5.57GB 后，再新增本机影视派生（约 55GB）仍剩余约 79GB。原 D 盘副本未删，可手动清理。
- 交互：只支持「添加 + 播放 / 阅读」，暂未提供在线编辑元数据、删除影视 / 小说、批量导入进度条（浏览器刷新后需重试）、多季切换 UI、片源转码队列、封面替换、对白字幕字体选择、种子上传等；管理员资源页的说明文字与错误信息会给出可操作的失败原因。
- 安全：`/admin/resources` 及 `/api/v1/admin/media/**` 都只允许 `ADMIN`；`sourcePath` 是管理员在本机服务器输入的路径，服务端会验证存在与类型，但不会上传或向公开接口暴露完整路径。不要在多用户 / 云部署中开放此本地路径导入能力，除非再增加路径白名单与沙箱。
- 测试：`MediaAdminIntegrationTest` 3 个测试（嵌入式 PostgreSQL + 随机端口 + 临时媒体根）覆盖 401 / 403 / 400 校验、真实 multipart 小说上传、真实 ffmpeg 电影 / 电视剧导入（测试用内嵌 14KB MP4 夹具）：电影 1 集 / 3 条字幕（含 UTF-16 简英与 SRT / ASS）、电视剧 2 集并忽略 `.qkdownloading`、封面与缩略图端点 JPEG、视频 Range 206、播放列表不泄露源头路径、小说章节 / 封面与书架可见。全量 `mvn test` 33 / 33 通过，`npm run build` 通过。
