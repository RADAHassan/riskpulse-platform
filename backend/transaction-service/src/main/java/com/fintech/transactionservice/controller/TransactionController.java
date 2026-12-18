package com.fintech.transactionservice.controller;

import com.fintech.transactionservice.dto.*;
import com.fintech.transactionservice.enums.TransactionStatus;
import com.fintech.transactionservice.enums.TransactionType;
import com.fintech.transactionservice.exception.BusinessException;
import com.fintech.transactionservice.exception.ErrorCode;
import com.fintech.transactionservice.repositories.TransactionFilter;
import com.fintech.transactionservice.security.AuthenticatedUser;
import com.fintech.transactionservice.service.TransactionService;
import com.fintech.transactionservice.util.PageableFactory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/transactions")
@Tag(name = "Transactions")
@SecurityRequirement(name = "bearerAuth")
public class TransactionController {

    private static final String REPLAY_HEADER = "Idempotent-Replay";

    private final TransactionService service;

    public TransactionController(TransactionService service) {
        this.service = service;
    }

    // ---------- Création (CLIENT) ----------

    @PostMapping("/transfers")
    @Operation(summary = "T-01 Créer un virement")
    public ResponseEntity<TransactionResponse> createTransfer(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        return created(service.createTransfer(user, idempotencyKey, request));
    }

    @PostMapping("/withdrawals")
    @Operation(summary = "T-02 Créer un retrait")
    public ResponseEntity<TransactionResponse> createWithdrawal(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody WithdrawalRequest request) {
        return created(service.createWithdrawal(user, idempotencyKey, request));
    }

    @PostMapping("/deposits")
    @Operation(summary = "T-03 Créer un dépôt")
    public ResponseEntity<TransactionResponse> createDeposit(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody DepositRequest request) {
        return created(service.createDeposit(user, idempotencyKey, request));
    }

    // ---------- Lecture (CLIENT, ANALYST) ----------

    @GetMapping("/{id}")
    @Operation(summary = "T-04 Détail d'une transaction")
    public TransactionResponse getById(@AuthenticationPrincipal AuthenticatedUser user,
                                       @PathVariable UUID id) {
        return service.getById(user, id);
    }

    @GetMapping
    @Operation(summary = "T-05 Historique filtrable et paginé")
    public PageResponse<TransactionResponse> search(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(required = false) UUID accountId,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) TransactionStatus status,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) UUID customerId,   // ANALYST seulement, ignoré pour un CLIENT
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {

        Instant fromInstant = parseBound(from, false);
        Instant toInstant = parseBound(to, true);
        if (fromInstant != null && toInstant != null && fromInstant.isAfter(toInstant)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "from doit précéder to");
        }

        TransactionFilter filter = new TransactionFilter(
                customerId, accountId, type, status, fromInstant, toInstant);
        return service.search(user, filter, PageableFactory.of(page, size, sort));
    }

    // ---------- Utilitaires ----------

    private ResponseEntity<TransactionResponse> created(CreationResult result) {
        TransactionResponse tx = result.transaction();
        ResponseEntity.BodyBuilder builder = ResponseEntity
                .created(URI.create("/api/v1/transactions/" + tx.id()));
        if (result.replayed()) {
            builder.header(REPLAY_HEADER, "true");
        }
        return builder.body(tx);
    }

    /**
     * Accepte une date-heure ISO 8601 (2026-11-09T14:30:00Z) ou une date seule (2026-11-09).
     * Date seule : début de journée UTC pour "from", fin de journée UTC pour "to" (bornes incluses).
     */
    private static Instant parseBound(String value, boolean endOfBound) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            if (value.length() == 10) {
                LocalDate date = LocalDate.parse(value);
                return endOfBound
                        ? date.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusNanos(1)
                        : date.atStartOfDay(ZoneOffset.UTC).toInstant();
            }
            return Instant.parse(value);
        } catch (DateTimeParseException e) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "Date invalide (format ISO 8601 attendu) : " + value);
        }
    }
}