# 阅海 · 本地阅读

> 把夜晚翻到下一页。

「阅海」是月海的本地书房，和首页的电影 / 番剧片单、Makeine 播放页及图片库并列，从顶部导航 **阅海** 进入（`/books`）。它把 D 盘的 120 个小说文件变成可搜索、可筛选、可续读的书架，并把阅读页做成了一本放在灯下的**日式文库本**：桌面双页摊开，窄屏单页翻阅，也可以切到长卷竖读向下滚动；EPUB 的卷首彩页与书内插画回到它们原来的顺序里。

| 文库本摊开（羊皮纸） | 书内插图 |
| --- | --- |
| ![文库本摊开](screenshots/reading-chapter.webp) | ![书内插图](screenshots/reading-illustration.webp) |

| 阅读版式 | 目录抽屉 |
| --- | --- |
| ![阅读版式](screenshots/reading-settings.webp) | ![目录抽屉](screenshots/reading-toc.webp) |

| 竖读长卷（桌面） | 手机竖读（390×844） |
| --- | --- |
| ![竖读长卷](screenshots/reading-scroll.webp) | ![手机竖读](screenshots/reading-scroll-mobile.webp) |

| 手机单页（390×844） | 阅海 · 本地书房 |
| --- | --- |
| ![手机单页](screenshots/reading-mobile.webp) | ![阅海](screenshots/reading.webp) |

## 入口与页面

| 路由 | 说明 |
| --- | --- |
| `/books` | 阅海书房：本期主推、继续阅读、九类筛选、搜索、排序与藏书网格 |
| `/books/:slug` | 书籍详情：深墨绿封面舞台、简介、版本信息、可搜索目录与开始 / 继续阅读 CTA |
| `/read/:slug/:chapter?` | 文库本阅读；章号从 1 开始，省略时按账号 / 本机进度选择续读位置 |

`DefaultLayout` 读取路由的 `meta.immersive`，在阅读页隐藏全站页头、页脚并取消顶部 64px 留白。详情页与书架仍使用全站导航，导航里的「阅海」在 `/books`、`/books/...` 与 `/read/...` 下保持激活态。

## 设计：一册放在灯下的文库本

- **桌面是摊开的纸书**：中央是两页连续的正文列，外面包着布面精装书壳；书脊中缝有纸页弯曲的暗部，底部有叠页的纸边，右侧垂下一条丝带书签。页眉左页是书名、右页是章名，页码在左右页脚外侧；屏幕够宽时一眼能看出「这是左右两页」，而不是一篇文章。
- **窄屏是单页口袋本**：书架面板从桌面移到手机时自动变成一页，同一份正文重排，不会留下横向滚动条或缩小的双栏。`390×844` 下书页左右各留 14px 纸边，工具栏仍能完整放下上一页 / 下一页、页码、目录和版式。
- **每一章从纸页仪式开始**：桌面左页是一张衬页（月海文库、书名、作者、章号），右页是章扉页：`CHAPTER 01` 小眉题、宋体章名、装饰线、书名、字数 / 阅读分钟与下一章提示。它的正文从翻过这一页后开始；章末有细线与「本章完」。
- **插图就是书里的图版**：原文中的彩页、封面式扉页图、人物插图在章节流中占一整页，按原始比例居中放在纸页里，周围保留纸白。文字较多的文档内嵌图则作为 `.ln-inline` 留在正文列中，不会强行抽出来变成一页。插图有宽高占位，加载前后不会让分页跳动。
- **四套书桌与纸色**：`月白`（冷白纸 + 蓝灰晨光）、`羊皮纸`（默认，暖米纸 + 胡桃木桌）、`青瓷`（薄绿纸 + 林影）、`夜航`（深蓝墨纸 + 琥珀灯光）。每套同时替换桌面光、书壳、纸张、墨色、强调色、页眉页码、工具栏和抽屉面板；「夜航」不是简单反色，保留低对比纸白与暗部。
- **纸的质感是层次，不是贴图**：纸页由细格纹纸纤维、很淡的暖色高光、内页中缝阴影和页边阴影叠出来；书壳有烫金细线与布纹渐变。字体使用随项目打包的 **Noto Serif SC / Noto Sans SC Variable**，没有外链字体或 UI 组件库。

## 阅读器功能

### 分页与版式

- 阅读模式有四种：**自动**（默认，宽屏双页、窄屏单页）、**双页**（强制摊开，舞台宽 ≥780px 且高 ≥420px 时有效，否则自动兜底单页）、**单页**（始终一页居中）与 **竖读**（长卷向下滚动）。竖读模式是一张连续的纸页，不再分页：章题页眉在顶部，正文与图版按原顺序向下流动，右侧有细进度轨；底部工具条改为上一章 / 章节进度 / 下一章。
- 字号 `15–25px` 步进 1px；行距 `1.75 / 1.95 / 2.2`；字体宋体 / 黑体；**书本大小** `60–100%`（默认 92%），缩放纸页宽高；在竖读模式下它控制长卷的正文栏宽。默认主题仍是 `19px / 1.95 / 羊皮纸 / 自动 / 92%`。设置保存在 localStorage 的 `lunar-sea.reader-settings.v1`，与账号无关。
- 自动模式在桌面舞台宽 ≥1000px 且高 ≥560px 时使用双页；否则单页。页面高度上限约 880px，页面宽高比约 `0.712`（接近文库本），边距、字号和内容框都由实测舞台尺寸与书本大小算出；窗口尺寸用 `ResizeObserver` 监听。
- **分页不是按字符硬切**：正文在一个 CSS 多列流里顺序排下去，每列就是一页。JS 用 `scrollWidth / (contentWidth + gap)` 读出页数；正文、章扉页和每个图版都在同一 DOM 顺序中。`.book-chapter-leaf` 用 `break-after: column` 占一页，`.ln-plate` 用 `break-before/after: column` 独占一页，所以正文可以自然在任意段落中间断页，图版前后也不会漏字或叠字。
- 双页模式的首页是「左衬页 + 右章扉页」；翻页步长是两列。`pageCount` 为正文列数，`spreadCount = ceil((pageCount + 1) / 2)`；单页模式一次翻一列。页数、模式、页码都通过 CSS 变量与内联样式驱动，不依赖固定屏幕尺寸。
- 受控 HTML 支持 `p`、`h2`、`h3`、`h4`、`blockquote`、`pre`、`hr`、`.book-li`、`.book-table`、`.book-caption` 与 `figure`；段落两端对齐、段首 2em 缩进、短段落和孤行控制（`orphans: 2; widows: 2`）。章节 HTML 只含导入器生成的受控片段。
- 改变字号 / 字体 / 行距 / 书本大小 / 阅读模式或窗口尺寸时，会先记下当前章内比例（竖读记滚动比例），重排后再定位；例如双页 `P. 12–13` 缩到单页 `P. 15`，放大回去仍是 `P. 12–13`，从竖读转回双页也会回到相近的正文位置。过程不额外写入进度，也不会重置到章首。

### 翻页、目录与版式

- 底部胶囊工具条（分页模式）：上一页 / 下一页、当前跨页或单页页码、共几页 / 第几章、目录、版式。首尾不可翻时按钮置灰；翻过本章末页会自动进入下一章，往回翻过本章首页则进入上一章末页。竖读模式显示上一章 / 竖读百分比 / 下一章，章末另有「下一章」纸签。
- **鼠标滚轮翻页**：分页模式下把光标放在书页 / 桌面上滚动，向下滚一页前进、向上滚返回；使用 36px 阈值 + 460ms 冷却，触控板的小幅惯性滚动不会连续跳过很多页，`Ctrl` / `⌘` 缩放组合键不拦截。竖读模式下滚轮走原生纵向滚动，不再被翻页逻辑截获。
- 键盘：分页模式 `← / →`、`PageUp / PageDown` 翻页；竖读模式 `↑ / ↓`、`PageUp / PageDown`、`Space` 按屏滚动，`Home / End` 到章首 / 章末，`← / →` 切换上一章 / 下一章；`Esc` 关闭目录或版式抽屉。触屏在分页正文上左右滑动超过 48px 也会翻页。
- 目录抽屉仍显示书名、作者、搜索框、当前章计数与完整目录，当前章高亮并自动滚到可见位置；章节按 60 章首次渲染，底部「再显示 200 章」，搜索时按 120 章展开。《凡人修仙传合集》等 3,800+ 章的大部头不会一次渲染全部节点。目录、上下章切换前会先把当前页进度写入存储。
- 版式抽屉是一张浅色纸签：纸面文字预览、阅读模式四档、书本大小滑杆、四套书桌与纸色色盘、宋体 / 黑体、字号滑杆、三档行距、迁移说明与恢复默认。桌面从右侧滑入，手机变成底部抽屉并内部滚动。
- **切章不重建阅读器**：`App.vue` 的 `RouterView` 在 reader 路由只用 slug 作 key（不再用 `route.path`）。章号变化由 `ReaderView` 的 route watcher 原地加载新章：请求期间旧页留在书桌上，新章 DOM 更新、分页测量和页码 / 滚动定位在同一轮微任务内完成，随后才进入下一帧绘制，因此不会闪现 loading 骨架、半排版页或整屏闪烁。上下章、目录选章与竖读切章都走这条路径。
- 顶部只有返回箭头、书名、全书进度与阅读模式；无全站页头 / 页脚。页眉与页码是纸面装饰层，不进入正文文本，屏幕阅读器读到的仍是干净的章节正文。

### 进度与续读

- 分页模式的章内进度 = 当前可见的最后一页正文页序号 / `max(1, pageCount - 1)`，夹在 `0..1`；只有一页的章节视为 `1`；双页模式每跨一页前进两页，因而按右页 / 可见末页计算。竖读模式的章内进度 = `scrollTop / max(1, scrollHeight - clientHeight)`，内容不足一屏的章节视为 `1`。全书进度仍按每章 `characterCount` 加权，前后端使用同一公式：
  `100 × (前面章节字数和 + 当前章内比例 × 本章字数) / 全书字数`。
- 游客写 localStorage `lunar-sea.reading-progress.v1`（`Record<slug, ReadingProgress>`）；登录账号走 `GET /api/v1/account/reading/progress/{slug}` 与 `PUT` 同名接口。读取失败回退本机；书架会把服务端没有、本机已有的进度合并展示。
- 翻页时本机进度立即写入；竖读滚动时由 `requestAnimationFrame` 更新比例，停止 180ms 后落盘。登录状态远程保存有 1.2s 防抖。`visibilitychange → hidden`、`pagehide`、组件卸载与切章前会补写（卸载时也会立即 flush 账号进度）；`beforeunload` 至少写入本机。所有本机存储错误静默降级，不打断阅读。
- 从书籍详情「开始 / 继续阅读」进入或刷新已读章节时，若当前章存有 1.5%–98.5% 的页进度，会在字体与分页就绪后恢复到相应页并显示「已回到上次读到的这一页」toast。`/read/:slug` 省略章号时直接按已存位置续读。
- 当前章已读到 ≥98.5% 时，继续入口跳到下一章；全书 ≥99.5% 时回到第一章重读。目录选章、下一章用 `fresh=1`，保证新章从第一页开始；上一章跨章时用 `at=end` 打开上一章末页；加载完会把这些一次性查询参数清理掉。设置修改与窗口重排不改变已读位置。
- 账号与游客进度不会互相覆盖；登录前读过的本机进度在账号端没有记录时，按本机位置续读，下一次翻页起写入账号。

## 书内插图（EPUB）

### 提取

- `parse_epub` 沿 spine 与 TOC 遍历 XHTML；文本 token 与插图 token 由同一个 DOM 行走器按顺序产生。支持 `<img src>` 与 SVG 内的 `<image href / xlink:href>`，`src` 相对当前 XHTML 解析；跳过外链、`data:`、封面图与导航 / 版权页中被清洗掉的文档。
- 每张图用 Pillow 读取首帧，转成 sRGB（有透明通道则保留 RGBA），长边缩到最多 1600px，输出 WebP（quality 82，method 4）。过滤过小图（短边 <96px 或面积 <30,000px²）、极端长条（长宽比 >3.6）与损坏 / 不支持的图片；超宽站点 logo 横幅因此被剔除。
- 输出文件名由**压缩后 WebP 字节的 SHA-1 前 16 位**决定，同一本书内同图只留一份；书籍导入可重复执行，内容寻址让缓存永远安全。文件写到 `MEDIA_ROOT/books/illustrations/{slug}/{16位hash}.webp`；重新导入时同一 slug 下不再被引用的旧图会被清理。
- 图版判定发生在「单个 spine 文本段」内：清洗后文字少于 700 字符的文档中的图都是 `.ln-plate`（卷首彩页、人物介绍、整页插图、扉页图）；文字较多的文档中的图是 `.ln-inline`。章节开篇的彩页会并入下一章正文前；只有图片的文档不另造目录条目；带书名 / 章节名的扉页图不会丢，而是被搬到第一章开头。
- 部分网络小说转换的 EPUB 在每个章节头部粘了站点 logo / 章首装饰图：这些图会在最终章节里替换掉站点文字。导入器统计最终章节中的 `<figure>` 次数，**同一图片内容出现 3 次及以上就视为装饰并从所有章节中移除**，同时丢掉移除后只剩空图版的假章节；真正的卷首图、每卷不同插画不受影响。

### 章节 HTML

```html
<figure class="ln-plate">
  <img src="/api/v1/reading/books/{slug}/images/95169d20d22e4f37.webp"
       alt="001" width="946" height="1400" loading="lazy" decoding="async">
</figure>
```

- `width` / `height` 是压缩后 WebP 的真实像素尺寸，用来在图片加载前占位；`loading="lazy"` 让离屏页按需加载。`alt` 来自原 EPUB，缺省为「插图」。
- `contentHtml` 中图片地址是绝对站内路径 `/api/v1/reading/books/{slug}/images/{hash}.webp`，不暴露本机媒体路径，也不依赖导入时的媒体根。
- 插图接口 `GET /api/v1/reading/books/{slug}/images/{fileName}` 只接受 `^[0-9a-f]{16}\.webp$`，返回 `image/webp` 与 `Cache-Control: public, max-age=31536000, immutable`；未知书、非法文件名、缺失文件均为 JSON `404`。文件经 `MediaStorage.resolveExisting` 校验必须留在媒体根内。

### 本次实际导入（本机）

- EPUB 重新导入：110 / 110 成功，用时约 17.7 分钟；章节数 `28,746`、字符 `95,361,625`。由于恢复图版、保留只有图片的章节以及移除装饰假章节，部分书的章节数与上次纯文本导入略有变化（《凡人修仙传合集》从 3,864 章变为 3,859 章）；`reading_progress` 当时为空，不受影响。
- 插图：过滤重复装饰后最终保留 **3,375 张唯一 WebP 插图**，在正文中实际引用 3,385 次，分布在 69 本书；媒体目录合计约 171.0 MB（平均每张约 50 KB，最大为《我的青春恋爱物语果然有问题》的 381 张）。首次 EPUB 导入报告 `.cache/run/reading-import-epubs-illustrations.json` 记录的是过滤前 3,440 张；随后两次装饰图补导移除了 65 张站点 logo / 章首装饰，最终以 live 数据库与媒体目录计数为准。运行日志在 `.cache/run/reading-import-*.log`。
- 全部 120 本：**120 本、31,633 章、102,196,603 字、120 张封面 JPEG（约 8.8 MB）**。门类：轻小说 40、言情 32、幻想 19、财经 10、人文 8、成长 7、科幻 2、文学 1、科普 1。原始电子书、Makeine 与种子数据均未覆盖；真实用户账号未受影响。本次只重导入了 110 个 EPUB；4 个 AZW3 仍是上次的纯文本结果，下一次全量导入会自动带上插图（TXT / PDF 无 EPUB 插图可提取）。

## 数据与导入

### 表结构（V11）

- `books`：id、slug（唯一）、title、author、description、category、cover_path、language、publisher、published_year、source_format、source_filename、chapter_count、character_count、reading_minutes、featured、sort_order、created_at、updated_at。
- `book_chapters`：id、book_id（FK，删书级联）、chapter_number、title、`content_html`、character_count、created_at、updated_at；`(book_id, chapter_number)` 唯一；`chapter_number` 从 1 开始。V11 没有为图片新增表：插图元数据（id、宽高、alt）就写在正文 HTML 的 `figure / img` 上，文件本体在媒体根。
- `reading_progress`：id、user_id / book_id（FK，删用户或书级联）、chapter_number、chapter_progress（0..1）、progress_percent（0..100，字符加权）、updated_at；`(user_id, book_id)` 唯一。
- 索引：`books(category)`、`books(sort_order, id)`、`books(created_at desc)`、标题与作者的 `pg_trgm` GIN、`reading_progress(user_id, updated_at desc)`。

### 导入器

[scripts/import_novels.py](../scripts/import_novels.py) 是唯一的导入入口，依赖列在 [scripts/requirements-reading.txt](../scripts/requirements-reading.txt)。

```powershell
python -m pip install -r scripts/requirements-reading.txt
python scripts/import_novels.py
python scripts/import_novels.py --dry-run --match 人类简史
```

```text
默认来源       $env:NOVEL_SOURCE 或 D:/小说
默认媒体根     $env:MEDIA_ROOT 或 E:/lunar-sea-media
默认数据库     $env:NOVEL_DSN 或 postgresql://lunar_sea:lunar_sea@localhost:5432/lunar_sea
报告           .cache/reading_import_report.json（可用 --report 覆盖）
```

选项：`--source`、`--media-root`、`--dsn`、`--dry-run`、`--match`（文件名子串）、`--limit`、`--report`、`--verbose`。支持 `.epub` / `.azw3` / `.txt` / `.pdf`。

**处理流程**

1. **EPUB**：读取 `META-INF/container.xml`、OPF manifest / spine、EPUB3 nav 或 NCX。按 TOC 锚点在正文 DOM 中分段；一个文件只有单条 TOC 时整篇成为一章，TOC 缺失或没有锚点时用首标题推断；没有 TOC 的书按文档标题分组，标题不可用的续页合并到上一章。超长合并章节按约 1.6 万字符的段落边界续分。
2. **清洗**：去除脚本 / 样式 / `nav` 等；正文只输出语义 HTML，文本一律 `html.escape`。跳过版权 / CIP / 目录转储 / 模板说明、常见站点广告块与重复章标题；统一清理水印、URL、`<br>` 与 CJK 标点周围空格。图片按上一节提取为 WebP；文字清理不会碰 `figure`。
3. **插图归类**：在同一 spine 文本段内按文字量判定 `.ln-plate` / `.ln-inline`；只有图的文档不新建目录条目，并入相邻章节；此后统一做重复装饰过滤并重新统计 `image_count`。
4. **AZW3**：在临时目录用 `mobi` 包拆为 EPUB 后复用上面的解析器，然后删除临时文件。
5. **TXT**：自动探测 UTF-16 / UTF-8 / GB18030 / Big5；按「第 N 章 / 回 / 节 / 话」、「递增数字标题」、以及「分隔线 + 短标题」三种模式拆章，否则按约 1.6 万字分块；保留前言与番外，去掉站点声明、广告与硬包装。
6. **PDF**：PyMuPDF 读取书签目录（同一页多个条目取最深一层）、按页范围提取文本块，合并视觉折行；跳过重复页眉 / 页脚、页码与空页；无目录时退回分块。封面用第一页渲染图；PDF 的正文与公式仍只按文字处理。
7. **元数据**：优先使用 OPF / 文件内元数据；清理 SoBooKs.cc 等生成者标记，过长营销后缀会截去；标题与作者太短或缺失时从文件名 / 前文回退。分类由标题关键词规则决定。`featured` 标记九本编辑主推，`sort_order` 让它们在图书馆首页先出现。
8. **封面**：480×720 渐进 JPEG。EPUB 的 `cover` meta / `cover-image` / 文件名候选 / AZW3 或 PDF 首页均为候选；TXT 或异常图片用 Pillow 生成九类配色的「月海藏书」封面。封面在 HTML 中被去重，不重复当插图展示。
9. **幂等 upsert**：slug = 源文件名的拼音 + 源文件名 SHA-1 前 8 位；每本书在事务中 upsert `books`、批量 upsert `book_chapters`、删除超出新章数的旧行、清理该 slug 下不再引用的插图文件。**不动** `users`、`user_sessions`、`watch_progress`、`reading_progress`，也不动 Makeine 和种子数据。

### 覆盖范围与已知局限

- **EPUB 插图已恢复，但不是原始版式**：已保留正文顺序中的 `<img>` 和 SVG 栅格图；GIF 只取首帧，原始动画、外置字体、复杂 CSS、浮动排版和固定版式 EPUB 的绝对坐标会被简化。站点重复 logo / 章首装饰由「出现 ≥3 次」的启发式过滤，极端长横幅（长宽比 >3.6）与过小图标不会保留。
- **PDF 仍是文字重排**：公式、图表与双栏可能丢失或顺序变差；封面取首页图像。TXT 没有图片可提取。
- **解析是启发式的**：TXT 的章节识别、PDF 目录定位、EPUB 的某些坏锚点会带来少量标题噪声或章节合并；本次已针对真实样本做清洗，但不能保证每本书都无瑕。建议阅读导入报告中的 `warnings`、章节数、平均字数与简介长度来做人工复核。
- **未完整体验**：尚无书签 / 划线 / 批注、全文搜索、上传管理界面、用户书单与离线缓存；阅读进度记录是「当前一本一位置」，不会保存多个书签。目录 / 版式焦点进入关闭按钮，但尚未实现完整焦点陷阱。
- **运行依赖**：Python 及 `scripts/requirements-reading.txt` 只在导入机需要，运行时后端（Java / PostgreSQL）不依赖 Python。

## 验证

- 后端：`ReadingIntegrationTest` 4 个测试覆盖目录搜索 / 分类 / 排序 / 分类计数、封面与字段安全、章节正文与前后章、404、进度鉴权 / 用户隔离 / 字符加权 / 400 / 404，以及插图接口的字节 / `image/webp` / immutable 缓存头与非法名 / 缺失 / 未知书 404；连同内容 7、账号 7、图库 5、图库管理 3、播放 4、媒体资源管理 3，共 **33 / 33**。
- 前端：`npm run build`（包含 `vue-tsc`）通过；没有新增 UI / 图标依赖，使用已有的 `@fontsource-variable/noto-serif-sc` 与全局字体变量。
- 浏览器（Chrome 无头 + agent-browser，真实后端 + live 数据）：《妹妹人生 上》第 1 章 1440×1000 双页摊开，在章扉页、插图表页、含图文字跨页之间翻页；插图 `image/webp` 200 且宽高占位正确；目录搜索选章、版式抽屉、羊皮纸 ↔ 夜航切换、刷新 / 省略章号续读恢复并显示 toast、下一章从 P.01 开始、上一章跨回末页；390×844 单页版、插图页、设置底部抽屉与横向溢出检查通过。临时注册的账号翻到 `P. 02–03` 后，账号接口读到字符加权进度，清空本机进度刷新仍从账号恢复并显示 toast；验收后该测试账号与进度已从 live 库清理。
- 新增模式回归：真实滚轮向上 / 向下翻页 `P. 01 ↔ P. 02–03`；书本大小 92→82 时书本 1106×776→986×692、109→128 页，恢复 92 后回到 109 页；竖读模式滚轮与 `PageDown` 按屏向下滚动，滚动到 5632px / 11% 后刷新恢复到同一位置并提示，11% 切到单页落在 `P. 13`；强制双页在 900×800 下书本 776×545、700×800 自动回退单页，恢复 1440×1000 自动模式仍在 `P. 14–15`；390×844 下自动单页书本 333×650，竖读纸宽 333、无横向溢出、设置抽屉可内部滚动。页面无 console / page error。
- 切章闪烁回归：在《妹妹人生 上》第 1 章末页按 `→` 到第 2 章 `P. 01`，逐帧 rAF 记录 130 帧：`loading` 骨架出现 0 次、书本 DOM 缺失 0 次、纸流 opacity 始终为 1；标题与页码在同一帧从「0～15 / P. 108–109」切到「16～18 / P. 01」，再由 `←` 回到第 1 章末页。TOC 选章与竖读模式下 `→` 切章同样没有 loading 帧。
- 导入：110 个 EPUB 全部成功，重复装饰补导后复核章节图版数、媒体文件数与数据库引用；`reading_progress` 在导入前后均为 0，真实用户数据未改。

## 相关文件

- 后端：[ReadingService.java](../backend/src/main/java/com/lunarsea/reading/service/ReadingService.java)、[ReadingController.java](../backend/src/main/java/com/lunarsea/reading/controller/ReadingController.java)、[ReadingProgressController.java](../backend/src/main/java/com/lunarsea/reading/controller/ReadingProgressController.java)、[V11__create_reading_library.sql](../backend/src/main/resources/db/migration/V11__create_reading_library.sql)、[ReadingIntegrationTest.java](../backend/src/test/java/com/lunarsea/reading/ReadingIntegrationTest.java)
- 前端：[ReadingLibraryView.vue](../frontend/src/views/ReadingLibraryView.vue)、[BookDetailView.vue](../frontend/src/views/BookDetailView.vue)、[ReaderView.vue](../frontend/src/views/ReaderView.vue)、[BookCover.vue](../frontend/src/components/BookCover.vue)、[ReadingBookCard.vue](../frontend/src/components/ReadingBookCard.vue)、[ReaderIcon.vue](../frontend/src/components/ReaderIcon.vue)
- 配置与工具：[reading.ts (config)](../frontend/src/config/reading.ts)、[reading.ts (api)](../frontend/src/api/reading.ts)、[reading.ts (utils)](../frontend/src/utils/reading.ts)
- 导入：[import_novels.py](../scripts/import_novels.py)、[requirements-reading.txt](../scripts/requirements-reading.txt)
- 接口：[docs/api.md](api.md#本地阅读阅海)；架构：[docs/architecture.md](architecture.md#42-阅海本地阅读链路)
