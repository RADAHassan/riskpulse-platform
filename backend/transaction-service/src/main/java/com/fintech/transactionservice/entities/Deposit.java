package com.fintech.transactionservice.entities;

import com.fintech.transactionservice.enums.TransactionMethod;
import com.fintech.transactionservice.enums.TransactionType;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import lombok.NoArgsConstructor;
import com.fintech.transactionservice.exception.BusinessException;
import com.fintech.transactionservice.exception.ErrorCode;

import java.util.EnumSet;
import java.util.Set;

@Entity
@DiscriminatorValue("DEPOSIT")
@NoArgsConstructor
public class Deposit extends Transaction {

    private static final Set<TransactionMethod> ALLOWED = EnumSet.of(
            TransactionMethod.CASH, TransactionMethod.CHEQUE, TransactionMethod.BANK_TRANSFER);

    @Override
    public TransactionType getType() {
        return TransactionType.DEPOSIT;
    }

    @Override
    public void validate() {
        if (!ALLOWED.contains(getMethod())) {
            throw new BusinessException(ErrorCode.INVALID_METHOD_FOR_TYPE,
                    "Méthode incompatible avec le type de transaction");
        }
    }
}