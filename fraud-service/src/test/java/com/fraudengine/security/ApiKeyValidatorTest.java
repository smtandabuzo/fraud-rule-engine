package com.fraudengine.security;

import com.fraudengine.persistence.entity.ApiKeyEntity;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import com.fraudengine.persistence.repository.ApiKeyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;

@ExtendWith(MockitoExtension.class)
class ApiKeyValidatorTest {

    private static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder();
    private static final String RAW_KEY = "test-raw-key-001";

    @Mock ApiKeyRepository apiKeyRepository;
    @Spy PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    @Spy MeterRegistry meterRegistry = new SimpleMeterRegistry();
    @InjectMocks ApiKeyValidator validator;

    private ApiKeyEntity activeKey;

    @BeforeEach
    void setUp() {
        activeKey = new ApiKeyEntity();
        activeKey.setClientName("fraud-operations");
        activeKey.setRole("FRAUD_ANALYST");
        activeKey.setActive(true);
        activeKey.setKeyHash(ENCODER.encode(RAW_KEY));
    }

    @Test
    void validationEmitsAggregateDatabaseAndHashTimingsWithoutSensitiveLabels() {
        when(apiKeyRepository.findByActiveTrue()).thenReturn(List.of(activeKey));
        assertThat(validator.validate(RAW_KEY)).isPresent();
        for (String name : List.of("fraud.auth.api_key.db.duration",
                "fraud.auth.api_key.verify.duration", "fraud.auth.api_key.total.duration")) {
            var timer = meterRegistry.get(name).timer();
            assertThat(timer.count()).isEqualTo(1);
            assertThat(timer.totalTime(java.util.concurrent.TimeUnit.NANOSECONDS)).isPositive();
            assertThat(timer.getId().getTags()).isEmpty();
        }
    }

    @Test
    void repeatedValidKeyAvoidsSecondBcryptButStillChecksActiveDatabaseRows() {
        when(apiKeyRepository.findByActiveTrue()).thenReturn(List.of(activeKey));
        assertThat(validator.validate(RAW_KEY)).isPresent();
        assertThat(validator.validate(RAW_KEY)).isPresent();
        verify(apiKeyRepository, times(2)).findByActiveTrue();
        verify(passwordEncoder, times(1)).matches(RAW_KEY, activeKey.getKeyHash());
    }

    @Test
    void deactivatedKeyCannotUsePreviouslyVerifiedFingerprint() {
        when(apiKeyRepository.findByActiveTrue())
                .thenReturn(List.of(activeKey), List.of());
        assertThat(validator.validate(RAW_KEY)).isPresent();
        assertThat(validator.validate(RAW_KEY)).isEmpty();
        verify(apiKeyRepository, times(2)).findByActiveTrue();
    }

    @Test
    void rotationInvalidatesOldKeyEvenWhenClientRemainsActive() {
        String originalHash = activeKey.getKeyHash();
        when(apiKeyRepository.findByActiveTrue()).thenReturn(List.of(activeKey));
        assertThat(validator.validate(RAW_KEY)).isPresent();
        activeKey.setKeyHash(ENCODER.encode("rotated-raw-key"));
        assertThat(validator.validate(RAW_KEY)).isEmpty();
        assertThat(validator.validate("rotated-raw-key")).isPresent();
        verify(passwordEncoder, times(1)).matches(RAW_KEY, originalHash);
        verify(apiKeyRepository, times(3)).findByActiveTrue();
    }

    @Test
    void changedRoleAndScopeAreReadAgainInsteadOfCachedWithCredential() {
        when(apiKeyRepository.findByActiveTrue()).thenReturn(List.of(activeKey));
        assertThat(validator.validate(RAW_KEY).orElseThrow().role()).isEqualTo("FRAUD_ANALYST");
        activeKey.setRole("AUDITOR");
        activeKey.getAllowedCustomerIds().add("SYNTH_CUSTOMER_42");
        var current = validator.validate(RAW_KEY).orElseThrow();
        assertThat(current.role()).isEqualTo("AUDITOR");
        assertThat(current.allowedCustomerIds()).containsExactly("SYNTH_CUSTOMER_42");
        verify(passwordEncoder, times(1)).matches(RAW_KEY, activeKey.getKeyHash());
    }

    @Test
    void unverifiedWrongKeyIsNeverAddedToFastPath() {
        when(apiKeyRepository.findByActiveTrue()).thenReturn(List.of(activeKey));
        assertThat(validator.validate("wrong-key")).isEmpty();
        assertThat(validator.validate("wrong-key")).isEmpty();
        verify(passwordEncoder, times(2)).matches("wrong-key", activeKey.getKeyHash());
    }

    @Test
    void validate_correctKey_returnsValidatedApiKey() {
        when(apiKeyRepository.findByActiveTrue()).thenReturn(List.of(activeKey));

        Optional<ValidatedApiKey> result = validator.validate(RAW_KEY);

        assertThat(result).isPresent();
        assertThat(result.get().clientName()).isEqualTo("fraud-operations");
        assertThat(result.get().role()).isEqualTo("FRAUD_ANALYST");
    }

    @Test
    void validate_correctKey_unrestrictedClient_allowedCustomerIdsIsNull() {
        when(apiKeyRepository.findByActiveTrue()).thenReturn(List.of(activeKey));

        Optional<ValidatedApiKey> result = validator.validate(RAW_KEY);

        assertThat(result).isPresent();
        assertThat(result.get().allowedCustomerIds()).isNull();
    }

    @Test
    void validate_correctKey_scopedClient_allowedCustomerIdsPopulated() {
        activeKey.getAllowedCustomerIds().add("CUST001");
        activeKey.getAllowedCustomerIds().add("CUST002");
        when(apiKeyRepository.findByActiveTrue()).thenReturn(List.of(activeKey));

        Optional<ValidatedApiKey> result = validator.validate(RAW_KEY);

        assertThat(result).isPresent();
        assertThat(result.get().allowedCustomerIds()).containsExactlyInAnyOrder("CUST001", "CUST002");
    }

    @Test
    void validate_wrongKey_returnsEmpty() {
        when(apiKeyRepository.findByActiveTrue()).thenReturn(List.of(activeKey));

        Optional<ValidatedApiKey> result = validator.validate("wrong-key");

        assertThat(result).isEmpty();
    }

    @Test
    void validate_nullKey_returnsEmpty() {
        Optional<ValidatedApiKey> result = validator.validate(null);
        assertThat(result).isEmpty();
    }

    @Test
    void validate_blankKey_returnsEmpty() {
        Optional<ValidatedApiKey> result = validator.validate("   ");
        assertThat(result).isEmpty();
    }

    @Test
    void validate_noActiveKeys_returnsEmpty() {
        when(apiKeyRepository.findByActiveTrue()).thenReturn(List.of());

        Optional<ValidatedApiKey> result = validator.validate(RAW_KEY);

        assertThat(result).isEmpty();
    }

    @Test
    void validate_multipleKeys_matchesCorrectOne() {
        ApiKeyEntity other = new ApiKeyEntity();
        other.setClientName("other-client");
        other.setRole("AUDITOR");
        other.setActive(true);
        other.setKeyHash(ENCODER.encode("other-raw-key"));

        when(apiKeyRepository.findByActiveTrue()).thenReturn(List.of(other, activeKey));

        Optional<ValidatedApiKey> result = validator.validate(RAW_KEY);

        assertThat(result).isPresent();
        assertThat(result.get().clientName()).isEqualTo("fraud-operations");
    }
}
