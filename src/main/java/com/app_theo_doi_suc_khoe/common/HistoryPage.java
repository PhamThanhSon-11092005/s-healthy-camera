package com.app_theo_doi_suc_khoe.common;

import org.springframework.data.domain.*;
import java.util.List;
import java.util.function.Function;

public record HistoryPage<T>(List<T> items, int page, int size, long totalElements, int totalPages) {
    public static Pageable request(int page, int size, String... fields) {
        if (page < 0 || size < 1 || size > 100)
            throw ApiException.badRequest("page phải từ 0; size phải từ 1 đến 100.");
        return PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, fields));
    }

    public static <E, T> HistoryPage<T> from(Page<E> source, Function<E, T> mapper) {
        return new HistoryPage<>(source.getContent().stream().map(mapper).toList(), source.getNumber(),
                source.getSize(), source.getTotalElements(), source.getTotalPages());
    }
}
