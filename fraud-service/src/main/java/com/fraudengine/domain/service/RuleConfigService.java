package com.fraudengine.domain.service;

import com.fraudengine.api.dto.response.RuleConfigResponse;
import com.fraudengine.persistence.entity.RuleConfigEntity;
import com.fraudengine.persistence.repository.RuleConfigRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class RuleConfigService {

    private final RuleConfigRepository ruleConfigRepository;

    // Self-injection routes getWeight/isEnabled/getParameter through the Spring proxy
    // so that @Cacheable on loadAll() is honoured on internal calls.
    @Lazy
    @Autowired
    private RuleConfigService self;

    public RuleConfigService(RuleConfigRepository ruleConfigRepository) {
        this.ruleConfigRepository = ruleConfigRepository;
    }

    @Cacheable(value = "rule-configs", key = "'all'")
    public Map<String, RuleConfigResponse> loadAll() {
        return ruleConfigRepository.findAll().stream()
                .collect(Collectors.toMap(
                        RuleConfigEntity::getRuleName,
                        c -> new RuleConfigResponse(
                                c.getRuleName(), c.getWeight(), c.isEnabled(),
                                Map.copyOf(c.getParameters()), c.getUpdatedAt())));
    }

    public int getWeight(String ruleName) {
        RuleConfigResponse c = self.loadAll().get(ruleName);
        return c != null ? c.weight() : 0;
    }

    public boolean isEnabled(String ruleName) {
        RuleConfigResponse c = self.loadAll().get(ruleName);
        return c == null || c.enabled();
    }

    public Optional<String> getParameter(String ruleName, String key) {
        RuleConfigResponse c = self.loadAll().get(ruleName);
        if (c == null) return Optional.empty();
        return Optional.ofNullable(c.parameters().get(key));
    }

    public Optional<RuleConfigResponse> findByRuleName(String ruleName) {
        return Optional.ofNullable(self.loadAll().get(ruleName));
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
