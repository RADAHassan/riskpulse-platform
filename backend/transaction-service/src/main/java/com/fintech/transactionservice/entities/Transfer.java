package com.fintech.transactionservice.entities;

import com.fintech.transactionservice.enums.TransactionMethod;
import com.fintech.transactionservice.enums.TransactionType;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import com.fintech.transactionservice.exception.BusinessException;
import com.fintech.transactionservice.exception.ErrorCode;

import java.util.EnumSet;
import java.util.Set;

@Entity
@DiscriminatorValue("TRANSFER")
@Getter
@Setter
@NoArgsConstructor
public class Transfer extends Transaction {

    private static final Set<TransactionMethod> ALLOWED =
            EnumSet.of(TransactionMethod.ONLINE, TransactionMethod.MOBILE);

    @Embedded
    private Beneficiary beneficiary;

    @Override
    public TransactionType getType() {
        return TransactionType.TRANSFER;
    }

    @Override
    public void validate() {
        if (!ALLOWED.contains(getMethod())) {
            throw new BusinessException(ErrorCode.INVALID_METHOD_FOR_TYPE,
                    "Méthode incompatible avec le type de transaction");
        }
        if (beneficiary == null || beneficiary.getAccountNumber() == null
                || beneficiary.getAccountNumber().isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "Bénéficiaire obligatoire pour un virement");
        }
    }
}