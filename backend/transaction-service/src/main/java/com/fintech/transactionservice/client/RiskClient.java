package com.fintech.transactionservice.client;

import com.fintech.transactionservice.dto.AssessmentRequest;
import com.fintech.transactionservice.dto.AssessmentResponse;

public interface RiskClient {

    /** @throws RiskUnavailableException si risk-service est injoignable, lent ou répond n'importe quoi */
    AssessmentResponse assess(AssessmentRequest request);
}