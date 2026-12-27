package com.lunarsea.common.api;

import org.springframework.data.domain.Page;

import java.util.List;

/**
 * A stable pagination shape that is independent of Spring Data's {@link Page} JSON.
 *
 * @param items      page content
 * @param total      total matching rows
 * @param page       current page, one-based
 * @param size       maximum rows per page
 * @param totalPages total number of pages
 */
public record PageResponse<T>(List<T> items, long total, int page, int size, int totalPages) {

    public static <T> PageResponse<T> of(Page<T> result) {
        return new PageResponse<>(
                result.getContent(),
                result.getTotalElements(),
                result.getNumber() + 1,
                result.getSize(),
                result.getTotalPages()
        );
    }
}
