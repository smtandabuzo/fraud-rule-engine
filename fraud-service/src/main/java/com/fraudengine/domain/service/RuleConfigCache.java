package com.fraudengine.domain.service;

import com.fraudengine.api.dto.response.RuleConfigResponse;
import com.fraudengine.persistence.entity.RuleConfigEntity;
import com.fraudengine.persistence.repository.RuleConfigRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class RuleConfigCache {

    private final RuleConfigRepository ruleConfigRepository;

    @Cacheable(value = "rule-configs", key = "'all'")
    public Map<String, RuleConfigResponse> loadAll() {
        return ruleConfigRepository.findAll().stream()
                .collect(Collectors.toMap(
                        RuleConfigEntity::getRuleName,
                        c -> new RuleConfigResponse(
                                c.getRuleName(), c.getWeight(), c.isEnabled(),
                                Map.copyOf(c.getParameters()), c.getUpdatedAt())));
    }
}
