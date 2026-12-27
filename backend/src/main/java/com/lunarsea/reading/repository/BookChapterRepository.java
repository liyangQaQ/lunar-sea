package com.lunarsea.reading.repository;

import com.lunarsea.reading.dto.ReadingChapterSummary;
import com.lunarsea.reading.entity.BookChapter;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface BookChapterRepository extends JpaRepository<BookChapter, Long> {

    Optional<BookChapter> findByBookIdAndChapterNumber(Long bookId, int chapterNumber);

    @Query("""
            select new com.lunarsea.reading.dto.ReadingChapterSummary(
                c.chapterNumber, c.title, c.characterCount
            )
            from BookChapter c
            where c.bookId = :bookId
            order by c.chapterNumber asc
            """)
    List<ReadingChapterSummary> findSummaries(@Param("bookId") Long bookId);

    @Query("""
            select coalesce(sum(c.characterCount), 0)
            from BookChapter c
            where c.bookId = :bookId and c.chapterNumber < :chapterNumber
            """)
    long sumCharacterCountBefore(@Param("bookId") Long bookId, @Param("chapterNumber") int chapterNumber);
}
