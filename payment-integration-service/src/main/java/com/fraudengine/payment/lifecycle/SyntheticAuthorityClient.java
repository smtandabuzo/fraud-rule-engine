package com.fraudengine.payment.lifecycle;

import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Explicitly constructed synthetic loopback client; no default runtime wiring. */
public final class SyntheticAuthorityClient {
    private final URI endpoint;
    private final String token;
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    public SyntheticAuthorityClient(URI endpoint,String token) {
        if(!"http".equals(endpoint.getScheme()) || !"127.0.0.1".equals(endpoint.getHost())
                || endpoint.getPort()<1 || !"/authority".equals(endpoint.getPath())
                || endpoint.getUserInfo()!=null || endpoint.getQuery()!=null || endpoint.getFragment()!=null
                || token==null || token.isBlank())throw new IllegalArgumentException("Invalid synthetic authority configuration");
        this.endpoint=endpoint;this.token=token;
    }
    public Optional<SyntheticReversalOutcomeEvidence.AuthorityReceipt> observe(
            JdbcPaymentReversalAttemptRepository.Attempt a,SyntheticPaymentCommand c,boolean submit) {
        var b=HttpRequest.newBuilder(URI.create(endpoint+(submit?"/submit":"/inquire/"+a.token())))
                .timeout(Duration.ofSeconds(2)).header("Authorization","Bearer "+token);
        if(submit)b.POST(HttpRequest.BodyPublishers.ofString(String.join("\n",a.token().toString(),
                a.paymentId().toString(),a.fingerprint(),a.originalDe90(),Long.toString(c.amountMinorUnits()),c.currency())));
        else b.GET();
        var future=http.sendAsync(b.build(),HttpResponse.BodyHandlers.ofByteArray());
        try {
            var response=future.get(2,TimeUnit.SECONDS);
            if(response.statusCode()!=200 || response.body().length>2048)return Optional.empty();
            var f=new String(response.body(),StandardCharsets.US_ASCII).split("\\n",-1);
            if(f.length!=7)return Optional.empty();
            return Optional.of(new SyntheticReversalOutcomeEvidence.AuthorityReceipt(UUID.fromString(f[0]),
                    UUID.fromString(f[1]),f[2],f[3],Instant.parse(f[4]),f[5],
                    SyntheticReversalOutcomeEvidence.Outcome.valueOf(f[6])));
        } catch(InterruptedException e){Thread.currentThread().interrupt();return Optional.empty();}
        catch(ExecutionException | TimeoutException | RuntimeException e){return Optional.empty();}
        finally {future.cancel(true);}
    }
}
