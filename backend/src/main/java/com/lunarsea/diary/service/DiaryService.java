package com.lunarsea.diary.service;

import com.lunarsea.account.entity.User;
import com.lunarsea.common.api.PageResponse;
import com.lunarsea.common.exception.ForbiddenException;
import com.lunarsea.common.exception.PayloadTooLargeException;
import com.lunarsea.diary.dto.DiaryEntryResponse;
import com.lunarsea.diary.dto.DiaryImportEntryRequest;
import com.lunarsea.diary.dto.DiaryImportRequest;
import com.lunarsea.diary.dto.DiaryImportResponse;
import com.lunarsea.diary.entity.DiaryEntry;
import com.lunarsea.diary.repository.DiaryEntryRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@Transactional(readOnly = true)
public class DiaryService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_BATCH_CHARACTERS = 10_000_000;
    private static final String IMPORT_ENABLED_PREFERENCE = "diaryImportEnabled";

    private final DiaryEntryRepository diaryEntryRepository;

    public DiaryService(DiaryEntryRepository diaryEntryRepository) {
        this.diaryEntryRepository = diaryEntryRepository;
    }

    public PageResponse<DiaryEntryResponse> list(User actor, int page, int size) {
        requireAdmin(actor);
        int pageNumber = Math.max(page, 1);
        int pageSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Page<DiaryEntry> result = diaryEntryRepository.findByUserId(
                actor.getId(),
                PageRequest.of(
                        pageNumber - 1,
                        pageSize,
                        Sort.by(Sort.Order.desc("entryDate"), Sort.Order.desc("id"))
                )
        );
        return PageResponse.of(result.map(this::toResponse));
    }

    @Transactional
    public DiaryImportResponse importEntries(User actor, DiaryImportRequest request) {
        requireAdmin(actor);
        if (!isImportEnabled(actor)) {
            throw new ForbiddenException("请先在偏好设置中开启「允许导入日记」");
        }

        int imported = 0;
        int skipped = 0;
        long totalChars = 0;
        Set<String> batchHashes = new HashSet<>();
        List<DiaryEntry> pending = new ArrayList<>();
        for (DiaryImportEntryRequest item : request.entries()) {
            if (item == null || item.content() == null) {
                skipped++;
                continue;
            }
            totalChars += item.content().length();
            if (totalChars > MAX_BATCH_CHARACTERS) {
                throw new PayloadTooLargeException("单次导入的日记总字数超出限制，请分批导入");
            }
            String content = item.content().strip();
            if (content.isEmpty()) {
                skipped++;
                continue;
            }
            String title = item.title() == null ? "" : item.title().strip();
            String sourceName = item.sourceName() == null ? "" : item.sourceName().strip();
            String hash = contentHash(actor.getId(), item.entryDate(), title, content);
            if (!batchHashes.add(hash)
                    || diaryEntryRepository.existsByUserIdAndContentHash(actor.getId(), hash)) {
                skipped++;
                continue;
            }
            pending.add(new DiaryEntry(
                    actor.getId(),
                    item.entryDate(),
                    title,
                    content,
                    truncate(sourceName, 255),
                    hash
            ));
            imported++;
        }
        if (!pending.isEmpty()) {
            diaryEntryRepository.saveAll(pending);
        }
        return new DiaryImportResponse(imported, skipped, request.entries().size());
    }

    private DiaryEntryResponse toResponse(DiaryEntry entry) {
        return new DiaryEntryResponse(
                entry.getId(),
                entry.getEntryDate(),
                entry.getTitle(),
                entry.getContent(),
                entry.getSourceName(),
                entry.getCreatedAt()
        );
    }

    private void requireAdmin(User actor) {
        if (actor == null || !actor.isAdmin()) {
            throw new ForbiddenException("日记仅限个人管理员账号使用");
        }
    }

    private boolean isImportEnabled(User actor) {
        Map<String, Object> preferences = actor.getPreferences();
        return preferences != null
                && Boolean.TRUE.equals(preferences.get(IMPORT_ENABLED_PREFERENCE));
    }

    private String contentHash(Long userId, LocalDate entryDate, String title, String content) {
        String identity = userId + "\n" + entryDate + "\n" + title + "\n" + content;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(identity.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    private String truncate(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
