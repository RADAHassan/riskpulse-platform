package com.fintech.risk.controller;

import com.fintech.risk.domain.ReviewStatus;
import com.fintech.risk.domain.RiskDecision;
import com.fintech.risk.dto.ReviewResponse;
import com.fintech.risk.dto.VerdictRequest;
import com.fintech.risk.exception.ApiException;
import com.fintech.risk.security.SecurityConfig;
import com.fintech.risk.service.ReviewService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ReviewController.class,
        properties = "security.internal-token=test-token")
@Import({
        SecurityConfig.class,
        org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration.class
})
class ReviewControllerTest {

    private static final String BASE = "/api/v1/risk/reviews";
    private static final String TOKEN = "test-token";

    private final UUID analystId = UUID.randomUUID();
    private final UUID reviewId = UUID.randomUUID();
    private final UUID transactionId = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @MockitoBean ReviewService reviewService;

    // ------------------------------------------------------------------ outils

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder b, String role) {
        return b.header("X-Service-Token", TOKEN)
                .header("X-User-Id", analystId.toString())
                .header("X-User-Role", role);
    }

    private MockHttpServletRequestBuilder asAnalyst(MockHttpServletRequestBuilder b) {
        return as(b, "ANALYST");
    }

    private ReviewResponse pending() {
        return new ReviewResponse(reviewId, transactionId, ReviewStatus.PENDING, Instant.now(),
                new ReviewResponse.AssessmentView(RiskDecision.REVIEW, "GRAY_ZONE",
                        new BigDecimal("0.50"), new BigDecimal("0.10"), "v3"),
                null, null, null, null);
    }

    private ReviewResponse done(RiskDecision verdict) {
        return new ReviewResponse(reviewId, transactionId, ReviewStatus.DONE, Instant.now(),
                new ReviewResponse.AssessmentView(RiskDecision.REVIEW, "GRAY_ZONE",
                        new BigDecimal("0.50"), new BigDecimal("0.10"), "v3"),
                verdict, "Montant incohérent avec l'historique", analystId, Instant.now());
    }

    private static final String VALID_VERDICT =
            "{\"verdict\":\"BLOCK\",\"comment\":\"Montant incohérent avec l'historique\"}";

    // --------------------------------------------------------------- sécurité

    @Test
    void sansJetonDeService_401() throws Exception {
        mvc.perform(get(BASE).header("X-User-Id", analystId.toString())
                        .header("X-User-Role", "ANALYST"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        verifyNoInteractions(reviewService);
    }

    @Test
    void jetonDeServiceSansUtilisateur_401() throws Exception {
        mvc.perform(get(BASE).header("X-Service-Token", TOKEN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        verifyNoInteractions(reviewService);
    }

    @Test
    void identifiantUtilisateurQuiNEstPasUnUuid_401() throws Exception {
        mvc.perform(get(BASE).header("X-Service-Token", TOKEN)
                        .header("X-User-Id", "pas-un-uuid").header("X-User-Role", "ANALYST"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(reviewService);
    }

    @Test
    void roleInconnu_401() throws Exception {
        mvc.perform(as(get(BASE), "SUPERUSER"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(reviewService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLIENT", "ADMIN"})
    void autreQueAnalyste_403(String role) throws Exception {
        mvc.perform(as(get(BASE), role))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(as(post(BASE + "/" + reviewId + "/verdict"), role)
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_VERDICT))
                .andExpect(status().isForbidden());
        verifyNoInteractions(reviewService);
    }

    @Test
    void routeNonPrevue_refusee() throws Exception {
        mvc.perform(asAnalyst(get("/api/v1/risk/autre-chose")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
    // ------------------------------------------------------- R-01 : la file

    @Test
    void liste_valeursParDefaut_pending_20_plusAnciensDAbord() throws Exception {
        when(reviewService.list(any(), any())).thenReturn(
                new PageImpl<>(List.of(pending()), PageRequest.of(0, 20), 1));

        mvc.perform(asAnalyst(get(BASE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(reviewId.toString()))
                .andExpect(jsonPath("$.content[0].status").value("PENDING"))
                .andExpect(jsonPath("$.content[0].assessment.reason").value("GRAY_ZONE"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1));

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(reviewService).list(eq(ReviewStatus.PENDING), captor.capture());
        Pageable p = captor.getValue();
        assertThat(p.getPageNumber()).isZero();
        assertThat(p.getPageSize()).isEqualTo(20);
        assertThat(p.getSort().getOrderFor("createdAt").getDirection())
                .isEqualTo(Sort.Direction.ASC);
    }

    @Test
    void liste_parametresPersonnalises_transmisAuService() throws Exception {
        when(reviewService.list(any(), any())).thenReturn(
                new PageImpl<>(List.of(), PageRequest.of(2, 50), 0));

        mvc.perform(asAnalyst(get(BASE).param("status", "DONE").param("page", "2")
                        .param("size", "50").param("sort", "reviewedAt,desc")))
                .andExpect(status().isOk());

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(reviewService).list(eq(ReviewStatus.DONE), captor.capture());
        assertThat(captor.getValue().getPageNumber()).isEqualTo(2);
        assertThat(captor.getValue().getPageSize()).isEqualTo(50);
        assertThat(captor.getValue().getSort().getOrderFor("reviewedAt").getDirection())
                .isEqualTo(Sort.Direction.DESC);
    }

    @ParameterizedTest
    @ValueSource(strings = {"assessment.fraudProbability,desc", "analystId,asc", "createdAt,sideways"})
    void liste_triNonAutorise_400(String sort) throws Exception {
        mvc.perform(asAnalyst(get(BASE).param("sort", sort)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(reviewService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"101", "0", "-1"})
    void liste_tailleHorsLimites_400(String size) throws Exception {
        mvc.perform(asAnalyst(get(BASE).param("size", size)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(reviewService);
    }

    @Test
    void liste_pageNegative_400() throws Exception {
        mvc.perform(asAnalyst(get(BASE).param("page", "-1")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(reviewService);
    }

    @Test
    void liste_statutInconnu_400() throws Exception {
        mvc.perform(asAnalyst(get(BASE).param("status", "OPEN")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(reviewService);
    }

    // ------------------------------------------------------- R-02 : détail

    @Test
    void detail_200() throws Exception {
        when(reviewService.get(reviewId)).thenReturn(pending());

        mvc.perform(asAnalyst(get(BASE + "/" + reviewId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(reviewId.toString()))
                .andExpect(jsonPath("$.transactionId").value(transactionId.toString()))
                .andExpect(jsonPath("$.assessment.modelVersion").value("v3"))
                .andExpect(jsonPath("$.verdict").doesNotExist());
    }

    @Test
    void detail_inconnu_404() throws Exception {
        when(reviewService.get(reviewId)).thenThrow(
                new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Revue introuvable"));

        mvc.perform(asAnalyst(get(BASE + "/" + reviewId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.path").value(BASE + "/" + reviewId));
    }

    @Test
    void detail_identifiantMalForme_400() throws Exception {
        mvc.perform(asAnalyst(get(BASE + "/pas-un-uuid")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(reviewService);
    }

    // ------------------------------------------------------ R-03 : verdict

    @Test
    void verdict_200_etAnalysteIssuDuJeton_pasDuCorps() throws Exception {
        when(reviewService.verdict(eq(reviewId), eq(analystId), any(), any()))
                .thenReturn(done(RiskDecision.BLOCK));

        mvc.perform(asAnalyst(post(BASE + "/" + reviewId + "/verdict"))
                        .header("X-Correlation-Id", "corr-7")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_VERDICT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.verdict").value("BLOCK"))
                .andExpect(jsonPath("$.analystId").value(analystId.toString()));

        verify(reviewService).verdict(eq(reviewId), eq(analystId),
                argThat((VerdictRequest v) -> v.verdict() == RiskDecision.BLOCK
                        && v.comment().startsWith("Montant")),
                eq("corr-7"));
    }

    @Test
    void verdict_dejaRendu_409() throws Exception {
        when(reviewService.verdict(any(), any(), any(), any())).thenThrow(
                new ApiException(HttpStatus.CONFLICT, "REVIEW_ALREADY_DONE", "Verdict déjà rendu"));

        mvc.perform(asAnalyst(post(BASE + "/" + reviewId + "/verdict"))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_VERDICT))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("REVIEW_ALREADY_DONE"));
    }

    @Test
    void verdict_commentaireTropCourtEtVerdictAbsent_400_avecLesDeuxErreurs() throws Exception {
        mvc.perform(asAnalyst(post(BASE + "/" + reviewId + "/verdict"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"comment\":\"ok\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.length()").value(2))
                .andExpect(jsonPath("$.details[?(@.field=='verdict')]").exists())
                .andExpect(jsonPath("$.details[?(@.field=='comment')]").exists());
        verifyNoInteractions(reviewService);
    }

    @Test
    void verdict_valeurInconnue_400() throws Exception {
        mvc.perform(asAnalyst(post(BASE + "/" + reviewId + "/verdict"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"verdict\":\"MAYBE\",\"comment\":\"Commentaire valide\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(reviewService);
    }

    @Test
    void verdict_sansCorps_400() throws Exception {
        mvc.perform(asAnalyst(post(BASE + "/" + reviewId + "/verdict"))
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(reviewService);
    }

    // ------------------------------------------------- erreurs inattendues

    @Test
    void erreurInattendue_500_sansDetailTechnique() throws Exception {
        when(reviewService.get(reviewId)).thenThrow(new RuntimeException("secret SQL detail"));

        mvc.perform(asAnalyst(get(BASE + "/" + reviewId)))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(content().string(not(containsString("secret"))))
                .andExpect(content().string(not(containsString("RuntimeException"))));
    }

    @Test
    void erreur_contientLeCorrelationIdDeLaRequete() throws Exception {
        when(reviewService.get(reviewId)).thenThrow(
                new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Revue introuvable"));

        mvc.perform(asAnalyst(get(BASE + "/" + reviewId)).header("X-Correlation-Id", "corr-err"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.correlationId").value("corr-err"));
    }
}