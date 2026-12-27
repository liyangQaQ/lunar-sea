package com.lunarsea.reading.service;

import com.lunarsea.common.exception.ResourceNotFoundException;
import com.lunarsea.common.storage.StorageUrlResolver;
import com.lunarsea.playback.service.MediaStorage;
import com.lunarsea.reading.ReadingCategory;
import com.lunarsea.reading.dto.ReadingBookCardResponse;
import com.lunarsea.reading.dto.ReadingBookDetailResponse;
import com.lunarsea.reading.dto.ReadingCatalogResponse;
import com.lunarsea.reading.dto.ReadingCategoryResponse;
import com.lunarsea.reading.dto.ReadingChapterResponse;
import com.lunarsea.reading.dto.ReadingChapterSummary;
import com.lunarsea.reading.dto.ReadingProgressRequest;
import com.lunarsea.reading.dto.ReadingProgressResponse;
import com.lunarsea.reading.entity.Book;
import com.lunarsea.reading.entity.BookChapter;
import com.lunarsea.reading.entity.ReadingProgress;
import com.lunarsea.reading.repository.BookChapterRepository;
import com.lunarsea.reading.repository.BookRepository;
import com.lunarsea.reading.repository.ReadingProgressRepository;
import org.springframework.data.domain.Sort;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Collator;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class ReadingService {

    private static final String DEFAULT_CHAPTER_TITLE = "正文";
    private static final Pattern ILLUSTRATION_FILE = Pattern.compile("^[0-9a-f]{16}\\.webp$");

    private final BookRepository bookRepository;
    private final BookChapterRepository chapterRepository;
    private final ReadingProgressRepository progressRepository;
    private final MediaStorage mediaStorage;
    private final StorageUrlResolver storageUrlResolver;

    public ReadingService(
            BookRepository bookRepository,
            BookChapterRepository chapterRepository,
            ReadingProgressRepository progressRepository,
            MediaStorage mediaStorage,
            StorageUrlResolver storageUrlResolver
    ) {
        this.bookRepository = bookRepository;
        this.chapterRepository = chapterRepository;
        this.progressRepository = progressRepository;
        this.mediaStorage = mediaStorage;
        this.storageUrlResolver = storageUrlResolver;
    }

    public ReadingCatalogResponse getCatalog(String query, String category, String sort) {
        List<Book> allBooks = new ArrayList<>(bookRepository.findAll(
                Sort.by(Sort.Order.asc("sortOrder"), Sort.Order.asc("id"))));

        String normalizedQuery = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        String normalizedCategory = category == null ? "" : category.trim().toLowerCase(Locale.ROOT);
        List<String> tokens = normalizedQuery.isBlank()
                ? List.of()
                : Arrays.stream(normalizedQuery.split("\\s+")).toList();

        List<Book> filtered = allBooks.stream()
                .filter(book -> normalizedCategory.isBlank() || normalizedCategory.equals("all")
                        || normalizedCategory.equals(book.getCategory()))
                .filter(book -> {
                    String haystack = (book.getTitle() + " " + book.getAuthor() + " "
                            + ReadingCategory.labelOf(book.getCategory())).toLowerCase(Locale.ROOT);
                    return tokens.stream().allMatch(haystack::contains);
                })
                .collect(Collectors.toCollection(ArrayList::new));

        sortBooks(filtered, sort);

        Map<String, Long> counts = new HashMap<>();
        for (Book book : allBooks) {
            counts.merge(book.getCategory(), 1L, Long::sum);
        }
        List<ReadingCategoryResponse> categories = Arrays.stream(ReadingCategory.values())
                .map(value -> new ReadingCategoryResponse(
                        value.slug(), value.label(), counts.getOrDefault(value.slug(), 0L)))
                .toList();

        List<ReadingBookCardResponse> cards = filtered.stream().map(this::toCard).toList();
        return new ReadingCatalogResponse(cards, cards.size(), categories);
    }

    public ReadingBookDetailResponse getBook(String slug) {
        Book book = requireBook(slug);
        List<ReadingChapterSummary> chapters = chapterRepository.findSummaries(book.getId());
        return new ReadingBookDetailResponse(
                book.getId(),
                book.getSlug(),
                book.getTitle(),
                book.getAuthor(),
                book.getDescription(),
                book.getCategory(),
                ReadingCategory.labelOf(book.getCategory()),
                coverUrl(book),
                book.getLanguage(),
                book.getPublisher(),
                book.getPublishedYear(),
                book.getSourceFormat(),
                book.getChapterCount(),
                book.getCharacterCount(),
                book.getReadingMinutes(),
                book.isFeatured(),
                chapters
        );
    }

    public ReadingChapterResponse getChapter(String slug, int chapterNumber) {
        Book book = requireBook(slug);
        BookChapter chapter = requireChapter(book, chapterNumber);
        int total = book.getChapterCount();
        return new ReadingChapterResponse(
                book.getId(),
                book.getSlug(),
                book.getTitle(),
                book.getAuthor(),
                chapter.getChapterNumber(),
                chapter.getTitle(),
                storageUrlResolver.rewriteChapterHtml(chapter.getContentHtml(), book.getSlug()),
                chapter.getCharacterCount(),
                total,
                chapterNumber > 1 ? chapterNumber - 1 : null,
                chapterNumber < total ? chapterNumber + 1 : null
        );
    }

    public ResponseEntity<byte[]> getCover(String slug) {
        Book book = requireBook(slug);
        if (book.getCoverPath() == null || book.getCoverPath().isBlank()) {
            throw new ResourceNotFoundException("这本书还没有封面");
        }
        Path path = mediaStorage.resolveExisting(book.getCoverPath());
        try {
            byte[] bytes = Files.readAllBytes(path);
            return ResponseEntity.ok()
                    .contentType(MediaType.IMAGE_JPEG)
                    .cacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePublic())
                    .body(bytes);
        } catch (IOException exception) {
            throw new ResourceNotFoundException("这本书还没有封面");
        }
    }

    public ResponseEntity<byte[]> getIllustration(String slug, String fileName) {
        Book book = requireBook(slug);
        if (fileName == null || !ILLUSTRATION_FILE.matcher(fileName).matches()) {
            throw new ResourceNotFoundException("这幅插图不存在");
        }
        Path path = mediaStorage.resolveExisting(
                "books/illustrations/" + book.getSlug() + "/" + fileName
        );
        try {
            byte[] bytes = Files.readAllBytes(path);
            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType("image/webp"))
                    .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                    .body(bytes);
        } catch (IOException exception) {
            throw new ResourceNotFoundException("这幅插图不存在");
        }
    }

    public List<ReadingProgressResponse> getProgressList(Long userId) {
        return progressRepository.findByUserIdOrderByUpdatedAtDesc(userId).stream()
                .map(progress -> {
                    Book book = bookRepository.findById(progress.getBookId()).orElse(null);
                    if (book == null || progress.getChapterNumber() > book.getChapterCount()) {
                        return null;
                    }
                    return toProgressResponse(progress, book);
                })
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    public ReadingProgressResponse getProgress(Long userId, String slug) {
        Book book = requireBook(slug);
        return progressRepository.findByUserIdAndBookId(userId, book.getId())
                .filter(progress -> progress.getChapterNumber() <= book.getChapterCount())
                .map(progress -> toProgressResponse(progress, book))
                .orElse(null);
    }

    @Transactional
    public ReadingProgressResponse saveProgress(Long userId, String slug, ReadingProgressRequest request) {
        Book book = requireBook(slug);
        int chapterNumber = request.chapterNumber();
        BookChapter chapter = requireChapter(book, chapterNumber);
        double chapterProgress = Math.max(0.0, Math.min(1.0, request.chapterProgress()));

        long charactersBefore = chapterRepository.sumCharacterCountBefore(book.getId(), chapterNumber);
        double totalCharacters = Math.max(1, book.getCharacterCount());
        double percent = (charactersBefore + chapterProgress * chapter.getCharacterCount())
                / totalCharacters * 100.0;
        percent = Math.max(0.0, Math.min(100.0, percent));
        percent = Math.round(percent * 100.0) / 100.0;

        ReadingProgress progress = progressRepository.findByUserIdAndBookId(userId, book.getId())
                .orElseGet(() -> new ReadingProgress(userId, book.getId()));
        progress.update(chapterNumber, chapterProgress, percent);
        ReadingProgress saved = progressRepository.save(progress);
        return toProgressResponse(saved, book);
    }

    private void sortBooks(List<Book> books, String sort) {
        String key = sort == null ? "curated" : sort.trim().toLowerCase(Locale.ROOT);
        switch (key) {
            case "title" -> {
                Collator collator = Collator.getInstance(Locale.SIMPLIFIED_CHINESE);
                books.sort(Comparator.comparing(Book::getTitle, collator));
            }
            case "recent" -> books.sort(Comparator
                    .comparing(Book::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(Book::getId, Comparator.reverseOrder()));
            case "chapters" -> books.sort(Comparator
                    .comparingInt(Book::getChapterCount).reversed()
                    .thenComparing(Book::getTitle));
            default -> {
                // findAll already returned the curated order (sortOrder, id).
            }
        }
    }

    private ReadingBookCardResponse toCard(Book book) {
        return new ReadingBookCardResponse(
                book.getId(),
                book.getSlug(),
                book.getTitle(),
                book.getAuthor(),
                book.getCategory(),
                ReadingCategory.labelOf(book.getCategory()),
                coverUrl(book),
                book.getChapterCount(),
                book.getCharacterCount(),
                book.getReadingMinutes(),
                book.getSourceFormat(),
                book.isFeatured()
        );
    }

    private ReadingProgressResponse toProgressResponse(ReadingProgress progress, Book book) {
        String chapterTitle = chapterRepository
                .findByBookIdAndChapterNumber(book.getId(), progress.getChapterNumber())
                .map(BookChapter::getTitle)
                .orElse(DEFAULT_CHAPTER_TITLE);
        return new ReadingProgressResponse(
                book.getSlug(),
                book.getTitle(),
                book.getAuthor(),
                coverUrl(book),
                progress.getChapterNumber(),
                chapterTitle,
                progress.getChapterProgress(),
                progress.getProgressPercent(),
                progress.getUpdatedAt()
        );
    }

    private Book requireBook(String slug) {
        return bookRepository.findBySlug(slug)
                .orElseThrow(() -> new ResourceNotFoundException("这本书不在书架上"));
    }

    private BookChapter requireChapter(Book book, int chapterNumber) {
        if (chapterNumber < 1 || chapterNumber > book.getChapterCount()) {
            throw new ResourceNotFoundException("没有找到这一章");
        }
        return chapterRepository.findByBookIdAndChapterNumber(book.getId(), chapterNumber)
                .orElseThrow(() -> new ResourceNotFoundException("没有找到这一章"));
    }

    private String coverUrl(Book book) {
        if (book.getCoverPath() == null || book.getCoverPath().isBlank()) {
            return null;
        }
        long version = book.getUpdatedAt() == null ? 0L : book.getUpdatedAt().toEpochMilli();
        String localUrl = "/api/v1/reading/books/" + book.getSlug() + "/cover?v=" + version;
        return storageUrlResolver.resolvePublicUrl(book.getCoverPath(), localUrl);
    }
}
