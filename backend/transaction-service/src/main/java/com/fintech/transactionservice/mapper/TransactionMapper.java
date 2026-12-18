package com.fintech.transactionservice.mapper;

import com.fintech.transactionservice.dto.RiskResponse;
import com.fintech.transactionservice.dto.TransactionResponse;
import com.fintech.transactionservice.entities.RiskInfo;
import com.fintech.transactionservice.entities.Transaction;
import com.fintech.transactionservice.entities.Transfer;
import com.fintech.transactionservice.enums.TransactionType;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface TransactionMapper {

    default TransactionResponse toResponse(Transaction t) {
        boolean transfer = t instanceof Transfer;
        String destination = transfer && ((Transfer) t).getBeneficiary() != null
                ? ((Transfer) t).getBeneficiary().getAccountNumber() : null;

        return new TransactionResponse(
                t.getId(),
                t.getReference(),
                t.getType(),
                t.getStatus(),
                t.getAmount(),
                t.getCurrency(),
                t.getMethod(),
                t.getDescription(),
                transfer ? null : t.getAccountId(),
                transfer ? t.getAccountId() : null,
                destination,
                t.getCreatedAt(),
                t.getUpdatedAt(),
                toRisk(t.getRisk()));
    }

    /** Version pour un CLIENT : jamais de bloc risk. */
    default TransactionResponse toClientResponse(Transaction t) {
        return toResponse(t).withoutRisk();
    }

    default RiskResponse toRisk(RiskInfo r) {
        if (r == null || r.getDecision() == null) {
            return null;
        }
        return new RiskResponse(r.getDecision(), r.getReason(),
                r.getProbability(), r.getUncertainty(), r.getModelVersion());
    }
}