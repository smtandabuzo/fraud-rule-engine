package com.fraudengine.domain.service;

import com.fraudengine.api.dto.response.RuleConfigResponse;
import com.fraudengine.persistence.entity.RuleConfigEntity;
import com.fraudengine.persistence.repository.RuleConfigRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class RuleConfigService {

    private final RuleConfigRepository ruleConfigRepository;
    private final RuleConfigCache ruleConfigCache;

    public Map<String, RuleConfigResponse> loadAll() {
        return ruleConfigCache.loadAll();
    }

    public int getWeight(String ruleName) {
        RuleConfigResponse c = ruleConfigCache.loadAll().get(ruleName);
        return c != null ? c.weight() : 0;
    }

    public boolean isEnabled(String ruleName) {
        RuleConfigResponse c = ruleConfigCache.loadAll().get(ruleName);
        return c == null || c.enabled();
    }

    public Optional<String> getParameter(String ruleName, String key) {
        RuleConfigResponse c = ruleConfigCache.loadAll().get(ruleName);
        if (c == null) return Optional.empty();
        return Optional.ofNullable(c.parameters().get(key));
    }

    public Optional<RuleConfigResponse> findByRuleName(String ruleName) {
        return Optional.ofNullable(ruleConfigCache.loadAll().get(ruleName));
    }

    /**
     * Authoritative DB read with row lock. Never use cached rule state when
     * capturing or comparing a proposal's ATM configuration baseline.
     * Caller must remain inside the same transaction until any update commits.
     */
    @Transactional
    public Optional<RuleConfigResponse> findByRuleNameForUpdate(String ruleName) {
        return ruleConfigRepository.findByRuleNameForUpdate(ruleName)
                .map(config -> new RuleConfigResponse(
                        config.getRuleName(), config.getWeight(), config.isEnabled(),
                        Map.copyOf(config.getParameters()), config.getUpdatedAt()));
    }

    @Transactional
    @CacheEvict(value = "rule-configs", allEntries = true)
    public RuleConfigResponse update(String ruleName, int weight, boolean enabled, Map<String, String> parameters) {
        RuleConfigEntity config = ruleConfigRepository.findById(ruleName)
                .orElse(new RuleConfigEntity(ruleName, weight, enabled, parameters));
        config.setWeight(weight);
        config.setEnabled(enabled);
        config.getParameters().clear();
        config.getParameters().putAll(parameters);
        RuleConfigEntity saved = ruleConfigRepository.save(config);
        return new RuleConfigResponse(
                saved.getRuleName(), saved.getWeight(), saved.isEnabled(),
                Map.copyOf(saved.getParameters()), saved.getUpdatedAt());
    }
}
