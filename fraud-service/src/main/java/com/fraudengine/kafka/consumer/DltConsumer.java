package com.fraudengine.kafka.consumer;

import com.fraudengine.common.kafka.Topics;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.Headers;
import org.slf4j.MDC;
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
        String originalTopic = headerString(record.headers(), KafkaHeaders.DLT_ORIGINAL_TOPIC);
        String exceptionFqcn = headerString(record.headers(), KafkaHeaders.DLT_EXCEPTION_FQCN);
        String exceptionMessage = headerString(record.headers(), KafkaHeaders.DLT_EXCEPTION_MESSAGE);

        MDC.put("dltOriginalTopic", originalTopic != null ? originalTopic : "unknown");
        try {
            log.error("Dead-lettered message key={} originalTopic={} exception={} message={}",
                    record.key(), originalTopic, exceptionFqcn, exceptionMessage);
        } finally {
            MDC.remove("dltOriginalTopic");
        }
    }

    static String headerString(Headers headers, String name) {
        Header h = headers.lastHeader(name);
        return h != null ? new String(h.value(), StandardCharsets.UTF_8) : null;
    }
}
