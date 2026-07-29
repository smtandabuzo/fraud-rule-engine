package com.fraudengine.persistence.specification;

import com.fraudengine.persistence.entity.FraudEvaluationEntity;
import org.springframework.data.jpa.domain.Specification;

import java.util.Set;

public class FraudEvaluationSpecifications {

    private FraudEvaluationSpecifications() {}

    public static Specification<FraudEvaluationEntity> hasDecision(String decision) {
        return (root, query, cb) -> cb.equal(root.get("decision"), decision);
    }

    public static Specification<FraudEvaluationEntity> hasCustomerId(String customerId) {
        return (root, query, cb) -> cb.equal(root.get("customerId"), customerId);
    }

    public static Specification<FraudEvaluationEntity> customerInScope(Set<String> allowedCustomerIds) {
        return (root, query, cb) -> root.get("customerId").in(allowedCustomerIds);
    }
}
