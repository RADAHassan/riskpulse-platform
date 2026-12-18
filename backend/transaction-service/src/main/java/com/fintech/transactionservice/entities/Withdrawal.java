package com.fintech.transactionservice.entities;

import com.fintech.transactionservice.enums.TransactionMethod;
import com.fintech.transactionservice.enums.TransactionType;
import com.fintech.transactionservice.exception.BusinessException;
import com.fintech.transactionservice.exception.ErrorCode;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import lombok.NoArgsConstructor;

import java.util.EnumSet;
import java.util.Set;

@Entity
@DiscriminatorValue("WITHDRAWAL")
@NoArgsConstructor
public class Withdrawal extends Transaction {

    private static final Set<TransactionMethod> ALLOWED =
            EnumSet.of(TransactionMethod.ATM, TransactionMethod.BRANCH);

    @Override
    public TransactionType getType() {
        return TransactionType.WITHDRAWAL;
    }

    @Override
    public void validate() {
        if (!ALLOWED.contains(getMethod())) {
            throw new BusinessException(ErrorCode.INVALID_METHOD_FOR_TYPE,
                    "Méthode incompatible avec le type de transaction");
        }
    }
}