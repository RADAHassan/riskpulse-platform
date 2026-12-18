package com.fintech.transactionservice.service;

import com.fintech.transactionservice.client.CustomerClient;
import com.fintech.transactionservice.client.RiskClient;
import com.fintech.transactionservice.client.RiskUnavailableException;
import com.fintech.transactionservice.dto.*;
import com.fintech.transactionservice.entities.*;
import com.fintech.transactionservice.enums.RiskDecision;
import com.fintech.transactionservice.enums.TransactionMethod;
import com.fintech.transactionservice.enums.TransactionStatus;
import com.fintech.transactionservice.exception.BusinessException;
import com.fintech.transactionservice.exception.ErrorCode;
import com.fintech.transactionservice.mapper.TransactionMapper;
import com.fintech.transactionservice.repositories.TransactionFilter;
import com.fintech.transactionservice.repositories.TransactionRepository;
import com.fintech.transactionservice.repositories.TransactionSpecifications;
import com.fintech.transactionservice.security.AuthenticatedUser;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

/**
 * Les appels HTTP (customer, risk) se font HORS transaction SQL :
 * chaque save() est sa propre transaction courte, pour ne pas garder
 * une connexion à la base pendant qu'on attend un autre service.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TransactionServiceImpl implements TransactionService {

    private final TransactionRepository repository;
    private final TransactionMapper mapper;
    private final CustomerClient customerClient;
    private final RiskClient riskClient;
    private final MeterRegistry meterRegistry;

    // =====================================================================
    // Création (T-01, T-02, T-03)
    // =====================================================================

    @Override
    public CreationResult createTransfer(AuthenticatedUser user, UUID key, TransferRequest req) {
        String destination = req.destinationAccountNumber().trim();
        String hash = sha256("TRANSFER", req.sourceAccountId().toString(), destination,
                money(req.amount()), req.currency(), req.method().name(), nz(req.description()));

        Optional<CreationResult> replay = findReplay(user.userId(), key, hash);
        if (replay.isPresent()) {
            return replay.get();
        }

        Transfer tx = new Transfer();
        fill(tx, user, key, hash, req.sourceAccountId(), req.amount(), req.currency(),
                req.method(), req.description());
        Beneficiary beneficiary = new Beneficiary();
        beneficiary.setAccountNumber(destination);
        tx.setBeneficiary(beneficiary);
        tx.validate();

        InternalAccount source = loadOwnedAccount(user, req.sourceAccountId());
        checkAccount(source, req.currency(), true, req.amount());

        InternalAccount dest = customerClient.findByAccountNumber(destination)
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND,
                        "Compte destinataire introuvable"));
        if (dest.accountId().equals(source.accountId())) {
            throw new BusinessException(ErrorCode.SAME_ACCOUNT_TRANSFER,
                    "Source et destination identiques");
        }
        if ("CLOSED".equals(dest.status())) {
            throw new BusinessException(ErrorCode.ACCOUNT_CLOSED, "Compte destinataire clôturé");
        }
        return process(tx, source, destination);
    }

    @Override
    public CreationResult createWithdrawal(AuthenticatedUser user, UUID key, WithdrawalRequest req) {
        String hash = sha256("WITHDRAWAL", req.accountId().toString(), money(req.amount()),
                req.currency(), req.method().name(), nz(req.description()));

        Optional<CreationResult> replay = findReplay(user.userId(), key, hash);
        if (replay.isPresent()) {
            return replay.get();
        }

        Withdrawal tx = new Withdrawal();
        fill(tx, user, key, hash, req.accountId(), req.amount(), req.currency(),
                req.method(), req.description());
        tx.validate();

        InternalAccount account = loadOwnedAccount(user, req.accountId());
        checkAccount(account, req.currency(), true, req.amount());
        return process(tx, account, null);
    }

    @Override
    public CreationResult createDeposit(AuthenticatedUser user, UUID key, DepositRequest req) {
        String hash = sha256("DEPOSIT", req.accountId().toString(), money(req.amount()),
                req.currency(), req.method().name(), nz(req.description()));

        Optional<CreationResult> replay = findReplay(user.userId(), key, hash);
        if (replay.isPresent()) {
            return replay.get();
        }

        Deposit tx = new Deposit();
        fill(tx, user, key, hash, req.accountId(), req.amount(), req.currency(),
                req.method(), req.description());
        tx.validate();

        InternalAccount account = loadOwnedAccount(user, req.accountId());
        checkAccount(account, req.currency(), false, req.amount());
        return process(tx, account, null);
    }

    // =====================================================================
    // Lecture (T-04, T-05)
    // =====================================================================

    @Override
    @Transactional(readOnly = true)
    public TransactionResponse getById(AuthenticatedUser user, UUID id) {
        Transaction tx = isAnalyst(user)
                ? repository.findById(id).orElse(null)
                : repository.findByIdAndCustomerId(id, user.userId()).orElse(null);
        if (tx == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "Transaction introuvable");
        }
        return present(user, tx);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<TransactionResponse> search(AuthenticatedUser user,
                                                    TransactionFilter filter, Pageable pageable) {
        // Un CLIENT ne voit que ses transactions, quoi que contienne le filtre
        TransactionFilter effective = isAnalyst(user) ? filter
                : new TransactionFilter(user.userId(), filter.accountId(), filter.type(),
                filter.status(), filter.from(), filter.to());
        Page<Transaction> page = repository.findAll(TransactionSpecifications.from(effective), pageable);
        return PageResponse.of(page, t -> present(user, t));
    }

    // =====================================================================
    // I-04 : verdict d'une revue
    // =====================================================================

    @Override
    public TransactionResponse applyDecision(UUID transactionId, DecisionRequest req) {
        if (req.decision() == RiskDecision.REVIEW) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "Le verdict doit être APPROVE ou BLOCK");
        }
        Transaction tx = repository.findById(transactionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "Transaction introuvable"));
        if (tx.getStatus() != TransactionStatus.UNDER_REVIEW) {
            throw new BusinessException(ErrorCode.REVIEW_ALREADY_DONE, "Verdict déjà rendu");
        }

        if (req.decision() == RiskDecision.APPROVE) {
            approveWithMovement(tx);
        } else {
            tx.block();
        }
        try {
            tx = repository.saveAndFlush(tx);
        } catch (ObjectOptimisticLockingFailureException e) {
            // Un autre traitement a modifié la transaction entre-temps
            throw new BusinessException(ErrorCode.REVIEW_ALREADY_DONE, "Verdict déjà rendu");
        }
        log.info("Verdict {} appliqué à la transaction {} (analyste {})",
                req.decision(), tx.getId(), req.analystId());
        return mapper.toResponse(tx);
    }

    // =====================================================================
    // Cœur du flux de création
    // =====================================================================

    private CreationResult process(Transaction tx, InternalAccount source, String destinationNumber) {
        // 1. Enregistrer en PENDING (risk-service a besoin de l'identifiant)
        Transaction saved;
        try {
            saved = repository.saveAndFlush(tx);
        } catch (DataIntegrityViolationException e) {
            // Course : une requête avec la même clé vient d'être créée en parallèle
            return findReplay(tx.getCustomerId(), tx.getIdempotencyKey(), tx.getRequestHash())
                    .orElseThrow(() -> e);
        }

        // 2. Évaluer le risque (repli vers la revue humaine si indisponible)
        RiskDecision decision = assessRisk(saved, source, destinationNumber);

        // 3. Appliquer la décision
        switch (decision) {
            case APPROVE -> approveWithMovement(saved);
            case BLOCK -> saved.block();
            case REVIEW -> saved.sendToReview();
        }
        saved = repository.save(saved);
        countCreated(saved);
        return new CreationResult(mapper.toClientResponse(saved), false);
    }

    private RiskDecision assessRisk(Transaction tx, InternalAccount source, String destinationNumber) {
        AssessmentRequest request = new AssessmentRequest(
                tx.getId(), tx.getCustomerId(), tx.getType().name(), tx.getMethod().name(),
                tx.getAmount(), tx.getCurrency(), tx.getCreatedAt(),
                source.type(), source.accountAgeDays(), source.balance(),
                source.customerAgeYears(), destinationNumber);

        RiskInfo info = new RiskInfo();
        RiskDecision decision;
        try {
            AssessmentResponse r = riskClient.assess(request);
            info.setAssessmentId(r.assessmentId());
            info.setDecision(r.decision());
            info.setReason(r.reason());
            info.setProbability(r.probability());
            info.setUncertainty(r.uncertainty());
            info.setModelVersion(r.modelVersion());
            info.setReviewId(r.reviewId());
            decision = r.decision();
        } catch (RiskUnavailableException e) {
            // Règle du projet : jamais de blocage aveugle, toujours la revue humaine
            log.warn("risk-service indisponible pour {} : repli vers UNDER_REVIEW", tx.getId());
            info.setDecision(RiskDecision.REVIEW);
            info.setReason("ML_UNAVAILABLE");
            decision = RiskDecision.REVIEW;
        }
        tx.setRisk(info);
        return decision;
    }

    /** Déplace l'argent puis approuve. En cas d'échec : FAILED, puis l'erreur remonte. */
    private void approveWithMovement(Transaction tx) {
        try {
            applyMovement(tx);
            tx.approve();
        } catch (BusinessException e) {
            tx.fail(e.getCode().name());
            repository.save(tx);
            if (tx.getCreatedAt() != null) {
                countCreated(tx);
            }
            throw e;
        }
    }

    private void applyMovement(Transaction tx) {
        MovementRequest movement;
        if (tx instanceof Transfer transfer) {
            String number = transfer.getBeneficiary().getAccountNumber();
            InternalAccount dest = customerClient.findByAccountNumber(number)
                    .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND,
                            "Compte destinataire introuvable"));
            movement = MovementRequest.transfer(tx.getId(), tx.getAccountId(), dest.accountId(),
                    tx.getAmount(), tx.getCurrency());
        } else if (tx instanceof Withdrawal) {
            movement = MovementRequest.debit(tx.getId(), tx.getAccountId(),
                    tx.getAmount(), tx.getCurrency());
        } else {
            movement = MovementRequest.credit(tx.getId(), tx.getAccountId(),
                    tx.getAmount(), tx.getCurrency());
        }
        customerClient.applyMovement(movement);
    }

    // =====================================================================
    // Vérifications et utilitaires
    // =====================================================================

    private InternalAccount loadOwnedAccount(AuthenticatedUser user, UUID accountId) {
        InternalAccount account = customerClient.getAccount(accountId);
        // Compte d'un autre : 404, comme s'il n'existait pas (contrat 5.3)
        if (!user.userId().equals(account.ownerUserId())) {
            throw new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND, "Compte introuvable");
        }
        return account;
    }

    private void checkAccount(InternalAccount acc, String currency, boolean debit, BigDecimal amount) {
        if (!"ACTIVE".equals(acc.customerStatus())) {
            throw new BusinessException(ErrorCode.CUSTOMER_NOT_ACTIVE, "Client suspendu ou clôturé");
        }
        if ("CLOSED".equals(acc.status())) {
            throw new BusinessException(ErrorCode.ACCOUNT_CLOSED, "Compte clôturé");
        }
        if (debit && "FROZEN".equals(acc.status())) {
            throw new BusinessException(ErrorCode.ACCOUNT_FROZEN, "Compte gelé");
        }
        if (!currency.equals(acc.currency())) {
            throw new BusinessException(ErrorCode.CURRENCY_MISMATCH,
                    "Devise différente de celle du compte");
        }
        if (debit && acc.availableBalance() != null
                && amount.compareTo(acc.availableBalance()) > 0) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_FUNDS, "Solde disponible insuffisant");
        }
    }

    private Optional<CreationResult> findReplay(UUID customerId, UUID key, String hash) {
        return repository.findByCustomerIdAndIdempotencyKey(customerId, key).map(existing -> {
            if (!existing.getRequestHash().equals(hash)) {
                throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED,
                        "Cette clé d'idempotence a déjà servi pour une autre requête");
            }
            return new CreationResult(mapper.toClientResponse(existing), true);
        });
    }

    private void fill(Transaction tx, AuthenticatedUser user, UUID key, String hash,
                      UUID accountId, BigDecimal amount, String currency,
                      TransactionMethod method, String description) {
        tx.setCustomerId(user.userId());
        tx.setAccountId(accountId);
        tx.setAmount(amount.setScale(2, RoundingMode.HALF_UP));
        tx.setCurrency(currency);
        tx.setMethod(method);
        tx.setDescription(description == null || description.isBlank() ? null : description.trim());
        tx.setIdempotencyKey(key);
        tx.setRequestHash(hash);
    }

    private TransactionResponse present(AuthenticatedUser user, Transaction tx) {
        return isAnalyst(user) ? mapper.toResponse(tx) : mapper.toClientResponse(tx);
    }

    private boolean isAnalyst(AuthenticatedUser user) {
        return "ANALYST".equals(user.role());
    }

    private void countCreated(Transaction tx) {
        // Exposée par Prometheus sous le nom fintech_transactions_created_total
        meterRegistry.counter("fintech.transactions.created",
                "type", tx.getType().name(),
                "status", tx.getStatus().name()).increment();
    }

    private static String money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }

    private static String sha256(String... parts) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(String.join("|", parts).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}