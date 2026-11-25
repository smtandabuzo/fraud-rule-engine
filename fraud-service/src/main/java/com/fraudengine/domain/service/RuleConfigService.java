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
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class RuleConfigService {

    private final RuleConfigRepository ruleConfigRepository;
    private final RuleConfigCache ruleConfigCache;

    // A synchronous ATM assessment can reuse one validated immutable policy.
    // The scope is always cleared at request completion; other requests and
    // maker-checker updates continue using the authoritative cache/DB.
    private final ThreadLocal<Map<String, RuleConfigResponse>> assessmentSnapshot = new ThreadLocal<>();

    public interface SnapshotScope extends AutoCloseable {
        @Override void close();
    }

    public SnapshotScope useAssessmentSnapshot(Map<String, RuleConfigResponse> snapshot) {
        Objects.requireNonNull(snapshot, "assessment policy snapshot");
        if (assessmentSnapshot.get() != null) {
            throw new IllegalStateException("Nested policy assessment snapshot");
        }
        assessmentSnapshot.set(Map.copyOf(snapshot));
        return assessmentSnapshot::remove;
    }

    public Map<String, RuleConfigResponse> loadAll() {
        var scoped = assessmentSnapshot.get();
        return scoped != null ? scoped : ruleConfigCache.loadAll();
    }

    public int getWeight(String ruleName) {
        RuleConfigResponse c = loadAll().get(ruleName);
        return c != null ? c.weight() : 0;
    }

    public boolean isEnabled(String ruleName) {
        RuleConfigResponse c = loadAll().get(ruleName);
        return c == null || c.enabled();
    }

    public Optional<String> getParameter(String ruleName, String key) {
        RuleConfigResponse c = loadAll().get(ruleName);
        if (c == null) return Optional.empty();
        return Optional.ofNullable(c.parameters().get(key));
    }

    public Optional<RuleConfigResponse> findByRuleName(String ruleName) {
        return Optional.ofNullable(loadAll().get(ruleName));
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
