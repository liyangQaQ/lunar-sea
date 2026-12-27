package com.lunarsea.playback.repository;

import com.lunarsea.playback.entity.EpisodeVideo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface EpisodeVideoRepository extends JpaRepository<EpisodeVideo, Long> {

    List<EpisodeVideo> findByEpisodeIdInOrderBySortOrderAscIdAsc(Collection<Long> episodeIds);
}
