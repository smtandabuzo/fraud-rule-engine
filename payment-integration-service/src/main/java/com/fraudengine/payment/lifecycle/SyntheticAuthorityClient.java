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
    private final PaymentIsoMetrics metrics;
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    public SyntheticAuthorityClient(URI endpoint,String token) {
        this(endpoint,token,PaymentIsoMetrics.disabled());
    }
    SyntheticAuthorityClient(URI endpoint,String token,PaymentIsoMetrics metrics) {
        this.metrics=Objects.requireNonNull(metrics);
        if(!"http".equals(endpoint.getScheme()) || !"127.0.0.1".equals(endpoint.getHost())
                || endpoint.getPort()<1 || !"/authority".equals(endpoint.getPath())
                || endpoint.getUserInfo()!=null || endpoint.getQuery()!=null || endpoint.getFragment()!=null
                || token==null || token.isBlank())throw new IllegalArgumentException("Invalid synthetic authority configuration");
        this.endpoint=endpoint;this.token=token;
    }
    private static final class BoundedReceiptSubscriber implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> result=new CompletableFuture<>();
        private final ByteArrayOutputStream bytes=new ByteArrayOutputStream(2048);
        private Flow.Subscription subscription;
        public CompletionStage<byte[]> getBody(){return result;}
        public void onSubscribe(Flow.Subscription s){subscription=s;s.request(1);}
        public void onNext(List<java.nio.ByteBuffer> buffers){
            for(var buffer:buffers){
                if(buffer.remaining()>2048-bytes.size()){
                    subscription.cancel();
                    result.completeExceptionally(new IOException("Synthetic authority receipt exceeds limit"));
                    return;
                }
                byte[] chunk=new byte[buffer.remaining()];buffer.get(chunk);bytes.writeBytes(chunk);
            }
            subscription.request(1);
        }
        public void onError(Throwable error){result.completeExceptionally(error);}
        public void onComplete(){result.complete(bytes.toByteArray());}
    }
    public Optional<SyntheticReversalOutcomeEvidence.AuthorityReceipt> observe(
            JdbcPaymentReversalAttemptRepository.Attempt a,SyntheticPaymentCommand c,boolean submit) {
        var b=HttpRequest.newBuilder(URI.create(endpoint+(submit?"/submit":"/inquire/"+a.token())))
                .timeout(Duration.ofSeconds(2)).header("Authorization","Bearer "+token);
        if(submit)b.POST(HttpRequest.BodyPublishers.ofString(String.join("\n",a.token().toString(),
                a.paymentId().toString(),a.fingerprint(),a.originalDe90(),Long.toString(c.amountMinorUnits()),c.currency())));
        else b.GET();
        long started=System.nanoTime();
        var outcome=PaymentIsoMetrics.AuthorityOutcome.TRANSPORT;
        var future=http.sendAsync(b.build(),info -> new BoundedReceiptSubscriber());
        try {
            var response=future.get(2,TimeUnit.SECONDS);
            if(response.statusCode()!=200){outcome=PaymentIsoMetrics.AuthorityOutcome.HTTP_REJECTED;return Optional.empty();}
            outcome=PaymentIsoMetrics.AuthorityOutcome.MALFORMED;
            if(response.body().length>2048)return Optional.empty();
            var f=new String(response.body(),StandardCharsets.US_ASCII).split("\\n",-1);
            if(f.length!=7)return Optional.empty();
            var receipt=new SyntheticReversalOutcomeEvidence.AuthorityReceipt(UUID.fromString(f[0]),
                    UUID.fromString(f[1]),f[2],f[3],Instant.parse(f[4]),f[5],
                    SyntheticReversalOutcomeEvidence.Outcome.valueOf(f[6]));
            outcome=PaymentIsoMetrics.AuthorityOutcome.RECEIPT;
            return Optional.of(receipt);
        } catch(InterruptedException e){outcome=PaymentIsoMetrics.AuthorityOutcome.INTERRUPTED;Thread.currentThread().interrupt();return Optional.empty();}
        catch(TimeoutException e){outcome=PaymentIsoMetrics.AuthorityOutcome.TIMEOUT;return Optional.empty();}
        catch(ExecutionException e){if(e.getCause() instanceof HttpTimeoutException) outcome=PaymentIsoMetrics.AuthorityOutcome.TIMEOUT;return Optional.empty();}
        catch(RuntimeException e){return Optional.empty();}
        finally {future.cancel(true);metrics.authority(submit?PaymentIsoMetrics.Operation.SUBMIT:PaymentIsoMetrics.Operation.INQUIRE,outcome,System.nanoTime()-started);}
    }
}
