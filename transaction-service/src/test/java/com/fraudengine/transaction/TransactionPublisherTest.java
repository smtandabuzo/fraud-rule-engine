package com.fraudengine.transaction;

import com.fraudengine.common.event.TransactionReceived;
import com.fraudengine.common.kafka.Topics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionPublisherTest {

    @Mock
    KafkaTemplate<String, TransactionReceived> kafkaTemplate;

    @Mock
    TransactionPublisherProperties props;

    @InjectMocks
    TransactionPublisher publisher;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        lenient().when(kafkaTemplate.send(anyString(), anyString(), any()))
                .thenReturn(CompletableFuture.completedFuture(null));
        lenient().when(props.accounts()).thenReturn(List.of("ACC001", "ACC002", "ACC003", "ACC004", "ACC005"));
        lenient().when(props.customers()).thenReturn(List.of("CUST001", "CUST002", "CUST003", "CUST004", "CUST005"));
        lenient().when(props.merchants()).thenReturn(List.of("MERCH001", "MERCH002", "MERCH003", "MERCH004"));
        lenient().when(props.normalMcc()).thenReturn(List.of("5411", "5812", "5912", "7011", "5944"));
        lenient().when(props.highRiskMcc()).thenReturn(List.of("7995", "6211", "4829"));
        lenient().when(props.normalCountries()).thenReturn(List.of("ZA", "ZA", "ZA", "GB", "US"));
        lenient().when(props.blockedCountries()).thenReturn(List.of("NG", "KP", "IR"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void publishTransaction_sendsToTransactionReceivedTopic() {
        publisher.publishTransaction();

        var topicCaptor = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate).send(topicCaptor.capture(), anyString(), any());
        assertThat(topicCaptor.getValue()).isEqualTo(Topics.TRANSACTION_RECEIVED);
    }

    @Test
    @SuppressWarnings("unchecked")
    void publishTransaction_partitionKeyMatchesTransactionId() {
        var keyCaptor = ArgumentCaptor.forClass(String.class);
        var eventCaptor = ArgumentCaptor.forClass(TransactionReceived.class);

        publisher.publishTransaction();

        verify(kafkaTemplate).send(anyString(), keyCaptor.capture(), eventCaptor.capture());
        assertThat(keyCaptor.getValue()).isEqualTo(eventCaptor.getValue().getTransactionId());
    }

    @Test
    @SuppressWarnings("unchecked")
    void publishTransaction_allRequiredFieldsPopulated() {
        var captor = ArgumentCaptor.forClass(TransactionReceived.class);
        publisher.publishTransaction();
        verify(kafkaTemplate).send(anyString(), anyString(), captor.capture());

        TransactionReceived event = captor.getValue();
        assertThat(event.getTransactionId()).isNotNull();
        assertThat(event.getExternalRef()).isNotNull();
        assertThat(event.getCustomerId()).isNotNull();
        assertThat(event.getAccountId()).isNotNull();
        assertThat(event.getMerchantId()).isNotNull();
        assertThat(event.getMerchantCategory()).isNotNull();
        assertThat(event.getAmount()).isNotNull();
        assertThat(event.getCurrency()).isEqualTo("ZAR");
        assertThat(event.getCountryCode()).isNotNull();
        assertThat(event.getOccurredAt()).isNotNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void publishTransaction_standardProfile_usesNormalMccAndZaCountry() throws Exception {
        injectProfile(0);
        var captor = ArgumentCaptor.forClass(TransactionReceived.class);

        publisher.publishTransaction();

        verify(kafkaTemplate).send(anyString(), anyString(), captor.capture());
        TransactionReceived event = captor.getValue();
        assertThat(event.getMerchantCategory()).isIn("5411", "5812", "5912", "7011", "5944");
        assertThat(event.getCountryCode()).isEqualTo("ZA");
        assertThat(Integer.parseInt(event.getAmount())).isBetween(50, 4999);
    }

    @Test
    @SuppressWarnings("unchecked")
    void publishTransaction_suspiciousProfile_usesHighRiskMcc() throws Exception {
        injectProfile(7);
        var captor = ArgumentCaptor.forClass(TransactionReceived.class);

        publisher.publishTransaction();

        verify(kafkaTemplate).send(anyString(), anyString(), captor.capture());
        TransactionReceived event = captor.getValue();
        assertThat(event.getMerchantCategory()).isIn("7995", "6211", "4829");
        assertThat(Integer.parseInt(event.getAmount())).isGreaterThanOrEqualTo(15000);
    }

    @Test
    @SuppressWarnings("unchecked")
    void publishTransaction_highRiskProfile_usesBlockedCountry() throws Exception {
        injectProfile(9);
        var captor = ArgumentCaptor.forClass(TransactionReceived.class);

        publisher.publishTransaction();

        verify(kafkaTemplate).send(anyString(), anyString(), captor.capture());
        TransactionReceived event = captor.getValue();
        assertThat(event.getCountryCode()).isIn("NG", "KP", "IR");
        assertThat(Integer.parseInt(event.getAmount())).isGreaterThanOrEqualTo(75000);
    }

    private void injectProfile(int profileValue) throws Exception {
        Random mockRandom = mock(Random.class);
        lenient().when(mockRandom.nextInt(anyInt())).thenReturn(0);
        when(mockRandom.nextInt(10)).thenReturn(profileValue);
        Field randomField = TransactionPublisher.class.getDeclaredField("random");
        randomField.setAccessible(true);
        randomField.set(publisher, mockRandom);
    }
}
