package com.fintech.transactionservice.service;

import com.fintech.transactionservice.dto.*;
import com.fintech.transactionservice.repositories.TransactionFilter;
import com.fintech.transactionservice.security.AuthenticatedUser;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface TransactionService {

    CreationResult createTransfer(AuthenticatedUser user, UUID idempotencyKey, TransferRequest request);

    CreationResult createWithdrawal(AuthenticatedUser user, UUID idempotencyKey, WithdrawalRequest request);

    CreationResult createDeposit(AuthenticatedUser user, UUID idempotencyKey, DepositRequest request);

    /** CLIENT : seulement la sienne (sinon 404). ANALYST : toutes, avec le bloc risk. */
    TransactionResponse getById(AuthenticatedUser user, UUID id);

    /** Pour un CLIENT, le service impose customerId = utilisateur du jeton, quoi que contienne le filtre. */
    PageResponse<TransactionResponse> search(AuthenticatedUser user, TransactionFilter filter, Pageable pageable);

    /** I-04 : applique le verdict d'une revue (APPROVE ou BLOCK). */
    TransactionResponse applyDecision(UUID transactionId, DecisionRequest request);
}