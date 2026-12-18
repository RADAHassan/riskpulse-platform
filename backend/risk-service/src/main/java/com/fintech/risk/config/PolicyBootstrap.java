package com.fintech.risk.config;

import com.fintech.risk.domain.RiskPolicy;
import com.fintech.risk.repository.RiskPolicyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Component
@RequiredArgsConstructor
public class PolicyBootstrap implements ApplicationRunner {

    private final RiskPolicyRepository policies;

    @Value("${risk.threshold.approve}")     private BigDecimal approve;
    @Value("${risk.threshold.block}")       private BigDecimal block;
    @Value("${risk.threshold.uncertainty}") private BigDecimal uncertainty;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        boolean upToDate = policies.findByActiveTrue()
                .map(p -> p.getApproveThreshold().compareTo(approve) == 0
                        && p.getBlockThreshold().compareTo(block) == 0
                        && p.getUncertaintyThreshold().compareTo(uncertainty) == 0)
                .orElse(false);
        if (upToDate) return;

        policies.deactivateAll();
        RiskPolicy created = RiskPolicy.create(approve, block, uncertainty);
        created.activate();
        policies.save(created);
    }
}