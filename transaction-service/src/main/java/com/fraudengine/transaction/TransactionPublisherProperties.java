package com.fraudengine.transaction;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "transaction-service.publisher")
public record TransactionPublisherProperties(
        List<String> accounts,
        List<String> customers,
        List<String> merchants,
        List<String> normalMcc,
        List<String> highRiskMcc,
        List<String> normalCountries,
        List<String> blockedCountries
) {}
