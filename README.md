# 月海 Lunar Sea

> 把电影、电视剧、小说、番剧、漫画，收进同一片海。

月海是一个**前后端分离**的内容发现站。它用同一套内容模型承接五种叙事媒介，让用户可以在一个地方浏览、筛选、搜索并发现下一段沉迷。

项目目前包含**内容目录**、**账号基础能力**、**本地片源播放**、**本地插画图库**与**阅海本地阅读**：除了 30 部虚构种子作品，已把 **D 盘电影（料理鼠王、海底总动员）、D 盘电视剧（爱情公寓 第五季）与 E 盘番剧（败犬女主太多了！12 话、雾山五行已完成的 3 集）** 接入真实可播放片源；每部片源都经过无损视频复制 / AAC 音频转封装为 MP4，配有封面、剧集缩略图、外挂字幕与 HTTP Range 播放。品牌首页、故事库、详情页、账号资料、图库与阅海也都可运行；顶部导航「图库」已接入本地图库目录 `C:\Users\liyang\Pictures\shaft`——5 间色彩展室、981 幅插画，提供按主色分室、画幅 / 关键词 / 原文件名 / 编号筛选、缩略图瀑布流、自动连续加载与带真实藏品档案的灯箱；「阅海」可以按分类 / 书名 / 作者查找藏书，在月白、羊皮纸、青瓷、夜航四种书桌与纸色中阅读，并已恢复 EPUB 书内插图。数据库唯一现有账号 `liyang` 已设为**管理员**：登录后可在图库中上传 / 删除图片，并在新的 [资源管理页](http://localhost:5173/admin/resources) 添加电影、电视剧、番剧与小说资源。登录后可跨刷新同步进度。漫画阅读、收藏、评论等能力将在后续迭代接入。

<p align="center">
  <img src="docs/screenshots/home.webp" alt="月海首页" width="100%">
</p>

| 故事库 | 作品详情 |
| --- | --- |
| ![故事库](docs/screenshots/library.webp) | ![作品详情](docs/screenshots/detail.webp) |

| 登录 / 注册 | 账号主页 |
| --- | --- |
| ![登录](docs/screenshots/login.webp) | ![账号主页](docs/screenshots/account.webp) |

| 本地播放页 | 播放中（简体字幕） |
| --- | --- |
| ![本地播放页](docs/screenshots/watch.webp) | ![播放中](docs/screenshots/watch-playing.webp) |

| 图片库 | 图片灯箱 |
| --- | --- |
| ![图片库](docs/screenshots/gallery.webp) | ![图片灯箱](docs/screenshots/gallery-lightbox.webp) |

| 阅海 · 本地书房 | 书籍详情 |
| --- | --- |
| ![阅海](docs/screenshots/reading.webp) | ![书籍详情](docs/screenshots/reading-detail.webp) |

| 文库本摊开（羊皮纸） | 阅读版式 |
| --- | --- |
| ![文库本摊开](docs/screenshots/reading-chapter.webp) | ![阅读版式](docs/screenshots/reading-settings.webp) |

| 书内插图 | 手机单页 |
| --- | --- |
| ![书内插图](docs/screenshots/reading-illustration.webp) | ![手机单页](docs/screenshots/reading-mobile.webp) |

| 竖读长卷（桌面） | 手机竖读（390×844） |
| --- | --- |
| ![竖读长卷](docs/screenshots/reading-scroll.webp) | ![手机竖读](docs/screenshots/reading-scroll-mobile.webp) |

---

## 当前进度

**已实现**

- 品牌首页：主视觉推荐、五种媒介频道索引、编辑精选、潮汐榜、最新入库、收尾引导。
- 故事库：媒体类型切换、题材筛选、关键词搜索、四种排序、分页、URL 查询参数同步。
- 作品详情：大封面、评分、简介、主创、题材、按媒介排序的扩展信息、同类型推荐。
- 后端 REST API：首页聚合、作品列表/详情/推荐、分类与题材元数据、健康检查。
- PostgreSQL 数据模型：Flyway 自动建表与种子数据；影片、电视剧、小说、番剧、漫画共 30 部虚构作品。
- 响应式界面：桌面、平板、手机布局；支持键盘导航与 `prefers-reduced-motion`。
- 降级体验：后端不可用时，前端自动使用内置示例数据，并在页头与页脚显示「演示数据」提示。
- 封面内容：30 张原创 SVG 海报全部由脚本根据种子数据生成，不依赖外部图片服务。
- 账号与个人主页：邮箱/用户名注册登录、Bearer 会话、头像上传与资料编辑、频道/动效/通知偏好、修改密码；后端未启动时支持浏览器本地演示账号。
- 私人日记（V15）：只有 `ADMIN` 账号能看到顶部「月海」标志右侧的「日记」入口，每位管理员的日记相互隔离。偏好设置中的「允许导入日记」开关默认关闭；开启并保存后可导入 Markdown（支持 YAML front matter）、TXT 与 JSON 备份，逐条显示无法导入的文件或条目，重复内容自动跳过。关闭开关不会隐藏或删除已有日记。
- 数据层（V7）：`user_favorites` 收藏表、`pg_trgm` 关键词搜索 GIN 索引、过期会话定时清理与关键字段 CHECK 约束；收藏的接口与界面尚未接入。
- 本地片源播放（V8）：`/watch/:slug` 仿 B 站式播放页——选集、剧集缩略图、自定义播放器（进度 / 倍速 / 音量 / 字幕 / 宽屏 / 全屏 / 自动连播）、H.264 / HEVC 视频流复制到 faststart MP4、音频转 AAC、ASS / SRT → WebVTT 字幕与断点续播（登录账号写数据库，游客写本机 localStorage）。当前已接入 **5 部 / 19 集**：《败犬女主太多了！》12 话（1080P HEVC，简繁双语外挂字幕）、《料理鼠王》（1080P H.264，简中 / 简英 / 英文字幕）、《海底总动员》（1080P H.264，简体中文 ASS）、《爱情公寓 第五季》已完成 2 集（4K HEVC）与《雾山五行》已完成 3 集（4K HEVC）。`.qkdownloading` 未完成下载不会入库。
- 管理员资源管理（V13）：账号页为管理员提供「图库管理」「资源管理」两个入口。`/admin/resources` 的「添加影视资源」支持电影（单个视频文件）与电视剧 / 番剧（剧集文件夹）：服务端扫描完整视频、读取时长 / 分辨率 / 编码、选择中文或 AAC 音轨，使用本机 ffmpeg 转封装 MP4，生成竖版封面与 16:9 缩略图，自动读取并转码外挂字幕（SRT 自动识别 UTF-8 / UTF-16 / GB18030，单语 ASS 自动回退全部 Dialogue），写入作品 / 剧集 / 片源 / 字幕表并立即可播；影片默认写入 `E:/lunar-sea-media`（可通过 `MEDIA_ROOT` 覆盖）。「添加小说资源」上传 EPUB / TXT / AZW3 / PDF（≤120MB），交给现有 Python 导入器解析章节、封面与插图并写进阅海。前端表单只对 `ADMIN` 可见，后端 `/api/v1/admin/media/**` 同样强制校验角色。详见 [管理员资源管理文档](docs/media-admin.md)。
- 图片库（V9/V10 历史结构，V12 本地导入，V13 管理员）：顶部导航「图库」——从 `C:\Users\liyang\Pictures\shaft` 导入 **981 幅**本地插画，按画面主色分为绯红 345 / 琥珀 156 / 青绿 49 / 靛蓝 220 / 墨白 211 五间展室；每幅有长边 1800 px 的 WebP 展示图与 520 px 的 WebP 缩略图。支持色彩展室 / 画幅 / 关键词（标题、原文件名、编号）/ 精选筛选、策展顺序 / 最近入藏 / 标题三种排序、5–1 列响应式瀑布流、每页 48 幅的自动连续加载与手动继续按钮、可键盘操作的灯箱、真实文件档案、5 色取色卡、保存展示图与离线演示降级。**只有管理员账号**可见「添加图片 / 管理图片」：登录后直接多选上传 JPG / PNG / GIF / WebP（≤40MB/张），进入管理模式逐张删除并二次确认；后端始终校验持久化角色，普通用户与游客调用管理接口返回 403 / 401。导入脚本仍只读扫描，管理员操作才会写入或移出原图目录。详见 [图片库文档](docs/gallery.md#管理员图库管理v13)。
- 阅海本地阅读（V11）：`/books` 书房首页（本期主推、继续阅读、门类筛选、搜索与排序）、`/books/:slug` 书籍详情与可搜索目录、`/read/:slug/:chapter?` 纸质文库本阅读页；120 本本机小说已导入，共约 3.1 万章。阅读模式有自动（宽屏双页 / 窄屏单页）、双页、单页与长卷竖读；可调书本大小 60–100%、字号、行距、字体与四种书桌纸色，支持鼠标滚轮翻页、键盘 / 触屏翻页、竖读向下滚动、章扉页与整页插图、字符加权进度、本地与账号续读。详见 [阅读文档](docs/reading.md)。
- 云端对象存储（V16，兼容腾讯云 COS / 阿里云 OSS / Cloudflare R2 / AWS S3 / MinIO）：默认 `STORAGE_TYPE=local` 保持本机磁盘模式无感运行；配置 `STORAGE_TYPE=s3` 后自动切换为云端对象存储模式——通过 AWS SDK v2 支持**用户头像预签名直传 COS**（不经过业务服务器带宽，含上传校验、资料修改保留 `avatar_key` 与旧头像清理）、**管理员图库上传 / 删除同步 COS**、**视频直连 COS 播放与 302 跳转**、**云端字幕读取转 WebVTT**，以及封面 / 缩略图 / 图库 / 书封与书内插图自动解析为 COS 地址。
- 接口测试：45 个单元测试与集成测试覆盖 Flyway、JPA/JSONB 查询、HTTP 响应约定、账号生命周期与角色、私人日记权限 / 导入开关 / 去重、Range 视频流、字幕转换、观看进度、图库筛选与分页、管理员图库上传 / 删除、管理员影视导入（真实 ffmpeg 转封装 / 字幕 / 封面缩略图）与管理小说上传、阅读目录 / 章节 / 插图 / 进度、对象存储预签名 / 云端头像 / 云端图库 / 云端播放与字幕、错误处理、CORS 与健康检查。

**本阶段不包含**

- 邮箱验证、找回密码、OAuth 第三方登录与多设备会话管理
- 在线书城、漫画阅读器；管理员已可添加与删除图库图片、添加影视资源与上传小说，但还没有统一的资源编辑 / 批量删除 / 回收站 UI；EPUB 的插图已恢复为 WebP 图版，但 PDF 仍是纯文字重排，尚不还原公式 / 图表
- 收藏片单功能（仅预留 `user_favorites` 表）、评分、评论、弹幕
- 全站内容审核、评论与评分管理后台
- 第三方版权内容接入与支付

这些能力已经预留了清晰的扩展位置，详见 [架构说明](docs/architecture.md#后续演进)。

---

## 技术栈

| 层 | 选型 | 版本 / 说明 |
| --- | --- | --- |
| 后端语言 | Java | 21 |
| 后端框架 | Spring Boot | 4.2.1（Spring MVC、Actuator） |
| 数据访问 | Spring Data JPA + Hibernate | 7.x，`ddl-auto: validate` |
| 数据库 | PostgreSQL | 16+，JSONB 存储媒介扩展字段 |
| 数据库迁移 | Flyway | V1 结构、V2 基础种子、V3 类型约束、V5 电视剧种子、V6 账号与会话表、V7 收藏表 / 搜索索引 / 约束、V8 剧集 / 视频源 / 字幕 / 观看进度、V9 图库结构、V10 历史占位图库种子、V11 藏书 / 章节 / 阅读进度、V12 本地图库导入（扩展文件元数据列）、V13 用户角色（现有唯一账号设为 ADMIN）、V14 移除漫画目录、V15 私人日记、V16 对象存储 key 列与 `media_objects` |
| 对象存储 | AWS SDK v2 S3 | `2.29.52`（`url-connection-client`），兼容腾讯云 COS / 阿里云 OSS / R2 / S3 / MinIO；支持预签名直传与云端读写 |
| 测试 | JUnit 6 + AssertJ + Embedded PostgreSQL | 不依赖本机数据库或 Docker |
| 前端框架 | Vue 3 | Composition API + `<script setup>` + TypeScript |
| 构建工具 | Vite | 8.x |
| 路由 / 状态 | Vue Router 5 / Pinia 4 | 历史模式路由；Pinia 管理演示状态、账号会话与偏好 |
| HTTP 客户端 | Axios | 统一响应解包与降级判断 |
| 字体 / 样式 | Fontsource 可变字体 + 手写 CSS | Inter、Noto Sans SC、Noto Serif SC、JetBrains Mono；无 UI 组件库 |
| 部署 | Docker Compose + Nginx | PostgreSQL、Spring Boot、Vue 静态站点 |

> 版本选择说明：前端 `typescript` 暂时固定在 5.9.x，因为当前 `vue-tsc` 与 TypeScript 7 的包导出尚不兼容；其余前端依赖为当前主版本。

---

## 项目结构

```text
lunar-sea/
├── backend/                              # Spring Boot API（Java 21）
│   ├── .mvn/                             # Maven Wrapper
│   ├── mvnw / mvnw.cmd
│   ├── pom.xml
│   ├── Dockerfile
│   └── src/
│       ├── main/
│       │   ├── java/com/lunarsea/
│       │   │   ├── LunarSeaApplication.java
│       │   │   ├── common/
│       │   │   │   ├── api/              # ApiResponse、PageResponse
│       │   │   │   ├── exception/        # 业务异常与全局异常处理
│       │   │   │   └── storage/          # StorageProperties、StorageUrlResolver、ObjectStorageService、S3ObjectStorageService
│       │   │   ├── config/               # CORS 配置
│       │   │   ├── account/              # 账号、会话与 Bearer 鉴权
│       │   │   ├── playback/             # 剧集、视频源、字幕转换、观看进度与 Range 流
│       │   │   ├── gallery/              # 图片库：展室 / 图片实体、公开只读接口 + 管理员上传/删除/图像派生
│       │   │   ├── reading/              # 阅海：藏书 / 章节 / 阅读进度与公开阅读接口
│       │   │   ├── content/              # 内容模块（按功能内聚）
│       │   │   │   ├── controller/       # Home / Work / Taxonomy
│       │   │   │   ├── dto/              # 对外响应模型
│       │   │   │   ├── entity/           # Work、Genre、枚举与转换器
│       │   │   │   ├── repository/       # Spring Data JPA + Specification
│       │   │   │   └── service/          # 查询、校验、排序与映射
│       │   └── resources/
│       │       ├── application.yml
│       │       └── db/migration/
│       │           ├── V1__init_content_schema.sql
│       │           ├── V2__seed_content.sql       # 既有四种媒介的种子
│       │           ├── V3__add_tv_type.sql        # 放开 tv 类型约束
│       │           ├── V5__seed_tv_content.sql    # 由脚本生成的电视剧种子
│       │           ├── V6__create_accounts.sql    # 账号与会话表
│       │           ├── V7__harden_catalog_and_favorites.sql  # 收藏表 / 搜索索引 / 约束
│       │           ├── V8__create_playback_tables.sql  # 剧集 / 视频源 / 字幕 / 观看进度
│       │           ├── V9__create_gallery.sql          # 图库展室 / 作品结构
│       │           ├── V10__seed_gallery.sql           # 历史占位展：6 个展室 × 4 幅生成图（不再使用）
│       │           ├── V11__create_reading_library.sql # 藏书 / 章节 / 阅读进度
│       │           ├── V12__import_local_gallery.sql   # 本地图库：新增文件元数据列并导入 5 室 981 幅
│       │           ├── V13__add_user_role.sql          # users.role（USER/ADMIN），现有账号 liyang 设为 ADMIN
│       │           ├── V14__remove_manga_catalog.sql   # 移除漫画目录类型
│       │           ├── V15__create_diary_entries.sql   # 私人日记表
│       │           └── V16__prepare_object_storage.sql # 对象存储 key 字段与 media_objects 表
│       └── test/java/com/lunarsea/
│           ├── common/storage/           # StorageUrlResolverTest、S3ObjectStorageServiceTest、CloudStorageIntegrationTest
│           ├── content/ContentCatalogIntegrationTest.java
│           ├── account/AccountIntegrationTest.java
│           ├── playback/PlaybackIntegrationTest.java
│           ├── gallery/GalleryIntegrationTest.java
│           └── reading/ReadingIntegrationTest.java
│
├── frontend/                             # Vue 3 SPA
│   ├── Dockerfile
│   ├── nginx.conf                        # SPA fallback + /api 反向代理
│   ├── package.json
│   ├── vite.config.ts
│   ├── tsconfig.json / tsconfig.app.json / tsconfig.node.json
│   ├── env.d.ts
│   ├── public/
│   │   ├── favicon.svg
│   │   ├── posters/                      # 30 张生成的 SVG 封面 + 本机番剧封面
│   │   ├── gallery/                      # 981 幅本地插画展示图（WebP，长边≤1800）+ thumbs/ 缩略图（≤520）
│   │   └── media/makeine/                # 剧集列表缩略图（640×360）
│   └── src/
│       ├── main.ts / App.vue
│       ├── api/                          # Axios 实例、内容接口、账号接口、播放接口、阅读接口、降级逻辑
│       ├── assets/styles/                # tokens / base / main
│       ├── components/                   # Header、WorkCard、PlayerIcon、BookCover、ReadingBookCard、ReaderIcon 等
│       ├── composables/                  # 预留（目前逻辑在视图内）
│       ├── config/catalog.ts             # 媒介、排序、元数据标签
│       ├── config/account.ts             # 账号默认值、头像色与本地演示账号
│       ├── config/reading.ts             # 阅海分类、配色与字数 / 时长展示
│       ├── directives/reveal.ts          # IntersectionObserver 入场动画
│       ├── layouts/DefaultLayout.vue
│       ├── mocks/works.json              # 离线演示数据（脚本生成）
│       ├── mocks/gallery.json            # 图片库离线演示数据（脚本生成）
│       ├── router/index.ts               # 路由与登录守卫
│       ├── stores/app.ts                 # 演示状态
│       ├── stores/auth.ts                # 登录会话、资料与偏好
│       ├── types/content.ts
│       ├── types/account.ts
│       ├── types/playback.ts
│       ├── types/gallery.ts
│       ├── types/reading.ts
│       ├── utils/format.ts
│       ├── utils/account.ts              # 偏好归一化与时间格式化
│       ├── utils/localAuth.ts            # 浏览器本地演示账号
│       ├── utils/reading.ts              # 本地阅读进度、续读目标与字符加权进度
│       └── views/
│           ├── HomeView.vue
│           ├── BrowseView.vue
│           ├── DetailView.vue
│           ├── LoginView.vue             # 登录 / 注册
│           ├── AccountView.vue           # 账号主页
│           ├── PlayView.vue              # 仿 B 站式播放页与自定义播放器
│           ├── GalleryView.vue           # 图片库：展室索引、瀑布流与灯箱
│           ├── ReadingLibraryView.vue    # 阅海：主推、继续阅读、筛选与藏书网格
│           ├── BookDetailView.vue        # 书籍详情与目录
│           ├── ReaderView.vue            # 沉浸式阅读器、目录与阅读设置
│           └── NotFoundView.vue
│
├── database/
│   ├── README.md                         # 数据模型与种子内容说明
│   ├── local/makeine_import.sql          # 本机番剧的非 Flyway 导入数据（12 话）
│   ├── seed/works.json                   # 内容唯一数据源（30 部作品 + 题材）
│   └── seed/gallery.json                 # 图片库唯一数据源（5 个色彩展室 + 981 幅；由导入脚本生成）
│
├── scripts/
│   ├── generate_content_assets.py        # 生成 SQL 种子、演示数据、SVG 封面
│   ├── import_local_gallery.py           # 只读扫描本地图库 → 展示图/缩略图/调色板 → seed
│   ├── generate_gallery_assets.py        # 从 seed 生成 V12 迁移、前端 mock，并校验派生图
│   ├── generate_gallery_art.py           # 历史 V10 占位展的 SVG 绘制脚本（当前流程不再调用）
│   ├── gallery_art/                      # 历史 V10 的 SVG 构图脚本
│   ├── import_novels.py                  # 本机 EPUB / AZW3 / TXT / PDF → 藏书、章节、封面
│   └── requirements-reading.txt         # 小说导入脚本的 Python 依赖
│
├── docs/
│   ├── architecture.md                   # 架构、数据流、扩展方式
│   ├── api.md                            # 接口约定与示例
│   ├── gallery.md                        # 图片库功能、数据模型、素材工作流与测试
│   ├── reading.md                        # 阅海设计、导入流程、阅读器与已知取舍
│   └── screenshots/
│
├── docker-compose.yml                    # db + backend + frontend
├── .env.example                          # Compose 环境变量
├── .editorconfig
├── .gitattributes
└── README.md
```

---

## 快速开始

### 方式一：Docker Compose（推荐）

需要 Docker Desktop / Docker Engine（含 Compose v2）。

```powershell
# 在项目根目录
Copy-Item .env.example .env
docker compose up --build
```

启动后访问：

- 前端：<http://localhost:3000>
- 后端 API：<http://localhost:8080/api/v1/home>
- 健康检查：<http://localhost:8080/actuator/health>
- PostgreSQL：`localhost:5432`（数据库/账号见 `.env`）

首次启动时 Flyway 会自动建表并写入 30 部示例作品。停止服务使用 `docker compose down`；连同数据卷一起清除使用 `docker compose down -v`。

> 当前构建环境没有 Docker，Compose 与 Dockerfile 配置已按标准写好但未在本机执行容器构建；后端本身已通过嵌入式 PostgreSQL 的完整集成测试。

### 方式二：本地开发

#### 1. 准备环境

- JDK 21+（项目以 Java 21 为编译目标）
- Maven 3.9+（或直接使用仓库自带的 `mvnw` / `mvnw.cmd`）
- Node.js 22.12+（当前使用 Node 24 验证）
- PostgreSQL 16+（14+ 也可运行，当前集成测试基于嵌入式 PostgreSQL 14.25）

#### 2. 创建数据库

使用 psql 或任意 PostgreSQL 客户端，以管理员身份执行：

```sql
CREATE USER lunar_sea WITH PASSWORD 'lunar_sea';
CREATE DATABASE lunar_sea OWNER lunar_sea;
```

`application.yml` 的默认连接为 `jdbc:postgresql://localhost:5432/lunar_sea`，用户名与密码均为 `lunar_sea`。可以通过环境变量覆盖，见[环境变量](#环境变量)。

#### 3. 启动后端

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

macOS / Linux：

```bash
cd backend
./mvnw spring-boot:run
```

启动时 Flyway 会自动执行 `V1` 至 `V5`。接口地址：<http://localhost:8080/api/v1/home>。

#### 4. 启动前端

```powershell
cd frontend
npm install
npm run dev
```

访问 <http://localhost:5173>。Vite 会把 `/api` 代理到 `http://localhost:8080`。

> **保持登录请认准同一个地址。** 浏览器的 `localStorage` 按源（协议 + 主机名 + 端口）隔离：`http://localhost:5173` 和 `http://127.0.0.1:5173` 虽然指向同一个服务，登录状态却互不相通。月海登录页默认勾选「记住我」，30 天内会话有效；页面会把 `127.0.0.1` / `[::1]` 自动跳转到 `localhost`，Vite 也固定在 5173（端口被占用时直接报错，不再换端口），所以以后都从 <http://localhost:5173> 打开即可。不要清除该站点的本地数据或使用无痕窗口；主动退出、修改密码（其它会话）或会话过期后仍需要重新登录。

> 如果只想先看界面、不启动后端：直接启动前端即可。API 请求失败时页面会自动切换到内置示例数据，并在页头/页脚标注「演示数据」。启动后端后刷新页面，就会重新使用真实 API。
>
> 账号体验：登录页的「用演示账号进入」使用浏览器本地演示账号（`demo@lunarsea.app` / `lunar1234`），不依赖后端；连接后端后请注册真实账号，或使用已有账号登录。

---

## 环境变量

### 后端

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `DB_URL` | `jdbc:postgresql://localhost:5432/lunar_sea` | JDBC 连接串 |
| `DB_USERNAME` | `lunar_sea` | 数据库用户 |
| `DB_PASSWORD` | `lunar_sea` | 数据库密码 |
| `SERVER_PORT` | `8080` | HTTP 端口 |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173,http://127.0.0.1:5173` | 允许跨域访问 API 的前端来源，逗号分隔 |
| `STORAGE_TYPE` | `local` | 存储模式：`local`（本机磁盘，默认）或 `s3`（兼容腾讯云 COS / OSS / R2 / S3 / MinIO） |
| `STORAGE_PUBLIC_BASE_URL` | 空 | 对象存储或 CDN 公开访问基址（如 `https://<bucket>.cos.<region>.myqcloud.com`），配置后自动解析图片、封面、插图与视频链接 |
| `S3_ENDPOINT` | 空 | S3 兼容端点（腾讯云 COS 为 `https://cos.<region>.myqcloud.com`）；`STORAGE_TYPE=s3` 时必填 |
| `S3_REGION` | `auto` | 存储桶地域（腾讯云 COS 如 `ap-guangzhou`） |
| `S3_BUCKET` | 空 | 对象存储桶名称（如 `liyang-1556817663`）；`STORAGE_TYPE=s3` 时必填 |
| `S3_ACCESS_KEY` | 空 | 访问密钥 ID（腾讯云为 `SecretId`）；`STORAGE_TYPE=s3` 时必填，勿提交至 Git |
| `S3_SECRET_KEY` | 空 | 访问密钥 Key（腾讯云为 `SecretKey`）；`STORAGE_TYPE=s3` 时必填，勿提交至 Git |
| `MEDIA_ROOT` | `E:/lunar-sea-media` | 视频、字幕、缩略图、封面与小说派生图的根目录；数据库中保存相对路径。已将 D 盘旧媒体根（books / makeine）复制到 E 盘 |
| `FFMPEG_PATH` | `D:/JianyingPro/11.6.0.14552/ffmpeg.exe` | 管理员添加影视资源时调用的本机 ffmpeg（探测、转封装、抽帧） |
| `NOVEL_PYTHON` | `D:/python_version/python3.14.6/python.exe` | 管理员上传小说时调用的 Python 解释器（需可导入 `scripts/requirements-reading.txt` 依赖） |
| `NOVEL_PYTHONPATH` | `C:/Users/liyang/Desktop/lunar-sea/.cache/pydeps` | 小说导入器额外依赖目录（bs4 / lxml / psycopg / pypinyin / mobi 等） |
| `APP_SCRIPTS_DIR` | `C:/Users/liyang/Desktop/lunar-sea/scripts` | `import_novels.py` 所在目录 |
| `NOVEL_DSN` | `postgresql://lunar_sea:lunar_sea@localhost:5432/lunar_sea` | 小说导入器连接数据库的 DSN（修改数据库账号 / 端口时需同步） |
| `GALLERY_SOURCE_DIR` | `C:/Users/liyang/Pictures/shaft` | 图库原图目录；管理员上传的原图也写入这里 |
| `GALLERY_PUBLIC_DIR` | `C:/Users/liyang/Desktop/lunar-sea/frontend/public/gallery` | 图库展示图 / 缩略图静态目录；管理员上传时在此写入 JPEG 派生图 |
| `GALLERY_TRASH_DIR` | `C:/Users/liyang/Desktop/lunar-sea/.cache/gallery-trash` | 管理员删除图片时原图移入的回收目录（按时间戳 + 短随机目录分组） |

### 前端

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `VITE_API_BASE_URL` | `/api/v1` | 浏览器请求 API 的基础路径；独立部署时改为完整 URL（并配置后端 CORS） |
| `VITE_DEV_PROXY_TARGET` | `http://localhost:8080` | 仅开发服务器代理使用 |

### Docker Compose

见根目录 [.env.example](.env.example)：`POSTGRES_DB`、`POSTGRES_USER`、`POSTGRES_PASSWORD`、`POSTGRES_PORT`、`BACKEND_PORT`、`FRONTEND_PORT`、`CORS_ALLOWED_ORIGINS`，以及可选的云端对象存储变量 `STORAGE_TYPE`、`STORAGE_PUBLIC_BASE_URL`、`S3_ENDPOINT`、`S3_REGION`、`S3_BUCKET`、`S3_ACCESS_KEY`、`S3_SECRET_KEY`。

### 接入腾讯云 COS（云端对象存储部署）

适合小带宽云服务器（如 3Mbps）：静态图片、封面、书内插图、用户头像与视频直接走腾讯云 COS，不占用业务服务器带宽。

1. **存储桶权限**：在腾讯云 COS 控制台将存储桶访问权限设为 **公有读私有写**（公开资源可读，写入需签名鉴权）。
2. **CORS 跨域规则**：在存储桶 **安全管理 → 跨域访问 CORS 设置** 添加规则——来源 `Origin` 填前端访问地址（或调试期填 `*`）、方法勾选 `GET` / `PUT` / `POST` / `HEAD`、`Allow-Headers` 填 `*`、`Expose-Headers` 填 `ETag`（头像前端直传需要 `PUT`）。
3. **环境变量**：在服务器 `.env` 中填入：

```env
STORAGE_TYPE=s3
STORAGE_PUBLIC_BASE_URL=https://<bucket>.cos.<region>.myqcloud.com
S3_ENDPOINT=https://cos.<region>.myqcloud.com
S3_REGION=ap-guangzhou
S3_BUCKET=<bucket>
S3_ACCESS_KEY=<SecretId>
S3_SECRET_KEY=<SecretKey>
```

配置完成后重新启动服务（如 `docker compose up -d --build`）：头像上传会自动走预签名直传 COS，管理员图库上传/删除会同步 COS，播放器也会直接从 COS 拉取视频流。

---

## API 一览

所有业务接口位于 `/api/v1`，成功响应统一为：

```json
{
  "code": 0,
  "message": "ok",
  "data": {},
  "timestamp": "2026-12-21T09:00:00Z"
}
```

失败时 `code` 为 HTTP 状态码，`data` 为 `null`，`message` 给出可读原因。

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/v1/home?limit=6` | 首页聚合：精选、评分榜、最新入库、分类统计 |
| GET | `/api/v1/works` | 内容列表，支持筛选、搜索、排序、分页 |
| GET | `/api/v1/works/{slug}` | 作品详情（含 JSONB 扩展信息与题材） |
| GET | `/api/v1/works/{slug}/related?limit=4` | 同媒介高分推荐 |
| GET | `/api/v1/meta/categories` | 五种媒介及各自内容数 |
| GET | `/api/v1/meta/genres?type=anime` | 题材列表，可按媒介过滤 |
| POST | `/api/v1/auth/register` | 邮箱/用户名注册，自动登录并返回 Bearer 令牌 |
| POST | `/api/v1/auth/login` | 邮箱或用户名登录，返回 Bearer 令牌 |
| GET | `/api/v1/auth/me` | 当前账号信息（需认证） |
| POST | `/api/v1/auth/logout` | 注销当前会话（需认证） |
| PUT | `/api/v1/account/profile` | 更新昵称、用户名、简介、头像与头像底色 |
| POST | `/api/v1/account/avatar/presign` | 申请头像预签名直传 URL（`s3` 模式下返回 `enabled: true` 与临时 PUT 地址；`local` 模式返回 `enabled: false`） |
| PUT | `/api/v1/account/avatar` | 单独更新头像（支持云端 `avatarKey`、data URL 或 `https` 地址）与头像底色 |
| PUT | `/api/v1/account/preferences` | 更新频道偏好、通知与减少动效设置 |
| POST | `/api/v1/account/password` | 修改密码并注销其他会话 |
| GET | `/api/v1/works/{slug}/playback` | 播放页数据：作品详情、剧集、视频源（云端模式含直连 `streamUrl`）与字幕轨 |
| GET | `/api/v1/playback/videos/{id}/stream` | 视频流，本地模式支持 HTTP Range / 206，云端模式返回 302 跳转至对象存储 |
| GET | `/api/v1/playback/subtitles/{id}/vtt` | 字幕转 WebVTT（ASS/SSA/SRT 输入，云端模式自动从对象存储读取） |
| GET | `/api/v1/account/progress/{episodeId}` | 当前用户的观看进度（需认证） |
| PUT | `/api/v1/account/progress/{episodeId}` | 保存当前用户的观看进度（需认证） |
| GET | `/api/v1/reading/books` | 阅海目录，支持 `q` / `category` / `sort`；返回分类计数 |
| GET | `/api/v1/reading/books/{slug}` | 书籍详情：简介、版本信息与完整章节索引 |
| GET | `/api/v1/reading/books/{slug}/chapters/{chapterNumber}` | 章节正文（已清理的阅读 HTML）与前后章编号 |
| GET | `/api/v1/reading/books/{slug}/cover` | 书封 JPEG（从媒体根目录 `books/covers` 读取） |
| GET | `/api/v1/account/reading/progress` | 当前用户全部阅读进度（需认证） |
| GET / PUT | `/api/v1/account/reading/progress/{slug}` | 读取 / 保存某本书的章节与全书进度（需认证） |
| GET | `/actuator/health` | 健康检查（Docker/探针） |

除注册与登录外，账号接口需要请求头 `Authorization: Bearer <token>`；令牌默认会话 24 小时，登录时勾选「记住我」为 30 天。完整字段与示例见 [docs/api.md](docs/api.md#账号与会话)。播放元数据、视频流与字幕接口公开只读；观看进度接口需要登录。

`GET /api/v1/works` 参数：

| 参数 | 类型 | 说明 |
| --- | --- | --- |
| `type` | string | `movie` / `novel` / `anime` / `manga` / `tv` |
| `genre` | string | 题材 slug，如 `scifi`、`healing` |
| `year` | int | 发行年份 |
| `keyword` | string | 匹配标题、原名、主创，最长 80 字符 |
| `status` | string | `completed` / `ongoing` / `upcoming` |
| `featured` | boolean | 是否编辑精选 |
| `page` | int | 从 1 开始，默认 1 |
| `size` | int | 1–48，默认 12 |
| `sort` | string | `latest`（默认）/ `rating` / `year` / `title` |

完整字段、错误码和响应示例见 [docs/api.md](docs/api.md)。

---

## 数据库与种子内容

- `works`：电影、电视剧、小说、番剧、漫画共用的作品表。
- `genres`：题材字典；`work_genres`：作品与题材的多对多关联。
- `works.metadata` 为 `JSONB`，存放各媒介特有的字段，例如电影的片长/导演/演员、电视剧的集数/单集片长/播出平台、小说的字数/章节/出版方、番剧的集数/制作公司/声优、漫画的卷数/连载杂志/受众定位。
- `works.featured` 标记编辑精选；`rating` 与 `rating_count` 支撑评分榜。
- `created_at` 支撑最近入库；`type`、`rating`、`release_year` 等字段建有索引。
- `users` / `user_sessions`：账号资料、偏好 JSONB、PBKDF2 密码哈希与 Bearer 会话摘要；原始令牌不落库。头像以压缩后的 data URL 保存在 `users.avatar_url`。`users.role`（V13，CHECK 为 `USER` / `ADMIN`，默认 `USER`）决定图库管理权限；现有唯一账号 `liyang` 由 V13 迁移设为 `ADMIN`，后续注册账号均为普通 `USER`。
- `user_favorites`：账号与作品的收藏关系表（V7 预留，接口与界面尚未接入）；`pg_trgm` 扩展与三个 GIN 索引支撑当前 `lower(...) LIKE '%关键词%'` 搜索。
- `work_episodes` / `episode_videos` / `episode_subtitles` / `watch_progress`：剧集、相对媒体路径的视频源、字幕轨与逐集观看进度（V8）；媒体字节不存数据库。
- `gallery_categories` / `gallery_images`：图片库的色彩展室与作品元数据（V9 表结构、V10 历史种子、V12 本地导入）；`tone`/`tint`、`palette`、`tags` 保存展室配色与作品取色/标签；`thumbnail_url`、`source_file`、`source_id`、`source_page(s)`、`file_size`、`file_format` 记录派生图与原始文件元数据。图片字节不进入数据库，展示图与缩略图静态托管在 `frontend/public/gallery/` 与 `.../thumbs/`。
- `books` / `book_chapters` / `reading_progress`：阅海藏书、逐章正文（清理后的 HTML）、相对封面路径与逐用户阅读进度（V11）；正文存于 PostgreSQL，封面位于 `MEDIA_ROOT/books/covers`。

所有种子内容（30 部作品、19 个题材、原创 SVG 封面）都来自同一个 JSON 文件：[database/seed/works.json](database/seed/works.json)。修改后运行：

```powershell
python scripts/generate_content_assets.py
```

脚本会同时生成：

1. `backend/src/main/resources/db/migration/V2__seed_content.sql`（既有四种媒介，内容保持冻结）
2. `backend/src/main/resources/db/migration/V5__seed_tv_content.sql`（电视剧种子）
3. `frontend/src/mocks/works.json`
4. `frontend/public/posters/*.svg`

> 迁移已执行过的数据库不要直接改写 `V2` / `V5`。后续新增迁移请使用当前最大版本之后的编号。更多说明见 [database/README.md](database/README.md)。

图片库的初始数据源是 [database/seed/gallery.json](database/seed/gallery.json)：来自本地目录 `C:\Users\liyang\Pictures\shaft` 的 981 幅插画，按画面主色分为绯红 / 琥珀 / 青绿 / 靛蓝 / 墨白 5 个色彩展室。导入与生成流程：

```powershell
# 只读扫描源目录 → 生成/更新前端 public 下的展示图、缩略图，并写入 seed
python scripts/import_local_gallery.py
# 从 seed 生成 V12__import_local_gallery.sql 与 frontend/src/mocks/gallery.json
python scripts/generate_gallery_assets.py
```

原图合计约 2.63 GB，保留在源目录；仓库里是 981 张长边 ≤ 1800 px 的展示 WebP（约 142.7 MB）和 981 张长边 ≤ 520 px 的缩略 WebP（约 22.5 MB）。标题来自原文件名，作者无法从文件名判断时如实标为「未署名」，调色板与色系由像素计算。`V10` 与 `scripts/generate_gallery_art.py` 仅作为历史占位展保留；`V12` 已执行，后续结构性迁移从 `V14+` 继续（V13 是用户角色），不要改写已应用的迁移。色彩分室规则、字段说明与素材工作流详见 [docs/gallery.md](docs/gallery.md)。

### 管理员图库管理（V13）

- **角色**：`users.role` 默认 `USER`；V13 把数据库中唯一现有账号 `liyang` 设为 `ADMIN`。登录后的 `/api/v1/auth/me` 返回 `role`，前端账号页显示「管理员」徽章与「图库管理」入口（`/gallery?manage=1`）。
- **管理界面**：仅当后端返回 `ADMIN` 时，图库页工具栏下方出现管理员条——「添加图片」（可多选，逐张上传并显示进度 / 结果 / 失败原因）与「管理图片 / 退出管理」。管理模式下每张卡片右上角出现删除按钮，点击后弹出二次确认（默认焦点在「取消」，`Esc` 可关闭）；确认后图库立即刷新，展室数量同步更新。
- **添加**：`POST /api/v1/admin/gallery`（`multipart/form-data`，`file` 必填，`title` 可选，单张 ≤ 40MB），支持 JPG / PNG / GIF / WebP；服务端读取 EXIF 方向、生成展示 JPEG（长边 ≤ 1800）与缩略 JPEG（≤ 520）、计算调色板与色彩展室。原图写入 `GALLERY_SOURCE_DIR`（同名冲突时自动加短后缀），标题取文件名前缀或自定义标题，`slug` 为 `upload-{12位随机}`，新图排在策展顺序最前。
- **删除**：`DELETE /api/v1/admin/gallery/{slug}`（需管理员 Bearer）删除数据库记录与 `frontend/public/gallery` 下的展示图 / 缩略图，并把原图从 `GALLERY_SOURCE_DIR` 移到 `GALLERY_TRASH_DIR/{时间戳}-{短随机}/{原文件名}`，可手动恢复；不会直接清空原图。
- **权限边界**：`/api/v1/admin/**` 全部经过 `AuthInterceptor`；匿名请求 `401`，普通 `USER` 请求 `403`（「只有管理员可以管理图库」）。前端隐藏按钮只是体验，后端 `GalleryAdminService` 每次都会校验数据库角色。浏览器离线演示账号固定为 `USER`，不显示管理入口。
- **集成测试**：`GalleryAdminIntegrationTest` 3 个测试覆盖角色默认 `USER` / 管理员 `/auth/me`、匿名与普通用户 403/401、真实 multipart PNG 上传（1200×2400 → 900×1800 展示 + 260×520 缩略）、WebP 上传、无效内容 400、删除后数据库 / 派生图 / 原图回收与分类数量恢复。

### 本机媒体库：电影、电视剧与番剧

媒体根已迁到 **`E:/lunar-sea-media`**（可用 `MEDIA_ROOT` 覆盖）：原 `E:/lunar-sea-media` 的 `books/` 与 `makeine/` 已完整复制到新根，数据库里的相对路径不变；`E:/lunar-sea-media` 旧副本保留未删。管理员新导入的派生文件同样写入 E 盘媒体根，E 盘剩余空间足以容纳全部转封装文件。

| 类型 | 作品（slug） | 原始位置（未改动 / 未复制进仓库） | 当前可播放资源 |
| --- | --- | --- | --- |
| 电影 | 料理鼠王 `ratatouille-2007` | `D:\电影\[料理鼠王].Ratatouille.2007...\Ratatouille.2007...mkv` | 1 个 1080P H.264 源（1920×800，111 分钟，AAC 立体声）；3 条字幕轨：简体中文（默认）/ 简英双语 / English（来自同目录 SRT，原为 GB18030 / UTF-16） |
| 电影 | 海底总动员 `finding-nemo-2003` | `D:\电影\[海底总动员].Finding.Nemo.2003...\Finding.Nemo.2003...mkv` | 1 个 1080P H.264 源（1920×1080，101 分钟，AAC）；1 条简体中文字幕（单语 ASS，UTF-16 → UTF-8；转换器对无 `*_CH` 样式的单语 ASS 回退全部 Dialogue） |
| 电视剧 | 爱情公寓 第五季 `ipartment-season-5` | `D:\电视剧\爱情公寓 第五季 (2020) 4K 高码` | 已完成 2 集（S05E01/E02，4K HEVC + AAC）；`.qkdownloading` 的 E05/E07 未完成文件被忽略；状态 ongoing |
| 番剧 | 败犬女主太多了！ `makeine-too-many-losing-heroines` | `E:\番剧\败犬女主\...`（原 D 盘原始目录已移动到 E 盘） | 沿用旧流程已生成的 12 话 1080P HEVC MP4 + 简繁 ASS 字幕（媒体根迁移到 E 后数据库相对路径继续有效） |
| 番剧 | 雾山五行 `fog-hill-of-five-elements` | `E:\番剧\雾山五行 2季全 4K` | 已完成 3 集（S01E01–E03，4K HEVC / 10-bit + AAC）；S02E04–E07 的 `.qkdownloading` 未完成文件未入库；状态 ongoing |

当前 live 数据库为 **35 部作品**（30 部虚构种子 + 5 部真实本地片源）、**19 集 / 19 个视频源 / 28 条字幕轨**。播放链路：

- 新增影视由 `MediaAdminService` / `MediaTranscoder` 处理：ffmpeg 探测时长 / 分辨率 / 编码与音轨；视频流 `-c:v copy` 无损复制（HEVC 用 `hvc1`、H.264 用 `avc1`），只保留视频 + 一条音轨（优先中文；同条件时优先可直接复制的 AAC，否则转 AAC 192k 立体声），`-movflags +faststart` 生成可快速起播的 MP4。
- 派生布局：`E:/lunar-sea-media/library/{movie|tv|anime}/{slug}/sXXeYY/video.mp4`、`covers/{slug}.jpg`（480×720 竖版海报）、`thumbnails/{slug}/sXXeYY.jpg`（640×360 剧集缩略图）、`subtitles/{slug}/sXXeYY.{language}.{srt|ass|ssa|vtt}`（统一转 UTF-8）。原始视频/字幕一直留在 D/E 盘源目录，不会被修改。
- 新封面与缩略图由 `GET /api/v1/playback/work-cover/{slug}`、`GET /api/v1/playback/episodes/{slug}/{season}/{episode}/thumbnail` 从媒体根读取；播放/字幕继续用 `/api/v1/playback/videos/{id}/stream`（支持 Range 206）与 `/api/v1/playback/subtitles/{id}/vtt`。作品详情页的片源提示按实际首个视频的清晰度、编码与字幕标签动态显示，不再写死 1080P / 简繁。
- `makeine` 的 12 话记录来自 [database/local/makeine_import.sql](database/local/makeine_import.sql)（非 Flyway）；其余 4 部由管理员资源接口写入同一个 `works / work_episodes / episode_videos / episode_subtitles` 结构。Makeine 的 9.1 分 / 16.8 万评分是早期页面展示占位数据；新增电影写了 8.7 / 8.4，电视剧与番剧未填评分（默认 0），都不是实时评分源。

### 管理员资源管理页面

登录管理员账号后进入 [http://localhost:5173/admin/resources](http://localhost:5173/admin/resources)（账号主页侧栏「资源管理」）：

- **添加影视资源**：选择 电影 / 电视剧 / 番剧，填写标题、本机文件或文件夹路径，可选原名、slug、年份、评分、导演/监督、地区、状态、语言、主演/声优、制作/播出平台、题材与简介。电影填写单个视频文件（例如 `D:\电影\...\xxx.mkv`），电视剧与番剧填写剧集文件夹（例如 `D:\电视剧\...`、`E:\番剧\...`）。提交后同步完成探测、转封装、封面/缩略图、字幕导入，页面显示结果与「去播放 / 查看详情」链接；4K 大文件请保持页面打开直至完成。
- **添加小说资源**：选择 `.epub / .txt / .azw3 / .pdf` 上传（≤120MB）；后端把文件保存到 `E:/lunar-sea-media/novel-uploads/` 并调用 `scripts/import_novels.py` 导入，自动提取书名 / 作者 / 章节 / 封面 / 插图，结果链接直达 `/books/{slug}`。
- 仅 `ADMIN` 可访问：前端路由守卫对普通用户跳回账号页、游客跳登录；`POST /api/v1/admin/media/videos`、`POST /api/v1/admin/media/novels` 由 `AuthInterceptor` + 服务层角色校验，匿名 401、普通用户 403。完整接口、限制、存储与排障见 [docs/media-admin.md](docs/media-admin.md)。

### 本机小说：阅海

原始文件位于 `D:/小说`，共 **120 个文件（110 EPUB、5 TXT、4 AZW3、1 PDF，约 0.67 GB）**，原始文件没有改动。逐本解析后，当前 live 数据库接纳了 **120 本、31,633 章、102,196,603 字**；逐项数字以 live 数据库为准（历史报告在 `.cache/reading_import_report.json`）。生成物在媒体根目录：

- `E:/lunar-sea-media/books/covers/{slug}.jpg`：480×720 渐进 JPEG，120 张约 8.8 MB。优先提取 EPUB / AZW3 自带封面或 PDF 首页；没有封面的 TXT 由 Pillow 生成「月海藏书」版式封面。
- `E:/lunar-sea-media/books/illustrations/{slug}/{hash}.webp`：EPUB 书内插图，3,375 张（约 171.0 MB，69 本书）；长边 ≤1600、WebP quality 82，内容哈希即文件名。卷首彩页 / 整页图版和文字内嵌图都由章节 HTML 的 `figure` 引用。
- 藏书正文存入 `books` / `book_chapters`（不是文件拷贝）。每本书保留标题、作者、简介、门类、章节数、字数与预计阅读时长；每章存清理后的受控 HTML 和字数。原始文件名 / 相对封面路径只供后端定位，不出现在 API 中。
- 章节解析：EPUB 读取 OPF / Nav / NCX 并按书脊与 TOC 锚点切章；AZW3 先转为临时 EPUB；TXT 按「第 N 章 / 数字章节 / 分隔线标题」逐级探测；PDF 按书签目录与页范围合并段落。会跳过版权 / CIP、目录转储、站点广告、模板制作说明与封面页，清理重复章标题与超长续页。

导入脚本是 [scripts/import_novels.py](scripts/import_novels.py)，Python 依赖在 [scripts/requirements-reading.txt](scripts/requirements-reading.txt)（`beautifulsoup4`、`lxml`、`Pillow`、`pypinyin`、`psycopg[binary]`、`PyMuPDF`、`mobi`）。安装依赖后，在仓库根目录执行：

```powershell
python -m pip install -r scripts/requirements-reading.txt
python scripts/import_novels.py
python scripts/import_novels.py --dry-run --match 人类简史   # 只预览
```

默认来源、媒体根与数据库连接可由 `--source` / `--media-root` / `--dsn` 覆盖（对应 `NOVEL_SOURCE`、`MEDIA_ROOT`、`NOVEL_DSN`）。脚本是**幂等的 upsert**：不会清空用户、观看进度或其他作品；重建数据库时在 Flyway 到 V11 后再执行一次导入即可。完整设计、解析取舍与依赖说明见 [docs/reading.md](docs/reading.md)。

> 阅读页以文字为主：EPUB 既有封面与 PDF 首页会被用作书封，但书内插图不会被复制到阅读正文，复杂图表会降级成段落。PDF 不是固定版式 PDF 阅读器；TXT / 个别 EPUB 的章节标题来自启发式识别，可能有少量标题或页码噪声。

---

## 测试与构建

```powershell
# 后端：Flyway + JPA/JSONB + 服务层 + 真实 HTTP + CORS + 健康检查
cd backend
.\mvnw.cmd test

# 前端：类型检查 + 生产构建
cd frontend
npm run type-check
npm run build
```

- 后端测试使用 `io.zonky.test:embedded-postgres` 启动临时 PostgreSQL，不依赖 Docker 或本机数据库；首次运行会下载约几十 MB 的数据库二进制文件。
- 已验证结果：后端 45 个测试全部通过（7 个内容测试 + 8 个账号测试 + 5 个图库测试 + 3 个图库管理测试 + 4 个播放测试 + 4 个阅读测试 + 3 个媒体资源管理测试 + 3 个私人日记测试 + 8 个对象存储单测与集成测试）；前端 `vue-tsc` 与 Vite 构建通过。
- 前端生产构建产物在 `frontend/dist`，后端可执行 JAR 在 `backend/target/lunar-sea-api.jar`。

### 手动冒烟

```powershell
curl http://localhost:8080/api/v1/home
curl "http://localhost:8080/api/v1/works?type=movie&sort=rating"
curl http://localhost:8080/api/v1/works/ratatouille-2007
curl http://localhost:8080/api/v1/works/ratatouille-2007/playback
curl http://localhost:8080/api/v1/works/ipartment-season-5/playback
curl http://localhost:8080/api/v1/works/fog-hill-of-five-elements/playback
curl http://localhost:8080/api/v1/gallery?category=verdant&orientation=landscape
curl http://localhost:8080/api/v1/gallery/categories
curl http://localhost:8080/api/v1/reading/books
curl "http://localhost:8080/api/v1/reading/books?q=人类简史&category=humanities"
curl http://localhost:8080/api/v1/reading/books/ren-lei-jian-shi-you-wa-er-he-la-li-05e4dd12
```

`frontend/` 的 Vite 配置会把 `/api` 转发到 `http://localhost:8080`，因此前端代码中始终保持 `/api/v1` 的相对路径。

---

## 设计说明

**内容建模**

五种媒介的共性（标题、原名、简介、评分、主创、年份、地区、题材、封面、精选）进入 `works` 公共列，差异字段进入 `metadata`。这样既能在首页、搜索、榜单中跨媒介统一查询，又不必为每种媒介维护五套近似表。未来如果某类内容出现强关系型字段（例如剧集分集、小说章节正文），可以为该类内容增加独立子表，不破坏现有目录接口。

**后端**

按功能组织（`content`、`account`）而不是按技术层平铺；统一响应包裹与异常处理放在 `common`，方便后续增加 `library`、`review` 等模块。列表查询使用 JPA Specification 组合条件，排序字段白名单校验，分页与响应结构由后端统一。

**账号**

账号模块使用 PBKDF2-HMAC-SHA256 保存密码哈希；登录成功后签发随机不透明 Bearer 令牌，数据库只保存令牌的 SHA-256 摘要。注册、登录、当前账号、资料、偏好、改密与登出都通过统一的 `ApiResponse` 返回；请求体使用 Bean Validation，邮箱与用户名的唯一性由数据库小写索引兜底。当前未引入 Spring Security，而是用 MVC 拦截器保护 `/auth/me`、`/auth/logout` 与 `/account/**`。每次登录会顺带清理过期会话，另有每小时运行的定时清理任务；V7 还给关键词搜索加了 `pg_trgm` GIN 索引。

**前端**

没有引入通用 UI 组件库，视觉系统由 tokens、字体与组件样式构成，方便做出独特气质。列表状态以 URL 查询参数为唯一数据源，刷新、分享链接和浏览器前进后退都能还原筛选条件。API 层仅在网络失败或 5xx 时回退到示例数据；4xx（参数错误、作品不存在）会如实展示。

账号界面采用与内容频道一致的浅色工具感：登录/注册页与账号主页复用同一套输入框、标签、卡片与消息样式。`stores/auth.ts` 同时支持真实后端会话与浏览器本地演示账号：后端不可达时自动切换本地账号；后端恢复后普通登录/注册走真实 API，也可手动点击「用演示账号进入」体验本地模式。资料头像在浏览器端裁剪压缩为 256×256 后保存；账号偏好（频道、减少动效、通知项）写入账号并在登录状态下持久化，其中频道偏好会影响首页频道顺序、减少动效会立即应用到全局。

**播放**

播放页（`PlayView.vue`）与自定义播放器不使用视频组件库，采用「左侧 16:9 播放器 + 作品标题/简介，右侧选集与作品信息」的仿 B 站式双栏布局；小屏幕下选集落到下方。播放器自己实现 Range 进度、缓冲、音量、倍速、字幕、宽屏与全屏，点击画面或键盘（空格 / 方向键 / M / F）均可操作；一集结束自动倒计时进入下一集。后端 `PlaybackService` 使用 `StreamingResponseBody` 手工响应 `Range` 请求（206 / 416），`SubtitleConverter` 把 ASS/SSA/SRT 转成 WebVTT，再用 `dialogue-N`、`top-N`、`song-N`、`note-N` 作为 cue id；前端据此把字幕渲染成白字描边、顶部小字、片尾歌词和译注，而不用浏览器默认字幕外观。片源为 HEVC 10-bit，当前仅保证桌面 Chrome / Edge；需要更广的浏览器支持时可在 `episode_videos` 增加 H.264 源。

**阅读**

「阅海」把阅读页做成了一册放在灯下的日式文库本：从书架、详情走进书桌，桌面足够宽时显示**双页摊开**，窄屏 / 矮屏自动变为**单页翻阅**；也可以切到**长卷竖读**，让纸页向下连续滚动。书壳是布面精装，纸页有细纸纹、叠页边、中缝阴影与丝带状书签；每章先出现一页左右对开的衬页与章扉页，然后才是正文的左页眉（书名）、右页眉（章名）和底部页码。页面由两栏连续正文跨页流动，插画是真正的整页纸面，而不是网页里的长图。

阅读路由（`/read/:slug/:chapter?`）由 `DefaultLayout` 识别 `meta.immersive` 后隐藏全站导航与页脚。正文使用 Noto Serif SC / Noto Sans SC，默认 19px / 1.95 倍行距、段首 2em 缩进、两端对齐，可调 15–25px、三档行距、宋 / 黑体与 60–100% 的书本大小（默认 92%）；「月白 / 羊皮纸 / 青瓷 / 夜航」四套主题会一起改变书桌灯光、书壳、纸张、墨色、页码和抽屉颜色。分页由浏览器按实际字体与页面尺寸测量：字号、字体、行距、书本大小、模式或窗口变化后，会按当前章内比例重新落页。底部胶囊工具条提供上一页 / 下一页、页码、目录与版式；**鼠标滚轮向下 / 向上翻页**，键盘 ← / →、PageUp / PageDown、触屏左右滑也都可以翻页，翻到章末再翻自动进入下一章。竖读模式下，滚轮与 PageUp / PageDown 按原生方式向下滚动，底部改为上一章 / 进度 / 下一章。**切章不重建阅读器**：`App.vue` 的 RouterView 在 reader 路由只用 slug 作 key，ReaderView 监听章号并原地替换正文；分页测量和页码定位在下一帧绘制前完成，所以不会出现 loading 骨架或半排版页闪烁。

进度按字符权重计算（不是按章节数均分），并以可见正文页的比例（竖读时为滚动比例）作为章内进度，写入账号或本机存储；从书详情进入或刷新当前章时会恢复到最后一次翻开的那一页 / 滚动位置并给出轻提示。读完当前章 ≥98.5% 后「继续阅读」自然进入下一章；读到全书 99.5% 时回到第一章重读。目录可搜索并按 60 / 200 章分批展开，3,800+ 章的大部头也不会一次渲染全部节点。导入时会过滤广告、版权页与目录转储，同时保留 `p`、`h2`、`h3`、`blockquote`、`pre` 和受控的 `figure` 等安全标签并用文本转义生成正文。

EPUB 的插画和卷首彩页会从 XHTML / SVG 的原始 DOM 顺序中提取，经 Pillow 压成 WebP 并写入 `MEDIA_ROOT/books/illustrations/{slug}`；文字很少的独立插图页是独占一页的 `.ln-plate`，文字较多的内嵌图是留在正文流中的 `.ln-inline`。导入器会用内容哈希去重、限制长边 ≤1600，并移除在最终章节中重复出现三次以上的站点 logo / 章首装饰图，以及 alt 为 `logo` / `topimg` / `pp` 等站点标记的图。封面仍是 480×720 JPEG，章节 HTML 通过 `/api/v1/reading/books/{slug}/images/{hash}.webp` 读取图版。

**视觉**

整体采用类似 JetBrains New UI 的浅色工具感：浅灰页面底、纯白面板、1px 细线、6–8px 小圆角与单一蓝色强调；标题使用 Inter / Noto Sans SC，评分与元数据使用 JetBrains Mono。页面去掉了旧版暗色主题的颗粒、径向光晕、月亮星轨、幽灵字、倾斜海报和长入场动效，保留海报本身作为内容色彩来源，并用电影蓝、小说琥珀、番剧绿、漫画紫、电视剧砖红作为频道标识色。登录页与账号主页延续同一套克制的组件语言。

**可访问性**

语义化地标、跳转链接、可见焦点、表单标签、`aria-current` / `aria-expanded`、图片替代文本、滚动入场动画与 `prefers-reduced-motion` 降级均已覆盖；移动端菜单在打开时锁定背景滚动，并支持 `Esc` 关闭。

---

## 后续演进

建议按这个顺序继续：

1. **片单与收藏**：基于 V7 已建好的 `user_favorites` 表接入收藏接口与「我的片单」界面；同时补充邮箱验证、找回密码与 OAuth 登录。
2. **书与片源的可持续管理**：把本地导入、转码与字幕转换沉淀为带校验报告的入库后台，支持多清晰度与更多片源；为阅海补上书签 / 划线 / 批注、全文搜索与按需离线缓存；再补版权与地区校验。
3. **互动**：评分、短评、讨论区；为榜单增加时间窗口与去重策略。
4. **后台**：内容管理、审核发布、海报上传（对象存储）。
5. **搜索升级**：关键词补全、拼音/别名、PostgreSQL 全文检索或独立搜索服务。
6. **可观测性**：结构化日志、指标、链路追踪；为生产环境拆分公开与内部健康端点。

更细的模块边界、请求流与扩展建议见 [docs/architecture.md](docs/architecture.md)。

---

## 验证记录

| 项目 | 命令 | 结果 |
| --- | --- | --- |
| 后端测试 | `.\mvnw.cmd test`（嵌入式 PostgreSQL 14.25） | 45 / 45 通过（7 内容 + 8 账号 + 5 图库 + 3 图库管理 + 4 播放 + 4 阅读 + 3 媒体资源管理 + 3 私人日记 + 8 对象存储单测与集成测试） |
| 前端类型检查 + 构建 | `npm run build` | 通过 |
| 浏览器端联调 | Chrome 无头浏览器，Vite → Spring Boot → PostgreSQL | 首页、搜索、筛选、分页、详情、相关推荐、404、移动端菜单通过 |
| 图库联调 | `python scripts/import_local_gallery.py` + Chrome 无头浏览器（Vite → Spring Boot → PostgreSQL，真实 981 幅本地图库） | V12 迁移成功；5 个色彩展室 345 / 156 / 49 / 220 / 211 共 981 幅；桌面 1440×1000 首屏 48 幅、5 列无横向溢出、滚动自动追加到 96 幅；琥珀 156 幅、琥珀 + 方图 9 幅、`スズラン` 10 幅、`1709094406581.gif` 命中唯一动图；灯箱真实档案 / 调色板 / 方向键 / `Home` `End` / `Esc` 正常；390×844 两列无溢出；API 阻断时完整 mock 降级正常；无 console error 或失败请求 |
| 管理员图库联调 | Chrome 无头浏览器（真实后端 V13 + 临时管理员/普通用户会话） | 账号页显示管理员 / 图库管理入口；`?manage=1` 自动进入管理模式；上传真实 PNG：981→982、新图置顶且灯箱显示「由管理员上传」/ PNG、派生 JPEG 可读；卡片删除确认后 982→981、原图完整移入回收目录、派生图与数据库记录消失；退出管理模式后删除按钮消失；390×844 管理条无溢出；匿名与普通 USER 均看不到管理条 / 删除按钮且管理 API 返回 403；测试后临时用户 / 会话 / 上传文件已清理，数据库恢复 1 个 ADMIN 账号 + 981 幅 |
| 账号联调 | Chrome 无头浏览器（真实 API 与本地演示两条路径） | 注册、登录、资料与头像保存、偏好保存、改密、退出与重新登录通过 |
| 播放联调 | Chrome 无头浏览器，真实后端 + Range 流 + HEVC 源 | 详情页「立即播放」、播放、简/繁字幕切换、关闭字幕、1.25× 倍速、切换第 2 话、断点续播、宽屏、移动端布局均通过；登录账号的逐集进度写入 `watch_progress` |
| 阅海导入 | `python scripts/import_novels.py --match .epub` + 装饰图补导 | 110 / 110 EPUB 成功；最终 120 本书、31,633 章、3,375 张 WebP 插图、120 张 JPEG 封面；媒体引用与文件一致 |
| 阅读联调 | Chrome 无头浏览器，真实后端 + 120 本藏书 | 阅海筛选 / 搜索 / 空状态、书籍详情、目录搜索、纸色 / 字体 / 字号 / 行距、书本大小 92%→82%→92%、自动 / 双页 / 单页 / 竖读模式、鼠标滚轮翻页、竖读滚动与刷新恢复、模式切换保留位置、双页 / 单页重排、插图页、本地续读、跨章翻页、登录账号进度写入 `reading_progress` 并在清空本机存储后从账号恢复；390px 移动端无横向溢出 |
| Docker Compose | 配置已提供 | 当前环境无 Docker，未执行容器构建 |

> 种子内容中的片名、作者、演员与简介均为虚构；封面为脚本生成的原创 SVG，不涉及第三方版权素材。
