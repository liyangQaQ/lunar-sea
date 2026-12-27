# 数据库说明

## 表结构

| 表 | 用途 |
| --- | --- |
| `works` | 电影、电视剧、小说、番剧共用的作品表 |
| `genres` | 题材字典（V14 后 18 个） |
| `work_genres` | 作品与题材的多对多关联 |
| `books` | 阅海藏书（120 本本机导入）：书目、简介、分类、封面相对路径与统计 |
| `book_chapters` | 每本书的章节正文（清理后的 HTML）与字数 |
| `reading_progress` | 每个登录用户的逐书阅读进度（章节号、章内比例、字符加权百分比） |

### `works`

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `id` | `BIGINT` identity | 主键 |
| `slug` | `VARCHAR(160)` unique | URL 标识 |
| `type` | `VARCHAR(16)` | `movie` / `novel` / `anime` / `tv`，由 check 约束限制（`tv` 由 V3 迁移加入，`manga` 由 V14 移除） |
| `title` | `VARCHAR(200)` | 中文标题 |
| `original_title` | `VARCHAR(300)` | 原名 / 英文名 |
| `tagline` | `VARCHAR(300)` | 一句话文案 |
| `summary` | `TEXT` | 简介 |
| `cover_url` | `TEXT` | 封面路径或 URL |
| `release_year` | `INTEGER` | 发行年份 |
| `status` | `VARCHAR(20)` | `completed` / `ongoing` / `upcoming` |
| `rating` | `NUMERIC(3,1)` | 0–10 |
| `rating_count` | `INTEGER` | 评分人数 |
| `creator` | `VARCHAR(120)` | 导演 / 作者 / 监督（电视剧与电影相同，为导演） |
| `region` | `VARCHAR(64)` | 地区 |
| `metadata` | `JSONB` | 媒介特有信息 |
| `featured` | `BOOLEAN` | 编辑精选 |
| `created_at` | `TIMESTAMPTZ` | 入库时间 |
| `updated_at` | `TIMESTAMPTZ` | 更新时间 |

索引：

- `idx_works_type(type)`
- `idx_works_release_year(release_year DESC)`
- `idx_works_rating(rating DESC, rating_count DESC)`
- `idx_works_created_at(created_at DESC)`
- `idx_works_featured(featured) WHERE featured = TRUE`
- `idx_work_genres_genre_id(genre_id)`

### `genres`

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `id` | `BIGINT` identity | 主键 |
| `slug` | `VARCHAR(64)` unique | 题材标识 |
| `name` | `VARCHAR(64)` | 中文名 |

### `work_genres`

`work_id` 与 `genre_id` 复合主键，两侧外键均 `ON DELETE CASCADE`。

## metadata 示例

```jsonc
// movie
{ "runtimeMinutes": 118, "director": "林知夏", "cast": "周青 / 陈野 / 许照", "language": "汉语普通话" }

// tv
{ "episodes": 24, "episodeMinutes": 45, "director": "温言", "cast": "周青 / 叶澄 / 宋知意", "network": "星潮卫视", "language": "汉语普通话" }

// novel
{ "wordCount": "28.4 万字", "chapters": 86, "serialization": "连载中", "publisher": "潮汐文艺" }

// anime
{ "episodes": 12, "studio": "拾光映画", "season": "2026 冬", "director": "顾川", "voiceCast": "花守凛 / 夏川遥 / 内海彻" }

```

键顺序由 JSONB 决定，前端详情页按 `src/config/catalog.ts` 中的 `METADATA_ORDER` 重新排序展示。

## 迁移

迁移文件位于 `backend/src/main/resources/db/migration/`：

1. `V1__init_content_schema.sql`：建表、约束、索引（首批四种媒介）。
2. `V2__seed_content.sql`：19 个题材、首批 24 部作品（movie / novel / anime / manga）、48 条作品-题材关联；由脚本生成，内容保持冻结，文件头有提示。
3. `V3__add_tv_type.sql`：把 `tv` 加入 `works_type_check` 约束。
4. `V5__seed_tv_content.sql`：6 部电视剧（ID 25–30）、16 条作品-题材关联；由脚本生成。
5. `V6__create_accounts.sql`：账号与会话表（`users`、`user_sessions`）。V4 编号保留未用。
6. `V7__harden_catalog_and_favorites.sql`：`user_favorites` 收藏表、`pg_trgm` 扩展与三个 GIN 搜索索引、7 条 CHECK 约束，并把 `users.preferences` 的数据库默认值与应用默认值对齐。
7. `V8__create_playback_tables.sql`：`work_episodes`（剧集）、`episode_videos`（片源，路径相对 `app.media.root`）、`episode_subtitles`（字幕轨，保存相对路径与格式）、`watch_progress`（登录用户的逐集播放进度）；不保存媒体字节。
8. `V9__create_gallery.sql`：`gallery_categories` / `gallery_images`，图片库的展室与作品元数据。
9. `V10__seed_gallery.sql`：历史占位展的种子（6 个主题展室 × 4 幅生成图）；已被 V12 替换，保留不动以维持 Flyway 历史。
10. `V11__create_reading_library.sql`：`books`、`book_chapters`、`reading_progress`。书籍 slug 唯一，章节以 `(book_id, chapter_number)` 唯一，进度以 `(user_id, book_id)` 唯一；封面相对路径对应 `app.media.root`，正文为清理后的 HTML 文本。另加标题 / 作者 `pg_trgm` 索引、精选排序索引与进度更新时间索引。
11. `V12__import_local_gallery.sql`：本地图库导入。给 `gallery_images` 增加缩略图与原文件元数据列，清空旧占位展，写入 5 个色彩展室（绯红 345 / 琥珀 156 / 青绿 49 / 靛蓝 220 / 墨白 211）与 981 幅作品。生成自 `database/seed/gallery.json`，不要手工改写已应用的迁移。
12. `V13__add_user_role.sql`：`users` 增加 `role VARCHAR(16) NOT NULL DEFAULT 'USER'` 与 CHECK（`USER` / `ADMIN`）；现有唯一账号 `liyang` 设为 `ADMIN`。之后注册账号默认 `USER`，前端 / API 以该持久化角色判断图库管理权限。
13. `V14__remove_manga_catalog.sql`：下线漫画目录，删除 6 部漫画作品及其题材关联、清理无引用的题材和账号偏好中的 `manga`，并把 `works_type_check` 收紧为 `movie` / `novel` / `anime` / `tv`。

### 本机番剧数据（非 Flyway）

[database/local/makeine_import.sql](local/makeine_import.sql) 是本机《败犬女主太多了！》的 12 话导入脚本：新增 1 部作品（类型 anime）、12 集、12 个 1080P HEVC 视频源、24 条字幕（简 / 繁）和 4 个题材关联。它**不由 Flyway 自动执行**，所以测试与种子数据库仍然是 30 部作品；重置本地数据库后、Flyway 到 V11 完成时，手动执行：

```powershell
psql -U lunar_sea -d lunar_sea -f database/local/makeine_import.sql
```

脚本全部是 upsert，只改动 Makeine 的作品/剧集/片源/字幕与题材关联，不清空 `users` 或 `watch_progress`。媒体相对路径对应 `D:/lunar-sea-media/makeine`（`MEDIA_ROOT` 可覆盖）。

### 本机小说数据（导入器，不进入 Flyway）

`D:/小说` 的 120 个原始电子书文件（110 EPUB + 5 TXT + 4 AZW3 + 1 PDF）通过 [scripts/import_novels.py](../scripts/import_novels.py) 导入 `books` / `book_chapters`。它们**不写入 Flyway 种子**，所以测试数据库和全新环境默认没有这些个人藏书；当前本机 live 数据库有 **120 本书、约 3.16 万章、约 1.02 亿字、120 张封面**。所有书按九个策展门类分为：轻小说 40、言情 32、幻想 19、财经 10、人文 8、成长 7、科幻 2、文学 1、科普 1。

```powershell
# 只需在导入机安装（不影响后端运行）
python -m pip install -r scripts/requirements-reading.txt

# 解析、清理、生成封面并 upsert 到 live 数据库
python scripts/import_novels.py

# 只预览某一本，不写数据库或封面
python scripts/import_novels.py --dry-run --match 人类简史
```

- 默认来源 `D:/小说`、媒体根 `D:/lunar-sea-media`、DSN `postgresql://lunar_sea:lunar_sea@localhost:5432/lunar_sea`，分别可用 `--source` / `--media-root` / `--dsn` 覆盖（也可用 `NOVEL_SOURCE`、`MEDIA_ROOT`、`NOVEL_DSN` 环境变量）。导入报告写到 `.cache/reading_import_report.json`。
- 章节写入已清理的 HTML，封面写入 `D:/lunar-sea-media/books/covers/{slug}.jpg`（480×720 JPEG，内嵌封面优先；TXT 等无封面文件由 Pillow 生成「月海藏书」版式封面）。正文、标题、作者与 slug 的生成规则见 [docs/reading.md](../docs/reading.md)。
- 脚本**幂等**：以 slug + `(book_id, chapter_number)` upsert，重跑不会重复数据，也不会改动 `users`、`user_sessions`、`watch_progress` 与 `reading_progress`。因为删除了少部分前页后章节号会重排，已有阅读进度可能落在相近位置；如需完全重定位，可让用户从目录重选。脚本只改动小说表，不会动 Makeine 或种子作品。
- 重置数据库后：Flyway 到 V11 → 执行上面的 Makeine SQL（如需本机片源）→ 运行一次 `python scripts/import_novels.py`。原始小说文件不会被修改；媒体根目录也不随仓库分发。

Flyway 在应用启动时自动执行。Hibernate 配置为 `ddl-auto: validate`，只校验实体与表结构是否匹配，不会修改结构。

重置本地数据库：

```sql
-- 开发环境；会丢失该 schema 下所有数据
DROP SCHEMA public CASCADE;
CREATE SCHEMA public;
```

Docker Compose 中则使用 `docker compose down -v` 清除数据卷。

## 种子内容工作流

单一数据源：[database/seed/works.json](seed/works.json)

```json
{
  "categories": [],
  "genres": [],
  "works": [
    {
      "id": 1,
      "slug": "letters-from-the-tide",
      "type": "movie",
      "title": "潮汐来信",
      "genres": ["drama", "romance"],
      "metadata": {},
      "art": { "motif": "waves", "bg": "#0c2c33", "light": false }
    }
  ]
}
```

`art` 仅用于生成封面，不会进入 API 响应或数据库。

运行：

```powershell
python scripts/generate_content_assets.py
```

输出：

| 文件 | 说明 |
| --- | --- |
| `backend/src/main/resources/db/migration/V2__seed_content.sql` | Flyway 基础种子 SQL（仅 movie / novel / anime / manga） |
| `backend/src/main/resources/db/migration/V5__seed_tv_content.sql` | Flyway 电视剧种子 SQL（`tv`） |
| `frontend/src/mocks/works.json` | 前端离线演示数据 |
| `frontend/public/posters/*.svg` | 30 张原创封面 |

注意：

- 脚本只生成 `V2` 与 `V5`，且 `V2` 只包含既有四种媒介，因此新增 `tv` 内容不会改动已发布的 V2 checksum。
- 只有在 `V2` / `V5` 尚未被任何需要保留的数据库执行过时，重新生成对应文件才是安全的。
- 已进入共享/生产环境后，请新增 `V9__...sql` 迁移来做内容增删改；同时更新种子 JSON，让脚本只用于后续生成新的迁移或前端 mock。
- 当前作品的片名、作者、演员、出版社、电视剧/番剧制作公司等均为虚构，仅用于演示。

## 查询语义（与后端保持一致）

- 关键词匹配：`title`、`original_title`、`creator` 的不区分大小写包含匹配；不搜索 `summary`。
- 默认排序：`created_at DESC, id DESC`。
- 评分排序：`rating DESC, rating_count DESC`。
- 年份排序：`release_year DESC, id DESC`。
- 题材筛选使用 `JOIN work_genres` 与 `SELECT DISTINCT`，避免多题材作品重复出现。
