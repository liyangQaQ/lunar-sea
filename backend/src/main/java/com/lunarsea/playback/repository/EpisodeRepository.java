package com.lunarsea.playback.repository;

import com.lunarsea.playback.entity.Episode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface EpisodeRepository extends JpaRepository<Episode, Long> {

    List<Episode> findByWorkIdOrderBySeasonNumberAscEpisodeNumberAsc(Long workId);

    Optional<Episode> findByWorkIdAndSeasonNumberAndEpisodeNumber(Long workId, int seasonNumber, int episodeNumber);
}
