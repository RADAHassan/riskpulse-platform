package com.fintech.transactionservice.dto;

public record CreationResult(TransactionResponse transaction, boolean replayed) {}