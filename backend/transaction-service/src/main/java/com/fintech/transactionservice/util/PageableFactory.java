package com.fintech.transactionservice.util;

import com.fintech.transactionservice.exception.BusinessException;
import com.fintech.transactionservice.exception.ErrorCode;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Set;

public final class PageableFactory {

    private static final Set<String> SORTABLE = Set.of("createdAt", "amount", "status");
    private static final int MAX_SIZE = 100;

    private PageableFactory() {}

    public static Pageable of(int page, int size, String sort) {
        if (page < 0) {
            throw invalid("page doit être supérieur ou égal à 0");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw invalid("size doit être compris entre 1 et " + MAX_SIZE);
        }

        String field = "createdAt";
        Sort.Direction direction = Sort.Direction.DESC;

        if (sort != null && !sort.isBlank()) {
            String[] parts = sort.split(",");
            field = parts[0].trim();
            if (!SORTABLE.contains(field)) {
                throw invalid("Tri autorisé sur : " + SORTABLE);
            }
            if (parts.length > 1) {
                direction = switch (parts[1].trim().toLowerCase()) {
                    case "asc" -> Sort.Direction.ASC;
                    case "desc" -> Sort.Direction.DESC;
                    default -> throw invalid("Sens de tri : asc ou desc");
                };
            }
        }
        // "id" en second critère : pagination stable si deux lignes ont la même valeur
        return PageRequest.of(page, size, Sort.by(direction, field).and(Sort.by("id")));
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.VALIDATION_ERROR, message);
    }
}