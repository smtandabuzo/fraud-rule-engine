package com.fraudengine.transaction.iso8583;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AtmAuthorizationHttpAdapterTest {
    private static final URI ENDPOINT = URI.create("https://synthetic.internal/api/v1/simulated-authorizations");
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final AtmFinancialAuthorizationBoundary.AuthorizationIntent INTENT =
            new AtmFinancialAuthorizationBoundary.AuthorizationIntent(
                    "010000", "000000001000", "123456", "ABC123456789", "ATM00001", "710");
    private static final AtmAuthorizationDecisionPort.TrustedSimulationContext CONTEXT =
            new AtmAuthorizationDecisionPort.TrustedSimulationContext(
                    "SYNTH-CUST", "SYNTH-ACCOUNT", "ZAR", "ZA",
                    Instant.parse("2025-11-14T20:30:45Z"), 100000);

    @SuppressWarnings("unchecked")
    private static HttpResponse<String> response(int status, String body) {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        return response;
    }

    @Test void tc07007PostsInternalAuthorizationContractWithoutReclassifyingFinancialMessage() throws Exception {
        HttpClient client = mock(HttpClient.class);
        AtomicReference<HttpRequest> captured = new AtomicReference<>();
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenAnswer(invocation -> {
                    captured.set(invocation.getArgument(0));
                    return response(200, "{\"mti\":\"0110\",\"stan\":\"123456\",\"retrievalReferenceNumber\":\"ABC123456789\",\"terminalId\":\"ATM00001\",\"responseCode\":\"00\"}");
                });
        var adapter = new AtmAuthorizationHttpAdapter(client, MAPPER, ENDPOINT, "SYNTHETIC-KEY", Duration.ofSeconds(2));
        assertEquals(AtmAuthorizationDecisionPort.DecisionStatus.APPROVED,
                adapter.authorize(INTENT, CONTEXT).status());
        assertEquals("X-API-Key", captured.get().headers().map().keySet().stream()
                .filter(name -> name.equalsIgnoreCase("X-API-Key")).findFirst().orElseThrow());
        assertEquals("SYNTHETIC-KEY", captured.get().headers().firstValue("X-API-Key").orElseThrow());
        assertEquals(Duration.ofSeconds(2), captured.get().timeout().orElseThrow());
        assertEquals(ENDPOINT, captured.get().uri());
    }

    @Test void tc07007RejectsConflictsAndTreatsTransportOrCorrelationFailureAsUnknown() throws Exception {
        HttpClient client = mock(HttpClient.class);
        HttpResponse<String> conflict = response(409, "{}");
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(conflict);
        var adapter = new AtmAuthorizationHttpAdapter(client, MAPPER, ENDPOINT, "SYNTHETIC-KEY", Duration.ofSeconds(2));
        assertThrows(IllegalArgumentException.class, () -> adapter.authorize(INTENT, CONTEXT));
        HttpResponse<String> mismatched = response(200, "{\"mti\":\"0110\",\"stan\":\"999999\",\"retrievalReferenceNumber\":\"ABC123456789\",\"terminalId\":\"ATM00001\",\"responseCode\":\"00\"}");
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(mismatched);
        assertEquals(AtmAuthorizationDecisionPort.DecisionStatus.UNKNOWN, adapter.authorize(INTENT, CONTEXT).status());
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenThrow(new java.io.IOException("connection lost"));
        assertEquals(AtmAuthorizationDecisionPort.DecisionStatus.UNKNOWN, adapter.authorize(INTENT, CONTEXT).status());
    }

    @Test void tc07007TreatsIssuerUnavailableAndSystemErrorAsUnknown() throws Exception {
        HttpClient client = mock(HttpClient.class);
        var adapter = new AtmAuthorizationHttpAdapter(client, MAPPER, ENDPOINT, "SYNTHETIC-KEY", Duration.ofSeconds(2));
        for (String code : new String[]{"91", "96"}) {
            String body = MAPPER.writeValueAsString(java.util.Map.of("mti", "0110", "stan", "123456", "retrievalReferenceNumber", "ABC123456789", "terminalId", "ATM00001", "responseCode", code));
            HttpResponse<String> unavailable = response(200, body);
            when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(unavailable);
            assertEquals(AtmAuthorizationDecisionPort.DecisionStatus.UNKNOWN,
                    adapter.authorize(INTENT, CONTEXT).status());
        }
    }

    @Test void tc07007TimeoutAndInterruptedCallRemainUnknown() throws Exception {
        HttpClient client = mock(HttpClient.class);
        var adapter = new AtmAuthorizationHttpAdapter(client, MAPPER, ENDPOINT,
                "SYNTHETIC-KEY", Duration.ofMillis(250));
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenThrow(new java.net.http.HttpTimeoutException("synthetic timeout"));
        assertEquals(AtmAuthorizationDecisionPort.DecisionStatus.UNKNOWN,
                adapter.authorize(INTENT, CONTEXT).status());

        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenThrow(new InterruptedException("synthetic interrupted"));
        try {
            assertEquals(AtmAuthorizationDecisionPort.DecisionStatus.UNKNOWN,
                    adapter.authorize(INTENT, CONTEXT).status());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted(); // restore test runner thread state
        }
    }

    @Test void tc07007InvalidResponseAndTransientHttpStatusesRemainUnknown() throws Exception {
        HttpClient client = mock(HttpClient.class);
        var adapter = new AtmAuthorizationHttpAdapter(client, MAPPER, ENDPOINT,
                "SYNTHETIC-KEY", Duration.ofSeconds(2));
        for (int status : new int[]{401, 403, 429, 500, 503, 504}) {
            HttpResponse<String> unavailable = response(status, "{}");
            when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                    .thenReturn(unavailable);
            assertEquals(AtmAuthorizationDecisionPort.DecisionStatus.UNKNOWN,
                    adapter.authorize(INTENT, CONTEXT).status());
        }
        for (String malformed : new String[]{"not-json", "{}", "{\\"mti\\":\\"0110\\",\\"responseCode\\":\\"00\\"}"}) {
            HttpResponse<String> invalid = response(200, malformed);
            when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                    .thenReturn(invalid);
            assertEquals(AtmAuthorizationDecisionPort.DecisionStatus.UNKNOWN,
                    adapter.authorize(INTENT, CONTEXT).status());
        }
    }

    @Test void tc07007BadRequestRemainsExplicitRejection() throws Exception {
        HttpClient client = mock(HttpClient.class);
        HttpResponse<String> invalid = response(400, "{}");
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(invalid);
        var adapter = new AtmAuthorizationHttpAdapter(client, MAPPER, ENDPOINT,
                "SYNTHETIC-KEY", Duration.ofSeconds(2));
        assertThrows(IllegalArgumentException.class, () -> adapter.authorize(INTENT, CONTEXT));
    }

    @Test void tc07006RejectsInsecureRemoteEndpoint() {
        assertThrows(IllegalArgumentException.class,
                () -> new AtmAuthorizationHttpAdapter(mock(HttpClient.class), MAPPER,
                        URI.create("http://remote.internal/api/v1/simulated-authorizations"),
                        "SYNTHETIC-KEY", Duration.ofSeconds(2)));
    }
}
