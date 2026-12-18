package com.fintech.transactionservice.client;

import com.fintech.transactionservice.dto.InternalAccount;
import com.fintech.transactionservice.dto.MovementRequest;
import com.fintech.transactionservice.dto.MovementResponse;
import com.fintech.transactionservice.exception.BusinessException;
import com.fintech.transactionservice.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Component
public class CustomerClient {

    /** Codes métier de customer-service retransmis tels quels au client. */
    private static final Set<ErrorCode> PASS_THROUGH = Set.of(
            ErrorCode.ACCOUNT_NOT_FOUND, ErrorCode.CUSTOMER_NOT_ACTIVE, ErrorCode.ACCOUNT_FROZEN,
            ErrorCode.ACCOUNT_CLOSED, ErrorCode.INSUFFICIENT_FUNDS, ErrorCode.CURRENCY_MISMATCH,
            ErrorCode.IDEMPOTENCY_KEY_REUSED, ErrorCode.SAME_ACCOUNT_TRANSFER);

    private static final Pattern CODE = Pattern.compile("\"code\"\\s*:\\s*\"([A-Z_]+)\"");

    private final RestClient readClient;
    private final RestClient movementClient;

    public CustomerClient(@Qualifier("customerRead") RestClient readClient,
                          @Qualifier("customerMovement") RestClient movementClient) {
        this.readClient = readClient;
        this.movementClient = movementClient;
    }

    /** I-01 : GET /internal/accounts/{id}. Lance ACCOUNT_NOT_FOUND si inconnu. */
    public InternalAccount getAccount(UUID accountId) {
        return call(1, () -> readClient.get()
                .uri("/internal/accounts/{id}", accountId)
                .retrieve()
                .onStatus(HttpStatusCode::isError, (req, res) -> {
                    throw toException(res.getStatusCode(), body(res));
                })
                .body(InternalAccount.class));
    }

    /** I-01 : GET /internal/accounts?accountNumber=... (destinataire d'un virement). */
    public Optional<InternalAccount> findByAccountNumber(String accountNumber) {
        try {
            return Optional.ofNullable(call(1, () -> readClient.get()
                    .uri(b -> b.path("/internal/accounts")
                            .queryParam("accountNumber", accountNumber).build())
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (req, res) -> {
                        throw toException(res.getStatusCode(), body(res));
                    })
                    .body(InternalAccount.class)));
        } catch (BusinessException e) {
            if (e.getCode() == ErrorCode.ACCOUNT_NOT_FOUND) {
                return Optional.empty();
            }
            throw e;
        }
    }

    /** I-02 : POST /internal/accounts/movements. Rejouable : transactionId = clé d'idempotence. */
    public MovementResponse applyMovement(MovementRequest movement) {
        return call(1, () -> movementClient.post()
                .uri("/internal/accounts/movements")
                .contentType(MediaType.APPLICATION_JSON)
                .body(movement)
                .retrieve()
                .onStatus(HttpStatusCode::isError, (req, res) -> {
                    throw toException(res.getStatusCode(), body(res));
                })
                .body(MovementResponse.class));
    }

    // ---------- Utilitaires ----------

    /** Reprend uniquement sur panne réseau ou délai dépassé, jamais sur une erreur métier. */
    private <T> T call(int retries, Supplier<T> action) {
        for (int attempt = 0; ; attempt++) {
            try {
                T result = action.get();
                if (result == null) {
                    throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE,
                            "Réponse vide de customer-service");
                }
                return result;
            } catch (ResourceAccessException e) {
                if (attempt >= retries) {
                    log.warn("customer-service injoignable après {} tentative(s) : {}",
                            attempt + 1, e.getMessage());
                    throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE,
                            "Service client indisponible", e);
                }
                log.info("customer-service : nouvelle tentative ({}/{})", attempt + 1, retries);
            }
        }
    }

    private BusinessException toException(HttpStatusCode status, String body) {
        ErrorCode remote = parseCode(body);
        if (remote != null && PASS_THROUGH.contains(remote)) {
            return new BusinessException(remote, messageFor(remote));
        }
        int s = status.value();
        if (s == 404) {
            return new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND, "Compte introuvable");
        }
        if (s == 401 || s == 403) {
            log.error("customer-service refuse l'appel interne ({}). Vérifier INTERNAL_SERVICE_TOKEN", s);
            return new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "Service client indisponible");
        }
        if (s >= 400 && s < 500) {
            log.warn("customer-service a répondu {} : {}", s, body);
            return new BusinessException(ErrorCode.VALIDATION_ERROR, "Requête refusée par le service client");
        }
        log.warn("customer-service a répondu {}", s);
        return new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "Service client indisponible");
    }

    private static ErrorCode parseCode(String body) {
        Matcher m = CODE.matcher(body);
        if (!m.find()) {
            return null;
        }
        try {
            return ErrorCode.valueOf(m.group(1));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String messageFor(ErrorCode code) {
        return switch (code) {
            case ACCOUNT_NOT_FOUND -> "Compte introuvable";
            case CUSTOMER_NOT_ACTIVE -> "Client suspendu ou clôturé";
            case ACCOUNT_FROZEN -> "Compte gelé";
            case ACCOUNT_CLOSED -> "Compte clôturé";
            case INSUFFICIENT_FUNDS -> "Solde disponible insuffisant";
            case CURRENCY_MISMATCH -> "Devise différente de celle du compte";
            case IDEMPOTENCY_KEY_REUSED -> "Mouvement déjà enregistré avec un contenu différent";
            default -> "Opération refusée";
        };
    }

    private static String body(ClientHttpResponse res) throws IOException {
        return new String(res.getBody().readAllBytes(), StandardCharsets.UTF_8);
    }
}