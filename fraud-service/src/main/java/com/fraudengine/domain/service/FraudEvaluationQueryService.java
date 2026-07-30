package com.fraudengine.domain.service;

import com.fraudengine.exception.CustomerScopeViolationException;
import com.fraudengine.exception.EvaluationNotFoundException;
import com.fraudengine.persistence.entity.FraudEvaluationEntity;
import com.fraudengine.persistence.repository.FraudEvaluationRepository;
import com.fraudengine.persistence.specification.FraudEvaluationSpecifications;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;
import java.util.UUID;

@Service
public class FraudEvaluationQueryService {

    private final FraudEvaluationRepository fraudEvaluationRepository;

    public FraudEvaluationQueryService(FraudEvaluationRepository fraudEvaluationRepository) {
        this.fraudEvaluationRepository = fraudEvaluationRepository;
    }

    @Transactional(readOnly = true)
    public FraudEvaluationEntity findById(UUID id, Set<String> allowedCustomerIds) {
        FraudEvaluationEntity entity = fraudEvaluationRepository.findById(id)
                .orElseThrow(() -> new EvaluationNotFoundException("Evaluation not found: " + id));
        if (isRestricted(allowedCustomerIds) && !allowedCustomerIds.contains(entity.getCustomerId())) {
            throw new CustomerScopeViolationException(entity.getCustomerId());
        }
        return entity;
    }

    @Transactional(readOnly = true)
    public Page<FraudEvaluationEntity> findAll(String decision, String customerId, Pageable pageable,
                                               Set<String> allowedCustomerIds) {
        boolean restricted = isRestricted(allowedCustomerIds);

        if (restricted && customerId != null && !allowedCustomerIds.contains(customerId)) {
            throw new CustomerScopeViolationException(customerId);
        }

        Specification<FraudEvaluationEntity> spec = Specification.where(null);
        if (restricted)         spec = spec.and(FraudEvaluationSpecifications.customerInScope(allowedCustomerIds));
        if (customerId != null) spec = spec.and(FraudEvaluationSpecifications.hasCustomerId(customerId));
        if (decision != null)   spec = spec.and(FraudEvaluationSpecifications.hasDecision(decision.toUpperCase()));

        return fraudEvaluationRepository.findAll(spec, pageable);
    }

    private boolean isRestricted(Set<String> allowedCustomerIds) {
        return allowedCustomerIds != null && !allowedCustomerIds.isEmpty();
    }
}
