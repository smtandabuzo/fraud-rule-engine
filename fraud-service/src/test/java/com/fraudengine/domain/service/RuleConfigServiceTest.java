package com.fraudengine.domain.service;

import com.fraudengine.api.dto.response.RuleConfigResponse;
import com.fraudengine.persistence.entity.RuleConfigEntity;
import com.fraudengine.persistence.repository.RuleConfigRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RuleConfigServiceTest {

    @Mock RuleConfigRepository ruleConfigRepository;

    @InjectMocks RuleConfigService service;

    @BeforeEach
    void setUp() {
        // Route self-invocation through the service itself (no Spring proxy in unit test)
        ReflectionTestUtils.setField(service, "self", service);
    }

    private RuleConfigEntity entity(String name, int weight, boolean enabled, Map<String, String> params) {
        RuleConfigEntity e = new RuleConfigEntity(name, weight, enabled, params);
        ReflectionTestUtils.setField(e, "updatedAt", Instant.now());
        return e;
    }

    @Test
    void loadAll_returnsAllConfigsAsResponseMap() {
        when(ruleConfigRepository.findAll()).thenReturn(List.of(
                entity("AMOUNT_THRESHOLD", 50, true, Map.of("threshold", "50000")),
                entity("VELOCITY_CHECK",   40, true, Map.of())
        ));

        Map<String, RuleConfigResponse> all = service.loadAll();

        assertThat(all).hasSize(2);
        assertThat(all.get("AMOUNT_THRESHOLD").weight()).isEqualTo(50);
        assertThat(all.get("AMOUNT_THRESHOLD").parameters()).containsEntry("threshold", "50000");
        assertThat(all.get("VELOCITY_CHECK").enabled()).isTrue();
    }

    @Test
    void getWeight_returnsConfiguredWeight() {
        when(ruleConfigRepository.findAll()).thenReturn(List.of(
                entity("AMOUNT_THRESHOLD", 75, true, Map.of())
        ));

        assertThat(service.getWeight("AMOUNT_THRESHOLD")).isEqualTo(75);
    }

    @Test
    void getWeight_unknownRule_returnsZero() {
        when(ruleConfigRepository.findAll()).thenReturn(List.of());

        assertThat(service.getWeight("UNKNOWN_RULE")).isZero();
    }

    @Test
    void isEnabled_enabledRule_returnsTrue() {
        when(ruleConfigRepository.findAll()).thenReturn(List.of(
                entity("VELOCITY_CHECK", 40, true, Map.of())
        ));

        assertThat(service.isEnabled("VELOCITY_CHECK")).isTrue();
    }

    @Test
    void isEnabled_disabledRule_returnsFalse() {
        when(ruleConfigRepository.findAll()).thenReturn(List.of(
                entity("VELOCITY_CHECK", 40, false, Map.of())
        ));

        assertThat(service.isEnabled("VELOCITY_CHECK")).isFalse();
    }

    @Test
    void isEnabled_unknownRule_defaultsToTrue() {
        when(ruleConfigRepository.findAll()).thenReturn(List.of());

        assertThat(service.isEnabled("NONEXISTENT")).isTrue();
    }

    @Test
    void getParameter_existingKey_returnsValue() {
        when(ruleConfigRepository.findAll()).thenReturn(List.of(
                entity("AMOUNT_THRESHOLD", 50, true, Map.of("threshold", "30000"))
        ));

        assertThat(service.getParameter("AMOUNT_THRESHOLD", "threshold"))
                .contains("30000");
    }

    @Test
    void getParameter_missingKey_returnsEmpty() {
        when(ruleConfigRepository.findAll()).thenReturn(List.of(
                entity("AMOUNT_THRESHOLD", 50, true, Map.of())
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
        assertThat(result.parameters()).containsEntry("threshold", "40000");
        verify(ruleConfigRepository).save(existing);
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
