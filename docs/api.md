# API 参考

基础路径：`/api/v1`  
默认端口：`8080`  
编码：UTF-8，响应类型 `application/json`

## 通用约定

### 成功响应

```json
{
  "code": 0,
  "message": "ok",
  "data": {},
  "timestamp": "2026-12-21T09:00:00Z"
}
```

### 失败响应

HTTP 状态码与 `code` 保持一致，`data` 为 `null`。

```json
{
  "code": 400,
  "message": "不支持的内容类型: podcast",
  "data": null,
  "timestamp": "2026-12-21T09:00:00Z"
}
```

| HTTP 状态 | 触发场景 |
| --- | --- |
| 400 | 未知的 `type` / `status` / `sort`，页码或分页大小越界，关键词过长，年份超出 1800–2200 |
| 404 | `slug` 对应的作品不存在 |
| 500 | 未捕获的服务端异常；响应不包含堆栈 |

### 分页对象

```json
{
  "items": [],
  "total": 30,
  "page": 1,
  "size": 12,
  "totalPages": 3
}
```

- `page` 从 1 开始。
- 空结果时 `total` 为 0，`totalPages` 为 0。
- `size` 默认 12，最大 48。

### 内容字段

`WorkCard`（用于列表、首页、推荐）：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `id` | number | 作品 ID |
| `slug` | string | URL 标识，例如 `letters-from-the-tide` |
| `type` | string | `movie` / `novel` / `anime` / `tv` |
| `typeLabel` | string | `电影` / `小说` / `番剧` / `电视剧` |
| `title` | string | 中文标题 |
| `originalTitle` | string | 原名 / 英文标题 |
| `tagline` | string | 一句话文案 |
| `summary` | string | 简介 |
| `coverUrl` | string | 封面地址；种子数据为前端静态路径 `/posters/{slug}.svg` |
| `releaseYear` | number | 年份 |
| `status` | string | `completed` / `ongoing` / `upcoming` |
| `statusLabel` | string | 面向媒介的状态文案，见下表 |
| `rating` | number | 0–10，一位小数 |
| `ratingCount` | number | 评分人数 |
| `creator` | string | 电影/电视剧=导演；小说=作者；番剧=监督 |
| `region` | string | 地区 |
| `genres` | array | `[{ "slug": "drama", "name": "剧情" }]`，按题材 ID 升序 |
| `featured` | boolean | 是否编辑精选 |
| `createdAt` | string | 入库时间（ISO-8601 UTC） |

`statusLabel`：

| 媒介 | completed | ongoing | upcoming |
| --- | --- | --- | --- |
| movie | 已上映 | 上映中 | 待映 |
| novel | 已完结 | 连载中 | 即将上线 |
| anime | 已完结 | 放送中 | 即将开播 |
| tv | 已完结 | 更新中 | 即将开播 |

`WorkDetail` 在上表基础上增加：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `metadata` | object | 各媒介扩展信息；值的类型为 string 或 number |

`metadata` 常见键：

- 电影：`runtimeMinutes`、`director`、`cast`、`language`
- 电视剧：`episodes`、`episodeMinutes`、`director`、`cast`、`network`、`language`
- 小说：`wordCount`、`chapters`、`serialization`、`publisher`
- 番剧：`episodes`、`studio`、`season`、`director`、`voiceCast`

> JSONB 不保证键顺序。前端详情页会按媒介的展示顺序重新排列已知键，未知键排在后面。

---

## GET /api/v1/home

首页聚合数据。

| 查询参数 | 默认值 | 说明 |
| --- | --- | --- |
| `limit` | `6` | 1–12；控制精选数量，以及最新入库上限（`min(limit, 8)`） |

返回：

```json
{
  "featured": [],
  "ranking": [],
  "latest": [],
  "categories": [
    { "type": "movie", "label": "电影", "englishLabel": "FILM", "total": 6 },
    { "type": "novel", "label": "小说", "englishLabel": "NOVEL", "total": 6 },
    { "type": "anime", "label": "番剧", "englishLabel": "ANIME", "total": 6 },
    { "type": "tv", "label": "电视剧", "englishLabel": "TV SERIES", "total": 6 }
  ]
}
```

- `featured`：`featured = true` 的作品，按 ID 升序，最多 `limit` 条。首条用于首页主推。
- `ranking`：全站评分前 5，按 `rating` 降序、`ratingCount` 降序。
- `latest`：按 `createdAt` 降序、`id` 降序，最多 `min(limit, 8)` 条。
- `categories`：固定按 movie / novel / anime / tv 顺序返回，各项 `total` 为对应类型作品数。

## GET /api/v1/works

内容列表。所有条件可选，查询参数如下：

| 参数 | 类型 | 默认 | 说明 |
| --- | --- | --- | --- |
| `type` | string | — | 媒介类型 |
| `excludeType` | string | — | 排除指定媒介类型；例如 `excludeType=novel` 可只返回导航频道中的作品 |
| `genre` | string | — | 题材 slug；作品需包含该题材 |
| `year` | int | — | 精确匹配发行年份 |
| `keyword` | string | — | 对 `title`、`originalTitle`、`creator` 做不区分大小写的包含匹配；最长 80 字符 |
| `status` | string | — | 内容状态 |
| `featured` | boolean | — | 筛选精选 |
| `page` | int | `1` | 必须 ≥ 1 |
| `size` | int | `12` | 1–48 |
| `sort` | string | `latest` | 见下表 |

排序：

| `sort` | 行为 |
| --- | --- |
| `latest` | `createdAt` 降序，`id` 降序 |
| `rating` | `rating` 降序，`ratingCount` 降序 |
| `year` | `releaseYear` 降序，`id` 降序 |
| `title` | `title` 升序 |

示例：

```bash
curl "http://localhost:8080/api/v1/works?type=anime&genre=healing&size=1&sort=rating"
```

```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "items": [
      {
        "id": 17,
        "slug": "cat-and-old-bookshop",
        "type": "anime",
        "typeLabel": "番剧",
        "title": "猫与旧书店",
        "originalTitle": "The Cat and the Old Bookshop",
        "tagline": "书会等人，猫也是。",
        "summary": "旧书店的老板去世后，店里只剩下一只不肯离开的三花猫和一本永远翻不到最后一页的账本。新来的临时店员发现，每卖出一本书，账本上就会多出一行猫爪印。",
        "coverUrl": "/posters/cat-and-old-bookshop.svg",
        "releaseYear": 2025,
        "status": "completed",
        "statusLabel": "已完结",
        "rating": 9.0,
        "ratingCount": 61340,
        "creator": "山田澪",
        "region": "日本",
        "genres": [
          { "slug": "healing", "name": "治愈" },
          { "slug": "slice-of-life", "name": "日常" }
        ],
        "featured": true,
        "createdAt": "2026-09-03T12:00:00Z"
      }
    ],
    "total": 2,
    "page": 1,
    "size": 1,
    "totalPages": 2
  },
  "timestamp": "2026-12-21T09:00:00Z"
}
```

> 字段顺序由后端序列化决定，客户端应按字段名解析。

## GET /api/v1/works/{slug}

按 `slug` 返回作品详情。

```bash
curl http://localhost:8080/api/v1/works/letters-from-the-tide
```

```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "id": 1,
    "slug": "letters-from-the-tide",
    "type": "movie",
    "typeLabel": "电影",
    "title": "潮汐来信",
    "originalTitle": "Letters from the Tide",
    "tagline": "海把没说完的话，还给了岸。",
    "summary": "灯塔看守人的女儿在退潮后的礁石间捡到一封没有邮戳的信。信里写着一个尚未发生的夏天，而落款，是她自己。",
    "coverUrl": "/posters/letters-from-the-tide.svg",
    "releaseYear": 2025,
    "status": "completed",
    "statusLabel": "已上映",
    "rating": 8.7,
    "ratingCount": 126480,
    "creator": "林知夏",
    "region": "中国大陆",
    "genres": [
      { "slug": "drama", "name": "剧情" },
      { "slug": "romance", "name": "爱情" }
    ],
    "featured": true,
    "metadata": {
      "runtimeMinutes": 118,
      "director": "林知夏",
      "cast": "周青 / 陈野 / 许照",
      "language": "汉语普通话"
    },
    "createdAt": "2026-12-18T10:00:00Z"
  },
  "timestamp": "2026-12-21T09:00:00Z"
}
```

找不到时：

```json
{
  "code": 404,
  "message": "没有找到这部作品",
  "data": null,
  "timestamp": "2026-12-21T09:00:00Z"
}
```

## GET /api/v1/works/{slug}/related

返回同媒介、排除当前作品后的高分列表。

| 查询参数 | 默认值 | 说明 |
| --- | --- | --- |
| `limit` | `4` | 1–12 |

排序固定为 `rating` 降序、`ratingCount` 降序。当前 `slug` 不存在时返回 404。

## GET /api/v1/meta/categories

```json
{
  "code": 0,
  "message": "ok",
  "data": [
    { "type": "movie", "label": "电影", "englishLabel": "FILM", "total": 6 },
    { "type": "novel", "label": "小说", "englishLabel": "NOVEL", "total": 6 },
    { "type": "anime", "label": "番剧", "englishLabel": "ANIME", "total": 6 },
    { "type": "tv", "label": "电视剧", "englishLabel": "TV SERIES", "total": 6 }
  ],
  "timestamp": "2026-12-21T09:00:00Z"
}
```

## GET /api/v1/meta/genres

| 查询参数 | 说明 |
| --- | --- |
| `type` | 可选；只返回该媒介作品实际使用到的题材 |

响应节选：

```json
{
  "code": 0,
  "message": "ok",
  "data": [
    { "slug": "fantasy", "name": "奇幻" },
    { "slug": "scifi", "name": "科幻" }
  ],
  "timestamp": "2026-12-21T09:00:00Z"
}
```

未传 `type` 时返回全部 19 个题材。


## GET /actuator/health

Spring Boot Actuator 健康检查，不包裹业务响应结构：

```json
{
  "status": "UP"
}
```

只暴露 `health` 与 `info` 两个端点。Nginx 只代理 `/api/`，不会把 `/actuator` 暴露到前端入口；直接映射 8080 端口的部署方式需要自行限制。

## 账号与会话

账号接口沿用统一响应包裹，错误使用对应 HTTP 状态码：`400` 参数/业务校验失败，`401` 未登录或凭据错误，`409` 邮箱或用户名冲突。

除 `POST /api/v1/auth/register` 与 `POST /api/v1/auth/login` 外，账号接口都需要请求头：

```http
Authorization: Bearer <token>
```

令牌默认 24 小时有效，登录时传入 `"rememberMe": true` 则为 30 天。服务端只保存令牌的 SHA-256 摘要；密码使用 PBKDF2-HMAC-SHA256（随机盐、210,000 次迭代）存储。Web 端在「记住我」开启时把令牌存入 `localStorage`，关闭时存入 `sessionStorage`；两种存储都按浏览器源隔离，切换主机名（`localhost` / `127.0.0.1`）、端口或协议会被视为不同站点。前端会把回环别名统一跳转到 `http://localhost:<端口>`，开发服务器固定 5173，避免无意中换了源；直接调用 API 的客户端不受该跳转影响。

### 用户对象

```json
{
  "id": 1,
  "email": "traveler@example.com",
  "username": "traveler",
  "displayName": "月海旅人",
  "bio": "在故事的潮汐里，打捞另一种人生。",
  "avatarUrl": null,
  "avatarColor": "#2c69e8",
  "preferences": {
    "favoriteTypes": ["movie", "anime"],
    "weeklyDigest": true,
    "releaseAlerts": true,
    "reduceMotion": false,
    "diaryImportEnabled": false
  },
  "role": "USER",
  "createdAt": "2026-12-21T09:00:00Z"
}
```

`role`（V13）是只读字段：`USER` 或 `ADMIN`，新注册账号固定为 `USER`，资料更新不能修改它。当前本地库中唯一现有账号 `liyang` 由 `V13__add_user_role.sql` 设为 `ADMIN`，可管理图库；管理员接口见 [管理员图库管理](#管理员图库管理v13)。`diaryImportEnabled` 默认 `false`，仅管理员账号可开启，用于控制私人日记导入。

### POST /api/v1/auth/register

请求：

```json
{
  "email": "traveler@example.com",
  "username": "traveler",
  "displayName": "月海旅人",
  "password": "lunar1234"
}
```

约束：邮箱合法且唯一；用户名为 3–24 位字母、数字或下划线且唯一；昵称 2–30 个字符；密码 8–72 位。成功返回：

```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "token": "<opaque bearer token>",
    "expiresAt": "2027-01-20T09:00:00Z",
    "user": { "id": 1, "email": "traveler@example.com", "username": "traveler", "displayName": "月海旅人", "bio": "", "avatarUrl": null, "avatarColor": "#2c69e8", "preferences": { "favoriteTypes": [], "weeklyDigest": true, "releaseAlerts": true, "reduceMotion": false, "diaryImportEnabled": false }, "role": "USER", "createdAt": "2026-12-21T09:00:00Z" }
  },
  "timestamp": "2026-12-21T09:00:00Z"
}
```

### POST /api/v1/auth/login

请求（`identifier` 可填邮箱或用户名）：

```json
{
  "identifier": "traveler@example.com",
  "password": "lunar1234",
  "rememberMe": true
}
```

凭据错误返回 `401`，响应 `message` 为「邮箱、用户名或密码不正确」。

### GET /api/v1/auth/me

返回当前用户对象；缺失或失效令牌返回 `401`。

### POST /api/v1/auth/logout

删除当前令牌对应的会话，返回 `data: null`。

### PUT /api/v1/account/profile

整体更新个人资料：

```json
{
  "displayName": "月海旅人",
  "username": "traveler",
  "bio": "在故事的潮汐里，打捞另一种人生。",
  "avatarUrl": "data:image/jpeg;base64,...",
  "avatarColor": "#0e7c86"
}
```

`avatarUrl` 允许 `data:image/(png|jpeg|webp);base64,...`（前端压缩为 256×256）或 `https://` 地址；空字符串或 `null` 会移除头像。`avatarColor` 必须为 `#RRGGBB`。成功返回更新后的用户对象；用户名冲突返回 `409`。

### PUT /api/v1/account/avatar

只更新头像，不会改动昵称、用户名或个人简介：

```json
{
  "avatarUrl": "data:image/jpeg;base64,...",
  "avatarColor": "#0e7c86"
}
```

`avatarUrl` 与 `avatarColor` 的约束和整体更新个人资料一致；`avatarUrl` 为空字符串或 `null` 时移除头像。成功返回更新后的用户对象。

### PUT /api/v1/account/preferences

```json
{
  "preferences": {
    "favoriteTypes": ["movie", "anime"],
    "weeklyDigest": false,
    "releaseAlerts": true,
    "reduceMotion": true,
    "diaryImportEnabled": true
  }
}
```

`favoriteTypes` 只接受 `movie` / `novel` / `anime` / `tv`；布尔项必须为布尔值。`diaryImportEnabled` 默认为 `false`，只影响私人日记导入，不会隐藏已有日记。成功返回更新后的用户对象。

### POST /api/v1/account/password

```json
{
  "currentPassword": "lunar1234",
  "newPassword": "lunar5678"
}
```

校验当前密码与新密码长度（8–72 位）；成功后更新密码哈希并注销除当前令牌外的所有会话。

### GET /api/v1/diary

私人日记列表，仅 `ADMIN` 账号可调用，普通用户与游客分别返回 `403` / `401`。按 `entryDate`、`id` 倒序分页：

```http
GET /api/v1/diary?page=1&size=30
```

返回 `PageResponse`，每项包含 `id`、`entryDate`（`YYYY-MM-DD`）、`title`、`content`、`sourceName`、`createdAt`。每个账号只能读取自己的日记。

### POST /api/v1/diary/import

导入私人日记。需要 `ADMIN` 账号，并且该账号的 `preferences.diaryImportEnabled` 必须为 `true`，否则返回 `403`：

```json
{
  "entries": [
    {
      "entryDate": "2026-12-20",
      "title": "海边散步",
      "content": "今天风很大，沿着海边走了很久。",
      "sourceName": "2026-12-20-海边散步.md"
    }
  ]
}
```

一次最多 500 篇，单篇正文最多 20 万个字符。成功返回 `{"imported":1,"skipped":0,"total":1}`；与当前账号已有日记（日期、标题、正文相同）或同批重复的条目会计入 `skipped`，不会重复写入。

## 本地播放

本组接口服务本机媒体库。音视频与字幕文件不在数据库里，`episode_videos.file_path` / `episode_subtitles.file_path` 是相对于 `app.media.root`（环境变量 `MEDIA_ROOT`，默认 `E:/lunar-sea-media`）的路径，响应不会暴露这些路径。当前可播放作品为 `makeine-too-many-losing-heroines`（败犬女主太多了！12 话）、`ratatouille-2007`（料理鼠王，1 部电影）、`finding-nemo-2003`（海底总动员，1 部电影）、`ipartment-season-5`（爱情公寓 第五季，已完成 S05E01/E02）与 `fog-hill-of-five-elements`（雾山五行，已完成 S01E01–E03）；管理员可继续通过 `/api/v1/admin/media/videos` 添加。`GET /api/v1/playback/work-cover/{slug}` 与 `GET /api/v1/playback/episodes/{slug}/{season}/{episode}/thumbnail` 返回新导入作品生成的封面 / 剧集缩略图 JPEG（public, max-age=604800），不存在返回 JSON 404。

### GET /api/v1/works/{slug}/playback

返回作品详情（与 `GET /api/v1/works/{slug}` 相同结构）和播放所需剧集：

```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "work": { "id": 33, "slug": "makeine-too-many-losing-heroines", "title": "败犬女主太多了！", "type": "anime" },
    "episodes": [
      {
        "id": 2,
        "seasonNumber": 1,
        "episodeNumber": 1,
        "title": "专业青梅 八奈见杏菜的败相",
        "synopsis": "",
        "durationSeconds": 1441,
        "thumbnailUrl": "/media/makeine/ep01.jpg",
        "airDate": null,
        "videos": [
          { "id": 2, "label": "1080P HEVC", "width": 1920, "height": 1080, "videoCodec": "hevc", "audioCodec": "aac", "defaultSource": true }
        ],
        "subtitles": [
          { "id": 2, "label": "简体中文", "language": "zh-Hans", "defaultTrack": true },
          { "id": 3, "label": "繁体中文", "language": "zh-Hant", "defaultTrack": false }
        ]
      }
    ]
  },
  "timestamp": "2026-12-22T13:00:00Z"
}
```

- 没有片源或作品不存在：`404`。
- `videos[].id` 用于视频流 URL，`subtitles[].id` 用于字幕 URL。视频源可以有多个，`defaultSource` 是默认播放项。
- 字幕轨按 `(episode_id, language)` 唯一；`label` 是界面显示名称。

### GET /api/v1/playback/videos/{videoId}/stream

公开只读的视频流，支持单段 HTTP Range：

```http
GET /api/v1/playback/videos/2/stream HTTP/1.1
Range: bytes=0-1023
```

```http
HTTP/1.1 206
Accept-Ranges: bytes
Content-Type: video/mp4
Content-Range: bytes 0-1023/543728636
Content-Length: 1024
```

不带 `Range` 时返回 `200`。无效范围（如超出文件末尾）返回 `416`，并带 `Content-Range: bytes */{length}`。`videoId` 不存在或媒体文件缺失返回 `404`（JSON 错误响应）。

### GET /api/v1/playback/subtitles/{subtitleId}/vtt

返回 `text/vtt;charset=UTF-8`。源字幕为 ASS/SSA 时，只保留中文译文样式（名称匹配 `*_CH` / `*_CHn` 的 `Dialogue` 以及 `Comment`），过滤掉日文对照、`Screen` 特效与 `Title` 标题样式；同时去掉 ASS 覆盖标签并把 `\N` 转成换行。SRT 按普通字幕块转换，VTT 原样通过。

输出是标准 WebVTT，但 cue id 的前缀带类型，方便播放器自定义呈现：

```text
WEBVTT

top-0026
00:01:33.620 --> 00:01:35.580
万一再也见不到她了怎么办

dialogue-0027
00:01:38.090 --> 00:01:40.660
夫妻俩怎么在这里吵架
```

前缀含义：`dialogue-` 对白、`top-` 屏幕上方注释、`song-` 片头/片尾歌词、`note-` 译注。HTML 字符（`&` `<` `>`）会被转义。

### POST /api/v1/admin/media/videos

管理员导入电影 / 电视剧 / 番剧（`Content-Type: application/json`，需 `ADMIN` Bearer）。请求与限制：

| 字段 | 必填 | 说明 |
| --- | --- | --- |
| `type` | 是 | `movie` / `tv` / `anime` |
| `title` | 是 | ≤200 字符 |
| `sourcePath` | 是 | 本机绝对路径；电影为单个视频文件，电视剧 / 番剧为包含剧集的文件夹 |
| `slug` | 否 | `^[a-z0-9][a-z0-9-]{1,158}$`；已存在返回 409；留空自动生成 |
| `releaseYear` / `rating` | 否 | 年份 1800–2200；评分 0–10（默认 0） |
| `status` | 否 | `completed` / `ongoing` / `upcoming` |
| `genres` | 否 | 题材 slug 数组；未知 slug 400 |
| `metadata` | 否 | 支持 `language`、`cast`、`voiceCast`、`studio`、`network` 等；服务端覆盖 `runtimeMinutes` / `episodes` / `episodeMinutes` 为实测值 |
| `originalTitle` / `tagline` / `summary` / `region` / `creator` | 否 | 作品基本信息；`summary` 为空自动生成 |

同步处理（可能持续数分钟，4K 大文件请耐心等待）并返回 `201`：

```json
{ "code": 0, "message": "ok", "data": { "slug": "ratatouille-2007", "title": "料理鼠王", "type": "movie", "episodeCount": 1, "videoCount": 1, "subtitleCount": 3, "warnings": [] }, "timestamp": "2026-12-26T09:04:53Z" }
```

服务端扫描完整视频（忽略 `.qkdownloading`），使用本机 ffmpeg 探测并转封装为 faststart MP4（视频流 copy，中文 / AAC 音轨优先；必要时转 AAC），生成 480×720 封面与 640×360 缩略图，自动复制读取同目录 / 同名前缀外挂字幕（SRT / ASS / SSA / VTT，统一 UTF-8），写入 `works / work_episodes / episode_videos / episode_subtitles`。成功后 `GET /api/v1/works/{slug}/playback`、`GET /watch/{slug}` 立即可用；失败返回 400 / 409，不会留下半成品行。匿名 401，普通 `USER` 403「只有管理员可以管理资源」。

### POST /api/v1/admin/media/novels

管理员上传小说（`multipart/form-data`，需 `ADMIN` Bearer）：`file` 为单个 `.epub` / `.txt` / `.azw3` / `.pdf`，≤120MB（超过 413）。后端保存原文件到 `MEDIA_ROOT/novel-uploads/` 并调用 `scripts/import_novels.py`，成功后返回 `201`：

```json
{ "code": 0, "message": "ok", "data": { "slug": "some-book-47b7110f", "title": "书名", "author": "作者", "chapterCount": 2, "characterCount": 59, "readingMinutes": 1, "sourceFormat": "txt" }, "timestamp": "2026-12-26T09:20:00Z" }
```

书籍立即可在 `/api/v1/reading/books`、`/api/v1/reading/books/{slug}` 与 `/books/{slug}` 访问。无效扩展名 / 解析失败返回 400，权限错误同影视接口。

### 观看进度

需要登录，前缀 `/api/v1/account/**` 由 Bearer 会话拦截器保护。

`GET /api/v1/account/progress/{episodeId}`：没有进度时返回 `data: null`。`PUT` 保存/更新进度：

```json
{
  "positionSeconds": 120,
  "durationSeconds": 1440
}
```

响应：

```json
{
  "episodeId": 2,
  "positionSeconds": 120,
  "durationSeconds": 1440,
  "updatedAt": "2026-12-22T13:00:00Z"
}
```

`positionSeconds` 会被夹紧到 `0..durationSeconds`；`durationSeconds` 为 0 时回退到剧集自身的时长。剧集不存在返回 `404`，负数或缺少字段返回 `400`。同一用户的同一剧集只保留一条进度（`(user_id, episode_id)` 唯一）。

## 本地阅读（阅海）

公开只读的本地阅读接口，基础路径 `/api/v1/reading`，不要求登录。数据来自 V11 的 `books` / `book_chapters`；章节正文是导入时清理并转义过的 HTML（`p`、`h2`、`h3`、`blockquote`、`pre`、`hr`、`figure` 等标签，不含脚本与外链），封面字节保存在 `MEDIA_ROOT/books/covers` 下，EPUB 插图位于 `MEDIA_ROOT/books/illustrations/{slug}`。

### GET /api/v1/reading/books

返回 `data`：完整的当前结果、总数与全部九类计数。查询参数：

| 参数 | 默认值 | 说明 |
| --- | --- | --- |
| `q` | — | 关键词；忽略大小写，空白分词后要求全部命中标题 / 作者 / 分类中文名（例如 `q=人类简史`、`q=刘慈欣`） |
| `category` | — | `literature` 文学、`scifi` 科幻、`science` 科普、`fantasy` 幻想、`romance` 言情、`lightnovel` 轻小说、`humanities` 人文、`business` 财经、`growth` 成长；其他值返回空结果 |
| `sort` | `curated` | `curated`（编辑顺序：`sort_order, id`）、`title`（按中文标题排序）、`recent`（最近入库）、`chapters`（章节数从多到少） |

```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "books": [
      {
        "id": 17,
        "slug": "ren-lei-jian-shi-you-wa-er-he-la-li-05e4dd12",
        "title": "人类简史：从动物到上帝",
        "author": "Yuval Noah Harari",
        "category": "humanities",
        "categoryLabel": "人文",
        "coverUrl": "/api/v1/reading/books/ren-lei-jian-shi-you-wa-er-he-la-li-05e4dd12/cover?v=1797947979081",
        "chapterCount": 116,
        "characterCount": 294694,
        "readingMinutes": 737,
        "sourceFormat": "epub",
        "featured": true
      }
    ],
    "total": 1,
    "categories": [
      { "slug": "literature", "label": "文学", "count": 1 },
      { "slug": "humanities", "label": "人文", "count": 8 }
    ]
  },
  "timestamp": "2026-12-22T14:00:00Z"
}
```

`categories` 始终返回全部九个分类的计数（不受当前 `q` / `category` 筛选影响）。`coverUrl` 是版本化的公开封面地址；`sourceFormat` 为 `epub` / `txt` / `pdf` / `azw3`。响应不包含源文件名、封面相对路径或任何本机绝对路径。

### GET /api/v1/reading/books/{slug}

在书籍卡字段之外返回简介、语言、出版信息与完整章节目录。没有章节时 `chapters` 为空数组；书不在货架返回 `404`。

```json
{
  "id": 17,
  "slug": "ren-lei-jian-shi-you-wa-er-he-la-li-05e4dd12",
  "title": "人类简史：从动物到上帝",
  "author": "Yuval Noah Harari",
  "description": "从历史的潮汐看向当下，在人的故事里理解时代。……",
  "category": "humanities",
  "categoryLabel": "人文",
  "coverUrl": "/api/v1/reading/books/ren-lei-jian-shi-you-wa-er-he-la-li-05e4dd12/cover?v=…",
  "language": "zh",
  "publisher": "中信出版社",
  "publishedYear": 2014,
  "sourceFormat": "epub",
  "chapterCount": 116,
  "characterCount": 294694,
  "readingMinutes": 737,
  "featured": true,
  "chapters": [
    { "chapterNumber": 1, "title": "推荐序", "characterCount": 2964 }
  ]
}
```

### GET /api/v1/reading/books/{slug}/chapters/{chapterNumber}

`chapterNumber` 从 **1** 开始。返回当前章正文与上下章编号（首页 / 末章为 `null`）；章节越界、缺失或书籍不存在返回 `404`，非整数返回 `400`。

```json
{
  "bookId": 17,
  "bookSlug": "ren-lei-jian-shi-you-wa-er-he-la-li-05e4dd12",
  "bookTitle": "人类简史：从动物到上帝",
  "author": "Yuval Noah Harari",
  "chapterNumber": 2,
  "chapterTitle": "第一章 人类：一种也没什么特别的动物",
  "contentHtml": "<p>大约在135亿年前，经过所谓的“大爆炸”（Big Bang）之后，……</p>\n<p>……</p>",
  "characterCount": 1788,
  "totalChapters": 116,
  "previousChapter": 1,
  "nextChapter": 3
}
```

`contentHtml` 是导入阶段生成的**受控片段**（文本均经过 HTML 转义，只包含阅读需要的语义标签），前端用 `v-html` 渲染；请不要把它与任意用户输入混用。`characterCount` 是不计空白的字符数，既用于显示也用于字符加权进度。EPUB 插图以两种受控图节出现在正文顺序中：

```html
<figure class="ln-plate"><img src="/api/v1/reading/books/{slug}/images/95169d20d22e4f37.webp" alt="001" width="946" height="1400" loading="lazy" decoding="async"></figure>
<figure class="ln-inline"><img src="/api/v1/reading/books/{slug}/images/…webp" alt="…" width="…" height="…" loading="lazy" decoding="async"></figure>
```

`ln-plate` 是原文中文字很少的整页插图 / 彩页，分页阅读器让它独占一页；`ln-inline` 是文字较多的文档中的内嵌图，留在正文列里。`width` / `height` 是压缩后 WebP 的真实像素尺寸，用来在图片加载前占位；`src` 指向下节的插图接口。

### GET /api/v1/reading/books/{slug}/cover

返回 `image/jpeg`（480×720 渐进 JPEG），带 `Cache-Control: public, max-age=604800`。书籍没有封面文件或封面路径无效时返回 JSON `404`。列表和详情中的 `coverUrl` 带 `?v={updatedAt 毫秒}`，重新导入后可自动换缓存。

### GET /api/v1/reading/books/{slug}/images/{fileName}

返回章节 HTML 中引用的 EPUB 插图，`Content-Type: image/webp`，`Cache-Control: public, max-age=31536000, immutable`。文件名只接受 16 位小写十六进制内容哈希加 `.webp`（例如 `95169d20d22e4f37.webp`）；书籍不存在、文件名不合法或文件缺失返回 JSON `404`。内容哈希由压缩后的 WebP 字节计算，同一本书内重复图片只保存 / 返回一份；不同书同名照片互不影响，路径固定在 `MEDIA_ROOT/books/illustrations/{slug}`。文件由导入器生成，不能通过此接口写入。

### 阅读进度

需要登录；与观看进度相同，`/api/v1/account/**` 由 Bearer 拦截器保护。进度按用户隔离。

- `GET /api/v1/account/reading/progress`：返回当前用户全部书籍进度，按 `updatedAt` 倒序。
- `GET /api/v1/account/reading/progress/{slug}`：没有进度时返回 `data: null`。
- `PUT /api/v1/account/reading/progress/{slug}`：保存 / 更新进度。

请求：

```json
{
  "chapterNumber": 2,
  "chapterProgress": 0.35
}
```

响应（列表中的每一项结构相同）：

```json
{
  "bookSlug": "ren-lei-jian-shi-you-wa-er-he-la-li-05e4dd12",
  "bookTitle": "人类简史：从动物到上帝",
  "author": "Yuval Noah Harari",
  "coverUrl": "/api/v1/reading/books/ren-lei-jian-shi-you-wa-er-he-la-li-05e4dd12/cover?v=…",
  "chapterNumber": 2,
  "chapterTitle": "第一章 人类：一种也没什么特别的动物",
  "chapterProgress": 0.35,
  "progressPercent": 1.22,
  "updatedAt": "2026-12-22T14:00:00Z"
}
```

`chapterNumber` 必须 ≥ 1 且不超过该书章节数，`chapterProgress` 必须在 `0..1`，否则返回 `400` / `404`。`progressPercent` 由服务端按**字符加权**计算，而不是章节数的简单平均：

```text
progressPercent = 100 × (前面章节 characterCount 之和 + 当前 chapterProgress × 本章 characterCount) / 全书 characterCount
```

例如三章分别 1000 / 2000 / 3000 字，读到第 1 章一半时返回 `8.33`；最后一章读到底返回 `100.0`。前端使用同一公式；游客把等价对象保存在 localStorage 的 `lunar-sea.reading-progress.v1`，登录后通过该接口同步。

### 前端约定

- `/books` 为阅海主页；`/books/{slug}` 为书籍详情；`/read/{slug}/{chapterNumber?}` 为沉浸阅读（省略章节时按进度选择续读位置）。
- 阅读设置保存在 `lunar-sea.reader-settings.v1`：`theme`（`mist` / `paper` / `celadon` / `night`）、`fontFamily`（`serif` / `sans`）、`fontSize`（15–25）、`lineHeight`（1.75 / 1.95 / 2.2）、`mode`（`auto` / `spread` / `single` / `scroll`）与 `bookSize`（60–100，页面宽高 / 竖读栏宽百分比，默认 92）。章节页的 `chapterProgress` 是章内比例：分页模式按跨页最后可见的正文页，竖读模式按滚动位置，接口字段与含义不变。
- 阅读路由带 `meta.immersive`，`DefaultLayout` 会隐藏全站页头、页脚并去掉顶部留白；正常页面仍保留全站导航。

## 图片库

公开只读的本地插画图库接口，基础路径 `/api/v1/gallery`；不要求登录。数据来自 `gallery_categories` 与 `gallery_images`（V9 表结构、V10 历史占位种子、V12 本地收藏导入）。当前初始共 **5 个色彩展室、981 幅作品**。派生图片由前端静态托管：批量导入作品的展示图 `imageUrl` 为 `/gallery/{slug}.webp`（长边 ≤ 1800 px），瀑布流缩略图 `thumbnailUrl` 为 `/gallery/thumbs/{slug}.webp`（长边 ≤ 520 px）；管理员运行期上传的作品使用同规则的 `.jpg` 派生图（长边同样 ≤ 1800 / ≤ 520）。管理员写接口在 `/api/v1/admin/gallery`（需要 `ADMIN` 角色，见下文）。

### GET /api/v1/gallery

分页获取图片，查询参数：

| 参数 | 默认值 | 说明 |
| --- | --- | --- |
| `category` | — | 色彩展室 slug：`crimson`（绯红）/ `amber`（琥珀）/ `verdant`（青绿）/ `indigo`（靛蓝）/ `mono`（墨白）；未知展室返回 400 |
| `orientation` | — | `landscape`（横幅）、`portrait`（竖幅）、`square`（方图）；不区分大小写，其他值返回 400 |
| `keyword` | — | 最多 80 字符；忽略大小写匹配 `title`、`subtitle`、`description`、`sourceFile`、`sourceId`、`author`、`location`；LIKE 通配符会被转义 |
| `featured` | — | `true` 只返回刊头精选（3 幅）；`false` 只返回非精选 |
| `page` | `1` | 从 1 开始，必须 ≥ 1 |
| `size` | `12` | 1–48；前端每页传 `48` |
| `sort` | `curated` | `curated` 策展顺序（`sort_order, id`，轮转色彩展室）、`latest` 最近入藏（`created_at desc, id desc`）、`title` 标题 A—Z |

返回 `ApiResponse<PageResponse<GalleryImage>>`（以下为 `size=12` 的第一页示例）：

```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "items": [
      {
        "id": 1,
        "slug": "post-1684550815593",
        "title": "kg",
        "subtitle": "SHAFT · No. 1684550815593",
        "description": "本地图库 shaft 收藏的原图，JPEG 格式，101 KB，835 × 1280 像素。原文件名：kg_1684550815593.jpg。",
        "imageUrl": "/gallery/post-1684550815593.webp",
        "thumbnailUrl": "/gallery/thumbs/post-1684550815593.webp",
        "sourceFile": "kg_1684550815593.jpg",
        "sourceId": "1684550815593",
        "sourcePage": 1,
        "sourcePages": 1,
        "fileSize": 103863,
        "fileFormat": "JPEG",
        "width": 835,
        "height": 1280,
        "orientation": "portrait",
        "category": {
          "slug": "crimson",
          "label": "绯红",
          "englishLabel": "CRIMSON",
          "tone": "#b23a48",
          "tint": "#fbecee"
        },
        "author": "未署名",
        "location": "shaft",
        "year": 2023,
        "palette": ["#FFFFFF", "#BAAFBB", "#7B6377", "#E8E6EA", "#FFF1EF"],
        "tags": ["竖幅", "JPEG"],
        "featured": false,
        "createdAt": "2023-05-20T02:46:54Z"
      }
    ],
    "total": 981,
    "page": 1,
    "size": 12,
    "totalPages": 82
  },
  "timestamp": "2026-12-24T13:01:30Z"
}
```

`GalleryImage` 字段：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `id` | number | 数据库自增 ID（重新导入后按策展顺序 1–981） |
| `slug` | string | URL 标识：`post-{原编号}`、`post-{原编号}-p{页码}`，或无名文件 `local-{文件名 SHA-1 前 10 位}` |
| `title` / `subtitle` | string | 文件名前缀标题 / `SHAFT · No. {原编号}`（组图带页码）或 `SHAFT · 本地收藏` |
| `description` | string | 如实描述格式、大小、像素尺寸、组图页码与原文件名 |
| `imageUrl` | string | 展示图，`/gallery/{slug}.webp` |
| `thumbnailUrl` | string | 缩略图，`/gallery/thumbs/{slug}.webp` |
| `sourceFile` | string | 原文件名（含扩展名） |
| `sourceId` | string \| null | 从文件名解析出的原编号（5 位以上数字）；无编号为 `null` |
| `sourcePage` / `sourcePages` | number | 组图页码 / 该组总页数；单幅为 `1 / 1` |
| `fileSize` | number | 原文件字节数 |
| `fileFormat` | string | 按文件头识别的原图格式：`JPEG` / `PNG` / `GIF` / `WEBP` |
| `width` / `height` | number | 去 EXIF 旋转后的原图像素尺寸 |
| `orientation` | string | 根据尺寸计算的 `landscape` / `portrait` / `square` |
| `category` | object | `{ slug, label, englishLabel, tone, tint }`；`tone` / `tint` 是 `#RRGGBB`，当前为 5 个色彩展室 |
| `author` / `location` | string | 文件名未包含作者，固定 `未署名` / 收藏夹 `shaft` |
| `year` | number | 入藏年份（原文件 mtime 的本地年份） |
| `palette` | string[] | 对缩略图量化得到的 5 个取色，`#RRGGBB` |
| `tags` | string[] | 画幅、格式；组图带 `组图 2/3`、动图带 `动图`、长边 ≥ 4000 带 `高清` |
| `featured` | boolean | 是否进入刊头拼贴候选（当前 3 幅：`post-119301060`、`post-108539003`、`post-5290131`） |
| `createdAt` | string | 原文件 mtime（ISO-8601 UTC），用于「最近入藏」 |

示例：

```http
GET /api/v1/gallery?category=amber&orientation=square&size=12
GET /api/v1/gallery?keyword=スズラン&sort=title&page=1
GET /api/v1/gallery?keyword=1709094406581.gif
GET /api/v1/gallery?keyword=114478166&sort=curated
GET /api/v1/gallery?featured=true&size=3&sort=curated
```

- `category=amber&orientation=square` → `total=9`。
- `keyword=スズラン` → `total=10`（标题或文件名含该词）。
- `keyword=1709094406581.gif` → 唯一动图 `local-2a037375ac`（`fileFormat=GIF`，标签含 `动图`）。
- `keyword=114478166` → 同组 3 幅 `post-114478166-p1/p2/p3`，`sourcePages=3`。
- `featured=true&sort=curated` → 3 幅，按顺序为 `post-119301060`（方图）、`post-108539003`（竖幅）、`post-5290131`（横幅），正好覆盖三种画幅。

空结果 `total=0`、`totalPages=0`、`items=[]`，仍返回 200。分页参数越界、未知展室/画幅/排序、超长关键词返回 400；格式同「通用约定」。

### GET /api/v1/gallery/categories

返回全部色彩展室，按 `sort_order` 升序，`total` 为各展室图片数：

```json
{
  "code": 0,
  "message": "ok",
  "data": [
    {
      "slug": "crimson",
      "label": "绯红",
      "englishLabel": "CRIMSON",
      "description": "热烈的红、柔和的粉与品红，都在这一室。",
      "tone": "#b23a48",
      "tint": "#fbecee",
      "total": 345
    }
  ],
  "timestamp": "2026-12-24T13:01:30Z"
}
```

当前五间展室的数量：绯红 345、琥珀 156、青绿 49、靛蓝 220、墨白 211，合计 981。`tone` / `tint` 带数据库 CHECK 约束为 7 位十六进制颜色。

### GET /api/v1/gallery/{slug}

按 `slug` 返回单幅 `GalleryImage`（字段同上）；不存在返回 404，`message` 为「没有找到这幅作品」。例如 `GET /api/v1/gallery/post-114478166-p2` 会返回标题 `フェルン`、`subtitle` `SHAFT · No. 114478166 · 02/03`、`sourceFile` `フェルン_114478166_p2.png`、`sourcePages=3`、`tags=["竖幅","PNG","组图 2/3"]`。

## 管理员图库管理（V13）

需要请求头 `Authorization: Bearer <token>`，且当前用户数据库角色为 `ADMIN`。匿名 / 失效令牌返回 `401`；已登录的普通 `USER` 返回 `403`，消息「只有管理员可以管理图库」。当前本地库唯一现有账号 `liyang` 由 V13 迁移设为 `ADMIN`，新注册账号均为 `USER`。

### POST /api/v1/admin/gallery

`Content-Type: multipart/form-data`，字段：

| 字段 | 必填 | 说明 |
| --- | --- | --- |
| `file` | 是 | 单张 JPG / PNG / GIF / WebP 文件，≤ 40MB（单请求上限 42MB） |
| `title` | 否 | 自定义标题（≤ 200 字符）；缺省从原文件名解析前缀（与导入脚本同一规则） |

成功返回 `201`：

```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "id": 982,
    "slug": "upload-047599a83036",
    "title": "管理员测试",
    "subtitle": "SHAFT · No. 2026122601",
    "description": "本地图库 shaft 收藏的原图，PNG 格式，38 KB，900 × 1350 像素。由管理员上传。原文件名：管理员测试_2026122601.png。",
    "imageUrl": "/gallery/upload-047599a83036.jpg",
    "thumbnailUrl": "/gallery/thumbs/upload-047599a83036.jpg",
    "sourceFile": "管理员测试_2026122601.png",
    "sourceId": "2026122601",
    "sourcePage": 1,
    "sourcePages": 1,
    "fileSize": 38963,
    "fileFormat": "PNG",
    "width": 900,
    "height": 1350,
    "orientation": "portrait",
    "category": { "slug": "crimson", "label": "绯红", "englishLabel": "CRIMSON", "tone": "#b23a48", "tint": "#fbecee" },
    "author": "未署名",
    "location": "shaft",
    "year": 2026,
    "palette": ["#D14C5E", "#B55165", "#9B5E72", "#D45A78", "#9F6675"],
    "tags": ["竖幅", "PNG"],
    "featured": false,
    "createdAt": "2026-12-26T06:52:12.345Z"
  },
  "timestamp": "2026-12-26T06:52:12.400Z"
}
```

服务端行为：读取 EXIF 方向后生成展示 / 缩略 JPEG 写入 `GALLERY_PUBLIC_DIR`（与 `thumbs/`），原图写入 `GALLERY_SOURCE_DIR`（同名时自动加短后缀），从像素计算调色板与色彩展室，`sortOrder = 当前最小值 - 1`（默认 `curated` 排序置顶）。上传的 `fileFormat` 保持原始格式（JPEG / PNG / GIF / WEBP，WebP 读取由 TwelveMonkeys 提供），派生图固定为 JPEG。参数或图片内容无效返回 `400`，超过大小返回 `413`。

### DELETE /api/v1/admin/gallery/{slug}

删除指定藏品，成功返回：

```json
{ "code": 0, "message": "ok", "data": null, "timestamp": "2026-12-26T06:52:30Z" }
```

删除会移除数据库行、`GALLERY_PUBLIC_DIR` 中对应的展示图与缩略图，并把原图从 `GALLERY_SOURCE_DIR` 移入 `GALLERY_TRASH_DIR/{时间戳}-{短随机}/{原文件名}`（不直接永久删除）。未知 slug 返回 `404`「没有找到这幅作品」；普通用户 `403`，匿名 `401`。删除后 `GET /api/v1/gallery` 总数与分类计数会立即反映变化。

### 路径配置

`app.gallery.source-dir` / `GALLERY_SOURCE_DIR`、`app.gallery.public-dir` / `GALLERY_PUBLIC_DIR`、`app.gallery.trash-dir` / `GALLERY_TRASH_DIR`；默认分别是 `C:/Users/liyang/Pictures/shaft`、`C:/Users/liyang/Desktop/lunar-sea/frontend/public/gallery`、`C:/Users/liyang/Desktop/lunar-sea/.cache/gallery-trash`。管理员写操作直接操作本机这些目录；详情与限制见 [gallery.md](gallery.md#管理员图库管理v13)。

### 前端约定

- 前端 `/gallery` 页面把 `category`、`orientation`、`keyword`、`sort` 同步进 URL 查询参数；每页请求 `size=48`，由底部观察哨兵自动追加（同时保留「继续浏览」按钮），`page` 不写入 URL。
- 后端不可达或 5xx 时，`src/api/gallery.ts` 自动切换到 `src/mocks/gallery.json`（完整 981 条索引）并启用「演示数据」提示；400 / 404 不会被吞成降级。
- 管理员登录后，账号页显示「图库管理」入口；图库页管理员条通过 `/api/v1/admin/gallery` 上传 / 删除，并显示进度与结果。`/gallery?manage=1` 仅对 `ADMIN` 自动进入管理模式；普通用户和匿名访问看不到管理控件。
- 视觉与实现细节、色彩分室规则、素材导入工作流见 [图片库文档](gallery.md)。

## CORS

由 `app.cors.allowed-origins` / `CORS_ALLOWED_ORIGINS` 控制，默认允许 `http://localhost:5173` 与 `http://127.0.0.1:5173`，方法包括 GET / POST / PUT / PATCH / DELETE / OPTIONS。

本地开发时前端通过 Vite 代理访问 API，生产 Compose 通过 Nginx 代理，两种方式都是同源请求，不依赖 CORS。CORS 主要服务于前后端分别部署的场景。
