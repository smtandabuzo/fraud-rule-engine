package com.fraudengine.payment.lifecycle;

import com.fraudengine.transaction.iso8583.AtmSimulationReversalFactory.SyntheticInstitutionIds;
import org.postgresql.ds.PGSimpleDataSource;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.util.Base64;

/** Test-only real payment JVM: stop after local COMMIT and before emitting ISO 0430. */
public final class B2IsoPostCommitCrashProbeMain {
    private B2IsoPostCommitCrashProbeMain() {}

    public static void main(String[] args) throws Exception {
        if(args.length!=1 || !(args[0].equals("crash") || args[0].equals("replay")))
            throw new IllegalArgumentException("Expected crash or replay");
        var in=new BufferedReader(new InputStreamReader(System.in,StandardCharsets.UTF_8));
        var ds=new PGSimpleDataSource();
        ds.setURL(in.readLine());
        ds.setUser(in.readLine());
        ds.setPassword(in.readLine());
        var endpoint=URI.create(in.readLine());
        var token=in.readLine();
        var publicKey=KeyFactory.getInstance("Ed25519").generatePublic(
                new X509EncodedKeySpec(Base64.getDecoder().decode(in.readLine())));
        var marker=Path.of(in.readLine());
        var attempts=new JdbcPaymentReversalAttemptRepository(ds);
        var payments=new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(ds));
        var fraud=new SyntheticPaymentFraudAssessmentService(payments,
                (assessment,deadline)->SyntheticAtmFraudGate.Verdict.APPROVED,Duration.ofMillis(250));
        var orchestrator=new SyntheticPaymentAuthorizationOrchestrator(fraud,payments,
                terminal->new SyntheticIssuerAuthorization.TrustedFundsFixture("fixture-v1",10000),
                Duration.ZERO,Duration.ofMillis(25),
                new JdbcPaymentRecoveryRepository(ds),Duration.ofSeconds(10));
        var trustedRoute=new SyntheticIso8583CorrelationVerifier.RoutingContext(
                "ACQUIRER1","FORWARDER1","SYN_NODE_A","0100");
        var authority=new SyntheticAuthorityReconciliation(attempts,
                new SyntheticAuthorityClient(endpoint,token),
                new SyntheticReversalOutcomeEvidence.AuthorityVerifier(publicKey));
        Runnable checkpoint=()->{
            if(!args[0].equals("crash"))return;
            try {
                // Listener has already committed the verified terminal outcome.
                var command=new SyntheticPaymentCommand("ATM00001","SYN000000002",123456,
                        "1116123000",10000,"710","010000");
                if(!"CONFIRMED".equals(attempts.find(command.paymentId()).orElseThrow().status()))
                    throw new AssertionError("Pre-acknowledgement checkpoint before durable commit");
                Files.writeString(marker,"PAYMENT_COMMITTED_0430_NOT_SENT");
                Thread.sleep(60000); // Parent must forcibly terminate this JVM.
                throw new AssertionError("Crash probe was not forcibly terminated");
            } catch(Exception e){throw new IllegalStateException(e);}
        };
        var listener=new SyntheticAtmPaymentLoopbackListener(orchestrator,
                new JdbcOriginalPaymentRoutingRepository(ds),
                terminal->"ATM00001".equals(terminal)
                        ? new SyntheticAtmPaymentLoopbackListener.TrustedTerminal(
                            new SyntheticAtmFraudGate.TrustedAtmContext(
                                "synthetic-account","synthetic-customer","ZA","fixture-v1"),
                            trustedRoute) : null,
                Duration.ofSeconds(2),attempts,
                terminal->"ATM00001".equals(terminal)
                        ?new SyntheticInstitutionIds("00000000001","00000000002"):null,
                authority,checkpoint);
        try(var server=new ServerSocket(0,4,InetAddress.getByName("127.0.0.1"))){
            Files.writeString(Path.of(marker.toString()+".ready"),Integer.toString(server.getLocalPort()));
            listener.handleNext(server);
            if(args[0].equals("replay"))listener.handleNext(server);
        }
    }
}
