package com.fraudengine.domain.service;

import com.fraudengine.api.dto.response.ApiKeyMetadataResponse;
import com.fraudengine.api.dto.response.ApiKeyRotationResponse;
import com.fraudengine.exception.EvaluationNotFoundException;
import com.fraudengine.persistence.entity.ApiKeyEntity;
import com.fraudengine.persistence.repository.ApiKeyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ApiKeyAdminServiceTest {

    @Mock ApiKeyRepository apiKeyRepository;
    @Mock PasswordEncoder passwordEncoder;

    @InjectMocks ApiKeyAdminService service;

    private ApiKeyEntity existingKey;

    @BeforeEach
    void setUp() {
        existingKey = new ApiKeyEntity();
        existingKey.setClientName("fraud-operations");
        existingKey.setKeyHash("$2a$10$oldHash");
        existingKey.setRole("FRAUD_ANALYST");
        existingKey.setActive(true);
        lenient().when(passwordEncoder.encode(anyString())).thenReturn("$2a$10$mockedHash");
    }

    // ── rotate ────────────────────────────────────────────────────────────────

    @Test
    void rotate_existingClient_replacesHashAndReturnsNewKey() {
        when(apiKeyRepository.findByClientName("fraud-operations")).thenReturn(Optional.of(existingKey));
        when(apiKeyRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ApiKeyRotationResponse response = service.rotate("fraud-operations");

        assertThat(response.clientName()).isEqualTo("fraud-operations");
        assertThat(response.newKey()).isNotBlank().hasSizeGreaterThan(20);
        assertThat(response.rotatedAt()).isNotNull();

        ArgumentCaptor<ApiKeyEntity> captor = ArgumentCaptor.forClass(ApiKeyEntity.class);
        verify(apiKeyRepository).save(captor.capture());
        assertThat(captor.getValue().getKeyHash()).doesNotContain("oldHash");
    }

    @Test
    void rotate_unknownClient_throwsNotFoundException() {
        when(apiKeyRepository.findByClientName("unknown")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.rotate("unknown"))
                .isInstanceOf(EvaluationNotFoundException.class)
                .hasMessageContaining("unknown");
    }

    @Test
    void rotate_newKeyIsUnique_twoRotationsProduceDifferentKeys() {
        when(apiKeyRepository.findByClientName("fraud-operations"))
                .thenReturn(Optional.of(existingKey));
        when(apiKeyRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        String key1 = service.rotate("fraud-operations").newKey();
        String key2 = service.rotate("fraud-operations").newKey();

        assertThat(key1).isNotEqualTo(key2);
    }

    // ── provision ─────────────────────────────────────────────────────────────

    @Test
    void provision_newClient_savesEntityAndReturnsKey() {
        when(apiKeyRepository.findByClientName("new-client")).thenReturn(Optional.empty());
        when(apiKeyRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ApiKeyRotationResponse response = service.provision("new-client", "AUDITOR", null);

        assertThat(response.clientName()).isEqualTo("new-client");
        assertThat(response.newKey()).isNotBlank();

        ArgumentCaptor<ApiKeyEntity> captor = ArgumentCaptor.forClass(ApiKeyEntity.class);
        verify(apiKeyRepository).save(captor.capture());
        assertThat(captor.getValue().getRole()).isEqualTo("AUDITOR");
        assertThat(captor.getValue().isActive()).isTrue();
        assertThat(captor.getValue().getClientName()).isEqualTo("new-client");
        assertThat(captor.getValue().getKeyHash()).isNotBlank();
    }

    @Test
    void provision_existingClient_throwsIllegalArgument() {
        when(apiKeyRepository.findByClientName("fraud-operations")).thenReturn(Optional.of(existingKey));

        assertThatThrownBy(() -> service.provision("fraud-operations", "ADMIN", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already exists");
    }

    @Test
    void provision_withCustomerScope_persistsScope() {
        when(apiKeyRepository.findByClientName("scoped-client")).thenReturn(Optional.empty());
        when(apiKeyRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.provision("scoped-client", "FRAUD_ANALYST", Set.of("CUST001", "CUST002"));

        ArgumentCaptor<ApiKeyEntity> captor = ArgumentCaptor.forClass(ApiKeyEntity.class);
        verify(apiKeyRepository).save(captor.capture());
        assertThat(captor.getValue().getAllowedCustomerIds()).containsExactlyInAnyOrder("CUST001", "CUST002");
    }

    // ── setActive ─────────────────────────────────────────────────────────────

    @Test
    void setActive_false_deactivatesKey() {
        existingKey.setActive(true);
        when(apiKeyRepository.findByClientName("fraud-operations")).thenReturn(Optional.of(existingKey));
        when(apiKeyRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ApiKeyMetadataResponse response = service.setActive("fraud-operations", false);

        assertThat(response.active()).isFalse();
    }

    @Test
    void setActive_unknownClient_throwsNotFoundException() {
        when(apiKeyRepository.findByClientName("unknown")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.setActive("unknown", false))
                .isInstanceOf(EvaluationNotFoundException.class);
    }

    // ── listAll ───────────────────────────────────────────────────────────────

    @Test
    void listAll_returnsMetadataForAllKeys() {
        ApiKeyEntity key2 = new ApiKeyEntity();
        key2.setClientName("compliance-audit");
        key2.setRole("AUDITOR");
        key2.setActive(true);

        when(apiKeyRepository.findAll()).thenReturn(List.of(existingKey, key2));

        List<ApiKeyMetadataResponse> result = service.listAll();

        assertThat(result).hasSize(2);
        assertThat(result).extracting(ApiKeyMetadataResponse::clientName)
                .containsExactlyInAnyOrder("fraud-operations", "compliance-audit");
        assertThat(result).allSatisfy(r -> assertThat(r.id()).isNull()); // no UUID set in test
    }
}
