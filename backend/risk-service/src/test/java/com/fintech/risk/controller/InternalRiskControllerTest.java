package com.fintech.risk.controller;

import com.fintech.risk.domain.DecisionReason;
import com.fintech.risk.domain.RiskDecision;
import com.fintech.risk.dto.AssessmentResponse;
import com.fintech.risk.security.SecurityConfig;
import com.fintech.risk.service.RiskService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = InternalRiskController.class,
        properties = "security.internal-token=test-token")
@Import({
        SecurityConfig.class,
        org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration.class
})
class InternalRiskControllerTest {

    private static final String URL = "/internal/risk/assessments";
    private static final String TOKEN = "test-token";

    private static final String VALID_BODY = """
            {"transactionId":"11111111-1111-1111-1111-111111111111",
             "userId":"22222222-2222-2222-2222-222222222222",
             "type":"TRANSFER","method":"ONLINE","amount":1500.00,"currency":"MAD",
             "createdAt":"2026-12-18T14:30:00Z","accountType":"CHECKING",
             "accountAgeDays":400,"balanceBefore":8000.00,"customerAgeYears":35,
             "destinationAccountNumber":"ACC-123"}""";

    @Autowired MockMvc mvc;
    @MockitoBean RiskService riskService;

    // ------------------------------------------------------ jeton de service

    @Test
    void sansJetonDeService_401_auFormatDuContrat() throws Exception {
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.path").value(URL))
                .andExpect(jsonPath("$.timestamp").exists());
        verifyNoInteractions(riskService);
    }

    @Test
    void mauvaisJetonDeService_401() throws Exception {
        mvc.perform(post(URL).header("X-Service-Token", "autre-chose")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        verifyNoInteractions(riskService);
    }

    @Test
    void enTeteUtilisateurSansJetonDeService_401() throws Exception {
        // un client ne peut pas se faire passer pour un service avec un en-tête X-User-Role
        mvc.perform(post(URL).header("X-User-Id", UUID.randomUUID().toString())
                        .header("X-User-Role", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(riskService);
    }

    // ------------------------------------------------------------ cas nominal

    @Test
    void evaluationValide_200_etCorrelationIdPropage() throws Exception {
        UUID assessmentId = UUID.randomUUID();
        when(riskService.assess(any(), eq("corr-42"))).thenReturn(new AssessmentResponse(
                assessmentId, RiskDecision.APPROVE, DecisionReason.LOW_RISK,
                new BigDecimal("0.05"), new BigDecimal("0.10"), "v3", null));

        mvc.perform(post(URL).header("X-Service-Token", TOKEN)
                        .header("X-Correlation-Id", "corr-42")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-Id", "corr-42"))
                .andExpect(jsonPath("$.assessmentId").value(assessmentId.toString()))
                .andExpect(jsonPath("$.decision").value("APPROVE"))
                .andExpect(jsonPath("$.reason").value("LOW_RISK"))
                .andExpect(jsonPath("$.modelVersion").value("v3"))
                .andExpect(jsonPath("$.reviewId").doesNotExist());   // null omis (contrat 4.1)
        verify(riskService).assess(any(), eq("corr-42"));
    }

    @Test
    void repliMlIndisponible_champsAbsentsDeLaReponse() throws Exception {
        when(riskService.assess(any(), any())).thenReturn(new AssessmentResponse(
                UUID.randomUUID(), RiskDecision.REVIEW, DecisionReason.ML_UNAVAILABLE,
                null, null, null, UUID.randomUUID()));

        mvc.perform(post(URL).header("X-Service-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decision").value("REVIEW"))
                .andExpect(jsonPath("$.reason").value("ML_UNAVAILABLE"))
                .andExpect(jsonPath("$.reviewId").exists())
                .andExpect(jsonPath("$.probability").doesNotExist())
                .andExpect(jsonPath("$.uncertainty").doesNotExist())
                .andExpect(jsonPath("$.modelVersion").doesNotExist());
    }

    @Test
    void sansEnteteDeCorrelation_unIdentifiantEstGenereDansLaReponse() throws Exception {
        when(riskService.assess(any(), any())).thenReturn(new AssessmentResponse(
                UUID.randomUUID(), RiskDecision.APPROVE, DecisionReason.LOW_RISK,
                new BigDecimal("0.05"), new BigDecimal("0.10"), "v3", null));

        mvc.perform(post(URL).header("X-Service-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Correlation-Id"));
    }

    // ------------------------------------------------------------- validation

    @Test
    void corpsInvalide_400_etToutesLesErreursListeesEnsemble() throws Exception {
        String invalid = """
                {"transactionId":"11111111-1111-1111-1111-111111111111",
                 "userId":"22222222-2222-2222-2222-222222222222",
                 "type":"LOAN","method":"ONLINE","amount":-5,"currency":"MA",
                 "createdAt":"2026-12-18T14:30:00Z","accountType":"CHECKING",
                 "accountAgeDays":400,"balanceBefore":8000.00,"customerAgeYears":35}""";

        mvc.perform(post(URL).header("X-Service-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(invalid))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.length()").value(3))
                .andExpect(jsonPath("$.details[?(@.field=='type')]").exists())
                .andExpect(jsonPath("$.details[?(@.field=='amount')]").exists())
                .andExpect(jsonPath("$.details[?(@.field=='currency')]").exists());
        verifyNoInteractions(riskService);
    }

    @Test
    void champsObligatoiresAbsents_400() throws Exception {
        mvc.perform(post(URL).header("X-Service-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(riskService);
    }

    @Test
    void jsonMalForme_400() throws Exception {
        mvc.perform(post(URL).header("X-Service-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{pas du json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(riskService);
    }
}