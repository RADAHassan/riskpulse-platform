package com.fintech.risk.controller;

import com.fintech.risk.dto.AssessmentRequest;
import com.fintech.risk.dto.AssessmentResponse;
import com.fintech.risk.service.RiskService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/internal/risk")
@RequiredArgsConstructor
public class InternalRiskController {

    private final RiskService riskService;

    /** I-03 : évaluer une transaction. */
    @PostMapping("/assessments")
    public AssessmentResponse assess(@Valid @RequestBody AssessmentRequest request) {
        return riskService.assess(request, MDC.get("correlationId"));
    }
}