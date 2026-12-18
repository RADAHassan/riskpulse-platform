package com.fintech.risk.controller;

import com.fintech.risk.domain.ReviewStatus;
import com.fintech.risk.dto.*;
import com.fintech.risk.exception.ApiException;
import com.fintech.risk.service.ReviewService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/risk/reviews")
@RequiredArgsConstructor
public class ReviewController {

    private static final Set<String> SORTABLE = Set.of("createdAt", "reviewedAt");

    private final ReviewService reviewService;

    /** R-01 : file des revues (défaut PENDING, plus anciennes d'abord). */
    @GetMapping
    public PageResponse<ReviewResponse> list(
            @RequestParam(defaultValue = "PENDING") ReviewStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,asc") String sort) {

        if (page < 0 || size < 1 || size > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "page >= 0 et 1 <= size <= 100");
        }
        String[] s = sort.split(",");
        if (!SORTABLE.contains(s[0]) || (s.length > 1 && !s[1].matches("(?i)asc|desc"))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Tri non autorisé");
        }
        Sort.Direction dir = s.length > 1 ? Sort.Direction.fromString(s[1]) : Sort.Direction.ASC;
        return PageResponse.of(reviewService.list(status, PageRequest.of(page, size, Sort.by(dir, s[0]))));
    }

    /** R-02 */
    @GetMapping("/{id}")
    public ReviewResponse get(@PathVariable UUID id) {
        return reviewService.get(id);
    }

    /** R-03 : valider ou bloquer. */
    @PostMapping("/{id}/verdict")
    public ReviewResponse verdict(@PathVariable UUID id, @Valid @RequestBody VerdictRequest request,
                                  Authentication auth) {
        UUID analystId = UUID.fromString(auth.getName());
        return reviewService.verdict(id, analystId, request, MDC.get("correlationId"));
    }
}