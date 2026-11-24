package com.fraudengine.kafka.consumer;

import com.fraudengine.common.kafka.Topics;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.Headers;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

@Slf4j
@Component
public class DltConsumer {

    @KafkaListener(
            topics = Topics.TRANSACTION_RECEIVED_DLT,
            groupId = "${spring.kafka.consumer.group-id}-dlt",
            containerFactory = "dltListenerContainerFactory"
    )
    public void onDeadLetter(ConsumerRecord<String, byte[]> record) {
        // DLT headers and keys can contain attacker-controlled IDs, secrets or raw
        // deserialization fragments. Log only broker numeric location and the
        // presence of diagnostic headers; preserve the DLT itself for controlled review.
        boolean originalTopicPresent = record.headers().lastHeader(KafkaHeaders.DLT_ORIGINAL_TOPIC) != null;
        boolean exceptionTypePresent = record.headers().lastHeader(KafkaHeaders.DLT_EXCEPTION_FQCN) != null;
        log.error("Dead-lettered record partition={} offset={} originalTopicHeaderPresent={} exceptionTypeHeaderPresent={}",
                record.partition(), record.offset(), originalTopicPresent, exceptionTypePresent);
    }

    static String headerString(Headers headers, String name) {
        Header h = headers.lastHeader(name);
        return h != null ? new String(h.value(), StandardCharsets.UTF_8) : null;
    }
}
