package com.fraudengine.kafka.consumer;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.junit.jupiter.api.BeforeEach;
import org.slf4j.LoggerFactory;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.support.KafkaHeaders;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;

class DltConsumerTest {

    DltConsumer dltConsumer;

    @BeforeEach
    void setUp() {
        dltConsumer = new DltConsumer();
    }

    // Standard DLT delivery: processing failed after 3 retries.
    @Test
    void onDeadLetter_withAllDltHeaders_completesNormally() {
        ConsumerRecord<String, byte[]> record = buildRecord(
                "txn-fail-001",
                "{\"transactionId\":\"txn-fail-001\"}".getBytes(StandardCharsets.UTF_8),
                KafkaHeaders.DLT_ORIGINAL_TOPIC, "transaction.received",
                KafkaHeaders.DLT_EXCEPTION_FQCN, "java.lang.RuntimeException",
                KafkaHeaders.DLT_EXCEPTION_MESSAGE, "downstream service unavailable");

        assertThatNoException().isThrownBy(() -> dltConsumer.onDeadLetter(record));
    }

    // DeserializationException scenario: the original bytes were never valid JSON.
    // The consumer receives raw bytes — it must not attempt to re-parse them.
    @Test
    void onDeadLetter_deserializationFailurePayload_completesNormally() {
        ConsumerRecord<String, byte[]> record = buildRecord(
                "corrupt-key",
                new byte[]{0x00, 0x01, 0x02, (byte) 0xFF},
                KafkaHeaders.DLT_ORIGINAL_TOPIC, "transaction.received",
                KafkaHeaders.DLT_EXCEPTION_FQCN,
                "org.springframework.kafka.support.serializer.DeserializationException",
                KafkaHeaders.DLT_EXCEPTION_MESSAGE, "Cannot deserialize value of type TransactionReceived");

        assertThatNoException().isThrownBy(() -> dltConsumer.onDeadLetter(record));
    }

    // Headers are absent when the message was manually published to the DLT
    // or when the broker stripped them. The consumer must not throw a NullPointerException.
    @Test
    void onDeadLetter_missingHeaders_completesNormally() {
        ConsumerRecord<String, byte[]> record = new ConsumerRecord<>(
                "transaction.received.DLT", 0, 5L, "txn-no-headers", new byte[0]);

        assertThatNoException().isThrownBy(() -> dltConsumer.onDeadLetter(record));
    }

    @Test
    void dltLoggingNeverIncludesKeyPayloadOrUntrustedExceptionText() {
        Logger logger = (Logger) LoggerFactory.getLogger(DltConsumer.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            String secret = "synthetic-payment-secret-value";
            ConsumerRecord<String, byte[]> record = buildRecord(
                    "unsafe-key-" + secret,
                    secret.getBytes(StandardCharsets.UTF_8),
                    KafkaHeaders.DLT_ORIGINAL_TOPIC, "untrusted-topic-" + secret,
                    KafkaHeaders.DLT_EXCEPTION_FQCN, "unsafe-exception-" + secret,
                    KafkaHeaders.DLT_EXCEPTION_MESSAGE, "unsafe-message-" + secret);
            dltConsumer.onDeadLetter(record);

            assertThat(appender.list).hasSize(1);
            String message = appender.list.get(0).getFormattedMessage();
            assertThat(message).contains("partition=0", "offset=0",
                    "originalTopicHeaderPresent=true", "exceptionTypeHeaderPresent=true");
            assertThat(message).doesNotContain(secret, "unsafe-key", "unsafe-message", "unsafe-topic");
            assertThat(appender.list.get(0).getArgumentArray()).doesNotContain(secret);
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void headerString_presentHeader_returnsUtf8Value() {
        RecordHeaders headers = new RecordHeaders();
        headers.add(KafkaHeaders.DLT_ORIGINAL_TOPIC,
                "transaction.received".getBytes(StandardCharsets.UTF_8));

        String result = DltConsumer.headerString(headers, KafkaHeaders.DLT_ORIGINAL_TOPIC);

        assertThat(result).isEqualTo("transaction.received");
    }

    @Test
    void headerString_missingHeader_returnsNull() {
        RecordHeaders headers = new RecordHeaders();

        String result = DltConsumer.headerString(headers, KafkaHeaders.DLT_ORIGINAL_TOPIC);

        assertThat(result).isNull();
    }

    private static ConsumerRecord<String, byte[]> buildRecord(
            String key, byte[] value, String... headerPairs) {
        ConsumerRecord<String, byte[]> record = new ConsumerRecord<>(
                "transaction.received.DLT", 0, 0L, key, value);
        for (int i = 0; i < headerPairs.length; i += 2) {
            record.headers().add(headerPairs[i], headerPairs[i + 1].getBytes(StandardCharsets.UTF_8));
        }
        return record;
    }
}
