package com.fintech.risk.config;

import com.fintech.risk.domain.ReviewStatus;
import com.fintech.risk.repository.HumanReviewRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MetricsConfig {

    /** Exposée en fintech_risk_reviews_pending (contrat section 11). */
    @Bean
    MeterBinder pendingReviewsGauge(HumanReviewRepository reviews) {
        return registry -> Gauge
                .builder("fintech.risk.reviews.pending", reviews,
                        r -> r.countByStatus(ReviewStatus.PENDING))
                .description("Revues humaines en attente")
                .register(registry);
    }
}