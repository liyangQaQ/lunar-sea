-- Local library import for 败犬女主太多了！ (Makeine).
-- This is NOT a Flyway migration: it describes media on this machine only.
-- Generated from the prepared manifest; rerun after editing episode metadata.
-- Paths in episode_videos / episode_subtitles are relative to app.media.root (D:/lunar-sea-media).

begin;

insert into works (slug, type, title, original_title, tagline, summary, cover_url, release_year, status, rating, rating_count, creator, region, metadata, featured, created_at, updated_at)
values ('makeine-too-many-losing-heroines', 'anime', '败犬女主太多了！', 'Make Heroine ga Oosugiru!', '青梅竹马的败北，是青春最吵闹的注脚。', '刚被青梅竹马拒绝的温水和彦，在家庭餐厅遇见了同样失恋的班级偶像八奈见杏菜。随着烧盐柠檬、小鞠知花等“败犬女主”接连登场，一群失意的人开始了一段吵闹又温柔的青春日常。败北不是终点，而是重新认识彼此与自己的起点。', '/posters/makeine.jpg', 2024, 'completed', 9.1, 168000, '雨森たきび', '日本', '{"episodes": 12, "studio": "A-1 Pictures", "season": "2024 年 7 月", "director": "北村翔太郎", "voiceCast": "梅田修一朗 / 远野光 / 若山诗音 / 寺泽百花"}'::jsonb, false, '2026-12-22T20:00:00+08:00', '2026-12-22T20:00:00+08:00')
on conflict (slug) do update set title = excluded.title, original_title = excluded.original_title, tagline = excluded.tagline, summary = excluded.summary, cover_url = excluded.cover_url, release_year = excluded.release_year, status = excluded.status, rating = excluded.rating, rating_count = excluded.rating_count, creator = excluded.creator, region = excluded.region, metadata = excluded.metadata, updated_at = current_timestamp;

delete from work_genres where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and genre_id not in (select id from genres where slug in ('comedy', 'romance', 'youth', 'slice-of-life'));

insert into work_genres (work_id, genre_id)
select (select id from works where slug = 'makeine-too-many-losing-heroines'), g.id from genres g where g.slug in ('comedy', 'romance', 'youth', 'slice-of-life') on conflict do nothing;

insert into work_episodes (work_id, season_number, episode_number, title, synopsis, duration_seconds, thumbnail_url)
values ((select id from works where slug = 'makeine-too-many-losing-heroines'), 1, 1, '专业青梅 八奈见杏菜的败相', '', 1441, '/media/makeine/ep01.jpg')
on conflict (work_id, season_number, episode_number) do update set title = excluded.title, duration_seconds = excluded.duration_seconds, thumbnail_url = excluded.thumbnail_url;

insert into episode_videos (episode_id, label, file_path, mime_type, width, height, video_codec, audio_codec, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 1), '1080P HEVC', 'makeine/videos/ep01.mp4', 'video/mp4', 1920, 1080, 'hevc', 'aac', true, 0)
on conflict (episode_id, label) do update set file_path = excluded.file_path, mime_type = excluded.mime_type, width = excluded.width, height = excluded.height, video_codec = excluded.video_codec, audio_codec = excluded.audio_codec, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 1), '简体中文', 'zh-Hans', 'makeine/subtitles/ep01.zh-Hans.ass', 'ass', true, 0)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 1), '繁体中文', 'zh-Hant', 'makeine/subtitles/ep01.zh-Hant.ass', 'ass', false, 1)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into work_episodes (work_id, season_number, episode_number, title, synopsis, duration_seconds, thumbnail_url)
values ((select id from works where slug = 'makeine-too-many-losing-heroines'), 1, 2, '予你注定的败北', '', 1441, '/media/makeine/ep02.jpg')
on conflict (work_id, season_number, episode_number) do update set title = excluded.title, duration_seconds = excluded.duration_seconds, thumbnail_url = excluded.thumbnail_url;

insert into episode_videos (episode_id, label, file_path, mime_type, width, height, video_codec, audio_codec, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 2), '1080P HEVC', 'makeine/videos/ep02.mp4', 'video/mp4', 1920, 1080, 'hevc', 'aac', true, 0)
on conflict (episode_id, label) do update set file_path = excluded.file_path, mime_type = excluded.mime_type, width = excluded.width, height = excluded.height, video_codec = excluded.video_codec, audio_codec = excluded.audio_codec, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 2), '简体中文', 'zh-Hans', 'makeine/subtitles/ep02.zh-Hans.ass', 'ass', true, 0)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 2), '繁体中文', 'zh-Hant', 'makeine/subtitles/ep02.zh-Hant.ass', 'ass', false, 1)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into work_episodes (work_id, season_number, episode_number, title, synopsis, duration_seconds, thumbnail_url)
values ((select id from works where slug = 'makeine-too-many-losing-heroines'), 1, 3, '未战先负', '', 1441, '/media/makeine/ep03.jpg')
on conflict (work_id, season_number, episode_number) do update set title = excluded.title, duration_seconds = excluded.duration_seconds, thumbnail_url = excluded.thumbnail_url;

insert into episode_videos (episode_id, label, file_path, mime_type, width, height, video_codec, audio_codec, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 3), '1080P HEVC', 'makeine/videos/ep03.mp4', 'video/mp4', 1920, 1080, 'hevc', 'aac', true, 0)
on conflict (episode_id, label) do update set file_path = excluded.file_path, mime_type = excluded.mime_type, width = excluded.width, height = excluded.height, video_codec = excluded.video_codec, audio_codec = excluded.audio_codec, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 3), '简体中文', 'zh-Hans', 'makeine/subtitles/ep03.zh-Hans.ass', 'ass', true, 0)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 3), '繁体中文', 'zh-Hant', 'makeine/subtitles/ep03.zh-Hant.ass', 'ass', false, 1)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into work_episodes (work_id, season_number, episode_number, title, synopsis, duration_seconds, thumbnail_url)
values ((select id from works where slug = 'makeine-too-many-losing-heroines'), 1, 4, '当你凝视败犬女主角时 败犬女主角也在凝视你', '', 1501, '/media/makeine/ep04.jpg')
on conflict (work_id, season_number, episode_number) do update set title = excluded.title, duration_seconds = excluded.duration_seconds, thumbnail_url = excluded.thumbnail_url;

insert into episode_videos (episode_id, label, file_path, mime_type, width, height, video_codec, audio_codec, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 4), '1080P HEVC', 'makeine/videos/ep04.mp4', 'video/mp4', 1920, 1080, 'hevc', 'aac', true, 0)
on conflict (episode_id, label) do update set file_path = excluded.file_path, mime_type = excluded.mime_type, width = excluded.width, height = excluded.height, video_codec = excluded.video_codec, audio_codec = excluded.audio_codec, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 4), '简体中文', 'zh-Hans', 'makeine/subtitles/ep04.zh-Hans.ass', 'ass', true, 0)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 4), '繁体中文', 'zh-Hant', 'makeine/subtitles/ep04.zh-Hant.ass', 'ass', false, 1)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into work_episodes (work_id, season_number, episode_number, title, synopsis, duration_seconds, thumbnail_url)
values ((select id from works where slug = 'makeine-too-many-losing-heroines'), 1, 5, '朝云千早令人困惑', '', 1441, '/media/makeine/ep05.jpg')
on conflict (work_id, season_number, episode_number) do update set title = excluded.title, duration_seconds = excluded.duration_seconds, thumbnail_url = excluded.thumbnail_url;

insert into episode_videos (episode_id, label, file_path, mime_type, width, height, video_codec, audio_codec, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 5), '1080P HEVC', 'makeine/videos/ep05.mp4', 'video/mp4', 1920, 1080, 'hevc', 'aac', true, 0)
on conflict (episode_id, label) do update set file_path = excluded.file_path, mime_type = excluded.mime_type, width = excluded.width, height = excluded.height, video_codec = excluded.video_codec, audio_codec = excluded.audio_codec, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 5), '简体中文', 'zh-Hans', 'makeine/subtitles/ep05.zh-Hans.ass', 'ass', true, 0)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 5), '繁体中文', 'zh-Hant', 'makeine/subtitles/ep05.zh-Hant.ass', 'ass', false, 1)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into work_episodes (work_id, season_number, episode_number, title, synopsis, duration_seconds, thumbnail_url)
values ((select id from works where slug = 'makeine-too-many-losing-heroines'), 1, 6, '你们当中谁没有被甩过 谁就可先拿石头砸败犬女主角', '', 1441, '/media/makeine/ep06.jpg')
on conflict (work_id, season_number, episode_number) do update set title = excluded.title, duration_seconds = excluded.duration_seconds, thumbnail_url = excluded.thumbnail_url;

insert into episode_videos (episode_id, label, file_path, mime_type, width, height, video_codec, audio_codec, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 6), '1080P HEVC', 'makeine/videos/ep06.mp4', 'video/mp4', 1920, 1080, 'hevc', 'aac', true, 0)
on conflict (episode_id, label) do update set file_path = excluded.file_path, mime_type = excluded.mime_type, width = excluded.width, height = excluded.height, video_codec = excluded.video_codec, audio_codec = excluded.audio_codec, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 6), '简体中文', 'zh-Hans', 'makeine/subtitles/ep06.zh-Hans.ass', 'ass', true, 0)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 6), '繁体中文', 'zh-Hant', 'makeine/subtitles/ep06.zh-Hant.ass', 'ass', false, 1)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into work_episodes (work_id, season_number, episode_number, title, synopsis, duration_seconds, thumbnail_url)
values ((select id from works where slug = 'makeine-too-many-losing-heroines'), 1, 7, '幸福结局的对立面', '', 1441, '/media/makeine/ep07.jpg')
on conflict (work_id, season_number, episode_number) do update set title = excluded.title, duration_seconds = excluded.duration_seconds, thumbnail_url = excluded.thumbnail_url;

insert into episode_videos (episode_id, label, file_path, mime_type, width, height, video_codec, audio_codec, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 7), '1080P HEVC', 'makeine/videos/ep07.mp4', 'video/mp4', 1920, 1080, 'hevc', 'aac', true, 0)
on conflict (episode_id, label) do update set file_path = excluded.file_path, mime_type = excluded.mime_type, width = excluded.width, height = excluded.height, video_codec = excluded.video_codec, audio_codec = excluded.audio_codec, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 7), '简体中文', 'zh-Hans', 'makeine/subtitles/ep07.zh-Hans.ass', 'ass', true, 0)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 7), '繁体中文', 'zh-Hant', 'makeine/subtitles/ep07.zh-Hant.ass', 'ass', false, 1)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into work_episodes (work_id, season_number, episode_number, title, synopsis, duration_seconds, thumbnail_url)
values ((select id from works where slug = 'makeine-too-many-losing-heroines'), 1, 8, '有困难就找顾问咨询', '', 1441, '/media/makeine/ep08.jpg')
on conflict (work_id, season_number, episode_number) do update set title = excluded.title, duration_seconds = excluded.duration_seconds, thumbnail_url = excluded.thumbnail_url;

insert into episode_videos (episode_id, label, file_path, mime_type, width, height, video_codec, audio_codec, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 8), '1080P HEVC', 'makeine/videos/ep08.mp4', 'video/mp4', 1920, 1080, 'hevc', 'aac', true, 0)
on conflict (episode_id, label) do update set file_path = excluded.file_path, mime_type = excluded.mime_type, width = excluded.width, height = excluded.height, video_codec = excluded.video_codec, audio_codec = excluded.audio_codec, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 8), '简体中文', 'zh-Hans', 'makeine/subtitles/ep08.zh-Hans.ass', 'ass', true, 0)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 8), '繁体中文', 'zh-Hant', 'makeine/subtitles/ep08.zh-Hant.ass', 'ass', false, 1)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into work_episodes (work_id, season_number, episode_number, title, synopsis, duration_seconds, thumbnail_url)
values ((select id from works where slug = 'makeine-too-many-losing-heroines'), 1, 9, '你们就把老师我当作天花板上的污渍 请继续', '', 1441, '/media/makeine/ep09.jpg')
on conflict (work_id, season_number, episode_number) do update set title = excluded.title, duration_seconds = excluded.duration_seconds, thumbnail_url = excluded.thumbnail_url;

insert into episode_videos (episode_id, label, file_path, mime_type, width, height, video_codec, audio_codec, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 9), '1080P HEVC', 'makeine/videos/ep09.mp4', 'video/mp4', 1920, 1080, 'hevc', 'aac', true, 0)
on conflict (episode_id, label) do update set file_path = excluded.file_path, mime_type = excluded.mime_type, width = excluded.width, height = excluded.height, video_codec = excluded.video_codec, audio_codec = excluded.audio_codec, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 9), '简体中文', 'zh-Hans', 'makeine/subtitles/ep09.zh-Hans.ass', 'ass', true, 0)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 9), '繁体中文', 'zh-Hant', 'makeine/subtitles/ep09.zh-Hant.ass', 'ass', false, 1)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into work_episodes (work_id, season_number, episode_number, title, synopsis, duration_seconds, thumbnail_url)
values ((select id from works where slug = 'makeine-too-many-losing-heroines'), 1, 10, '道别仍为时尚早', '', 1441, '/media/makeine/ep10.jpg')
on conflict (work_id, season_number, episode_number) do update set title = excluded.title, duration_seconds = excluded.duration_seconds, thumbnail_url = excluded.thumbnail_url;

insert into episode_videos (episode_id, label, file_path, mime_type, width, height, video_codec, audio_codec, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 10), '1080P HEVC', 'makeine/videos/ep10.mp4', 'video/mp4', 1920, 1080, 'hevc', 'aac', true, 0)
on conflict (episode_id, label) do update set file_path = excluded.file_path, mime_type = excluded.mime_type, width = excluded.width, height = excluded.height, video_codec = excluded.video_codec, audio_codec = excluded.audio_codec, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 10), '简体中文', 'zh-Hans', 'makeine/subtitles/ep10.zh-Hans.ass', 'ass', true, 0)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 10), '繁体中文', 'zh-Hant', 'makeine/subtitles/ep10.zh-Hant.ass', 'ass', false, 1)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into work_episodes (work_id, season_number, episode_number, title, synopsis, duration_seconds, thumbnail_url)
values ((select id from works where slug = 'makeine-too-many-losing-heroines'), 1, 11, '来讨论一下结果责任吧', '', 1441, '/media/makeine/ep11.jpg')
on conflict (work_id, season_number, episode_number) do update set title = excluded.title, duration_seconds = excluded.duration_seconds, thumbnail_url = excluded.thumbnail_url;

insert into episode_videos (episode_id, label, file_path, mime_type, width, height, video_codec, audio_codec, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 11), '1080P HEVC', 'makeine/videos/ep11.mp4', 'video/mp4', 1920, 1080, 'hevc', 'aac', true, 0)
on conflict (episode_id, label) do update set file_path = excluded.file_path, mime_type = excluded.mime_type, width = excluded.width, height = excluded.height, video_codec = excluded.video_codec, audio_codec = excluded.audio_codec, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 11), '简体中文', 'zh-Hans', 'makeine/subtitles/ep11.zh-Hans.ass', 'ass', true, 0)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 11), '繁体中文', 'zh-Hant', 'makeine/subtitles/ep11.zh-Hant.ass', 'ass', false, 1)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into work_episodes (work_id, season_number, episode_number, title, synopsis, duration_seconds, thumbnail_url)
values ((select id from works where slug = 'makeine-too-many-losing-heroines'), 1, 12, '我该不会是最后一集里在败犬女主角身旁 唐突登场的路人甲吧', '', 1441, '/media/makeine/ep12.jpg')
on conflict (work_id, season_number, episode_number) do update set title = excluded.title, duration_seconds = excluded.duration_seconds, thumbnail_url = excluded.thumbnail_url;

insert into episode_videos (episode_id, label, file_path, mime_type, width, height, video_codec, audio_codec, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 12), '1080P HEVC', 'makeine/videos/ep12.mp4', 'video/mp4', 1920, 1080, 'hevc', 'aac', true, 0)
on conflict (episode_id, label) do update set file_path = excluded.file_path, mime_type = excluded.mime_type, width = excluded.width, height = excluded.height, video_codec = excluded.video_codec, audio_codec = excluded.audio_codec, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 12), '简体中文', 'zh-Hans', 'makeine/subtitles/ep12.zh-Hans.ass', 'ass', true, 0)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
values ((select id from work_episodes where work_id = (select id from works where slug = 'makeine-too-many-losing-heroines') and season_number = 1 and episode_number = 12), '繁体中文', 'zh-Hant', 'makeine/subtitles/ep12.zh-Hant.ass', 'ass', false, 1)
on conflict (episode_id, language) do update set label = excluded.label, file_path = excluded.file_path, format = excluded.format, is_default = excluded.is_default, sort_order = excluded.sort_order;

commit;
