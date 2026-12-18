package com.fintech.transactionservice.repositories;

import com.fintech.transactionservice.entities.*;
import com.fintech.transactionservice.enums.TransactionType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;

public final class TransactionSpecifications {

    private TransactionSpecifications() {}

    public static Specification<Transaction> from(TransactionFilter f) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (f.customerId() != null) {
                predicates.add(cb.equal(root.get("customerId"), f.customerId()));
            }
            if (f.accountId() != null) {
                predicates.add(cb.equal(root.get("accountId"), f.accountId()));
            }
            if (f.status() != null) {
                predicates.add(cb.equal(root.get("status"), f.status()));
            }
            if (f.type() != null) {
                // "type" est le discriminant : on filtre par classe d'entité
                predicates.add(cb.equal(root.type(), classOf(f.type())));
            }
            if (f.from() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), f.from()));
            }
            if (f.to() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), f.to()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private static Class<? extends Transaction> classOf(TransactionType type) {
        return switch (type) {
            case TRANSFER -> Transfer.class;
            case WITHDRAWAL -> Withdrawal.class;
            case DEPOSIT -> Deposit.class;
        };
    }
}