package com.lunarsea.playback.repository;

import com.lunarsea.playback.entity.EpisodeSubtitle;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface EpisodeSubtitleRepository extends JpaRepository<EpisodeSubtitle, Long> {

    List<EpisodeSubtitle> findByEpisodeIdInOrderBySortOrderAscIdAsc(Collection<Long> episodeIds);
}
