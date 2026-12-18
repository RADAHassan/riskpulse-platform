package com.fintech.transactionservice.controller;

import com.fintech.transactionservice.dto.DecisionRequest;
import com.fintech.transactionservice.dto.TransactionResponse;
import com.fintech.transactionservice.service.TransactionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/internal/transactions")
@Tag(name = "Interne (risk-service)")
public class InternalTransactionController {

    private final TransactionService service;

    public InternalTransactionController(TransactionService service) {
        this.service = service;
    }

    @PutMapping("/{id}/decision")
    @Operation(summary = "I-04 Appliquer le verdict d'une revue (appelé par risk-service)")
    public TransactionResponse applyDecision(@PathVariable UUID id,
                                             @Valid @RequestBody DecisionRequest request) {
        return service.applyDecision(id, request);
    }
}