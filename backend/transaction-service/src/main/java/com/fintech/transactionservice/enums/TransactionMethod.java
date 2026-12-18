package com.fintech.transactionservice.enums;

public enum TransactionMethod {
    CASH, CHEQUE, BANK_TRANSFER,   // DEPOSIT
    ATM, BRANCH,                   // WITHDRAWAL
    ONLINE, MOBILE                 // TRANSFER
}