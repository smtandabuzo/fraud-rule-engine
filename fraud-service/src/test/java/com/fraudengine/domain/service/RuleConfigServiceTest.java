package com.fraudengine.domain.service;

import com.fraudengine.api.dto.response.RuleConfigResponse;
import com.fraudengine.persistence.entity.RuleConfigEntity;
import com.fraudengine.persistence.repository.RuleConfigRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RuleConfigServiceTest {

    @Mock RuleConfigRepository ruleConfigRepository;
    @Mock RuleConfigCache ruleConfigCache;

    @InjectMocks RuleConfigService service;

    private RuleConfigResponse response(String name, int weight, boolean enabled, Map<String, String> params) {
        return new RuleConfigResponse(name, weight, enabled, params, Instant.now());
    }

    private RuleConfigEntity entity(String name, int weight, boolean enabled, Map<String, String> params) {
        RuleConfigEntity e = new RuleConfigEntity(name, weight, enabled, params);
        ReflectionTestUtils.setField(e, "updatedAt", Instant.now());
        return e;
    }

    @Test
    void assessmentScopeReusesValidatedSnapshotAndRestoresFreshCacheAfterClose() {
        var initial = Map.of("AMOUNT_THRESHOLD",
                response("AMOUNT_THRESHOLD", 30, true, Map.of("threshold", "300")));
        var updated = Map.of("AMOUNT_THRESHOLD",
                response("AMOUNT_THRESHOLD", 70, true, Map.of("threshold", "700")));
        when(ruleConfigCache.loadAll()).thenReturn(initial, updated);
        assertThat(service.loadAll()).isEqualTo(initial);
        try (var ignored = service.useAssessmentSnapshot(initial)) {
            assertThat(service.loadAll()).isEqualTo(initial);
            assertThat(service.getWeight("AMOUNT_THRESHOLD")).isEqualTo(30);
            assertThat(service.getParameter("AMOUNT_THRESHOLD", "threshold")).contains("300");
            assertThat(service.isEnabled("AMOUNT_THRESHOLD")).isTrue();
        }
        assertThat(service.loadAll()).isEqualTo(updated);
        verify(ruleConfigCache, times(2)).loadAll();
    }

    @Test
    void assessmentScopeRejectsNestedScopesAndNeverLeaksAcrossRequests() {
        var policy = Map.of("AMOUNT_THRESHOLD",
                response("AMOUNT_THRESHOLD", 30, true, Map.of()));
        try (var ignored = service.useAssessmentSnapshot(policy)) {
            org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                    () -> service.useAssessmentSnapshot(policy));
            assertThat(service.getWeight("AMOUNT_THRESHOLD")).isEqualTo(30);
        }
        when(ruleConfigCache.loadAll()).thenReturn(Map.of());
        assertThat(service.getWeight("AMOUNT_THRESHOLD")).isZero();
        verify(ruleConfigCache).loadAll();
    }

    @Test
    void loadAll_delegatesToCache() {
        Map<String, RuleConfigResponse> expected = Map.of(
                "AMOUNT_THRESHOLD", response("AMOUNT_THRESHOLD", 50, true, Map.of("threshold", "50000")),
                "VELOCITY_CHECK",   response("VELOCITY_CHECK",   40, true, Map.of())
        );
        when(ruleConfigCache.loadAll()).thenReturn(expected);

        Map<String, RuleConfigResponse> all = service.loadAll();

        assertThat(all).hasSize(2);
        assertThat(all.get("AMOUNT_THRESHOLD").weight()).isEqualTo(50);
        assertThat(all.get("AMOUNT_THRESHOLD").parameters()).containsEntry("threshold", "50000");
        assertThat(all.get("VELOCITY_CHECK").enabled()).isTrue();
    }

    @Test
    void getWeight_returnsConfiguredWeight() {
        when(ruleConfigCache.loadAll()).thenReturn(Map.of(
                "AMOUNT_THRESHOLD", response("AMOUNT_THRESHOLD", 75, true, Map.of())
        ));

        assertThat(service.getWeight("AMOUNT_THRESHOLD")).isEqualTo(75);
    }

    @Test
    void getWeight_unknownRule_returnsZero() {
        when(ruleConfigCache.loadAll()).thenReturn(Map.of());

        assertThat(service.getWeight("UNKNOWN_RULE")).isZero();
    }

    @Test
    void isEnabled_enabledRule_returnsTrue() {
        when(ruleConfigCache.loadAll()).thenReturn(Map.of(
                "VELOCITY_CHECK", response("VELOCITY_CHECK", 40, true, Map.of())
        ));

        assertThat(service.isEnabled("VELOCITY_CHECK")).isTrue();
    }

    @Test
    void isEnabled_disabledRule_returnsFalse() {
        when(ruleConfigCache.loadAll()).thenReturn(Map.of(
                "VELOCITY_CHECK", response("VELOCITY_CHECK", 40, false, Map.of())
        ));

        assertThat(service.isEnabled("VELOCITY_CHECK")).isFalse();
    }

    @Test
    void isEnabled_unknownRule_defaultsToTrue() {
        when(ruleConfigCache.loadAll()).thenReturn(Map.of());

        assertThat(service.isEnabled("NONEXISTENT")).isTrue();
    }

    @Test
    void getParameter_existingKey_returnsValue() {
        when(ruleConfigCache.loadAll()).thenReturn(Map.of(
                "AMOUNT_THRESHOLD", response("AMOUNT_THRESHOLD", 50, true, Map.of("threshold", "30000"))
        ));

        assertThat(service.getParameter("AMOUNT_THRESHOLD", "threshold")).contains("30000");
    }

    @Test
    void getParameter_missingKey_returnsEmpty() {
        when(ruleConfigCache.loadAll()).thenReturn(Map.of(
                "AMOUNT_THRESHOLD", response("AMOUNT_THRESHOLD", 50, true, Map.of())
        ));

        assertThat(service.getParameter("AMOUNT_THRESHOLD", "threshold")).isEmpty();
    }

    @Test
    void update_existingConfig_updatesAndEvictsCache() {
        RuleConfigEntity existing = entity("AMOUNT_THRESHOLD", 50, true, Map.of("threshold", "50000"));
        when(ruleConfigRepository.findById("AMOUNT_THRESHOLD")).thenReturn(Optional.of(existing));
        when(ruleConfigRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        RuleConfigResponse result = service.update("AMOUNT_THRESHOLD", 60, true, Map.of("threshold", "40000"));

        assertThat(result.weight()).isEqualTo(60);
        assertThat(result.enabled()).isTrue();
        assertThat(result.parameters()).containsEntry("threshold", "40000");
        verify(ruleConfigRepository).save(existing);
    }

    @Test
    void update_existingConfig_clearsOldParametersBeforeSettingNew() {
        RuleConfigEntity existing = entity("AMOUNT_THRESHOLD", 50, true, Map.of("old_param", "old_val"));
        when(ruleConfigRepository.findById("AMOUNT_THRESHOLD")).thenReturn(Optional.of(existing));
        when(ruleConfigRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        RuleConfigResponse result = service.update("AMOUNT_THRESHOLD", 60, true, Map.of("new_param", "new_val"));

        assertThat(result.parameters()).containsKey("new_param");
        assertThat(result.parameters()).doesNotContainKey("old_param");
    }

    @Test
    void update_newConfig_createsEntry() {
        when(ruleConfigRepository.findById("NEW_RULE")).thenReturn(Optional.empty());
        when(ruleConfigRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        RuleConfigResponse result = service.update("NEW_RULE", 30, true, Map.of());

        assertThat(result.ruleName()).isEqualTo("NEW_RULE");
        assertThat(result.weight()).isEqualTo(30);
    }
}
