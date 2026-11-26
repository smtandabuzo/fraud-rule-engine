package com.fraudengine.payment.lifecycle;

import com.fraudengine.transaction.iso8583.AtmSimulationReversalFactory.SyntheticInstitutionIds;
import org.postgresql.ds.PGSimpleDataSource;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.net.URI;
import java.security.KeyFactory;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * Test-only payment child process. In crash mode, verify that the independent
 * authority has committed and signed its receipt, deliberately do NOT apply
 * local reconciliation, then signal the parent to force-kill this JVM.
 * Configuration and credentials arrive via stdin, not argv.
 */
public final class B2AuthorityCommitCrashProbeMain {
    private B2AuthorityCommitCrashProbeMain() {}

    public static void main(String[] args) throws Exception {
        if(args.length!=1)throw new IllegalArgumentException("Expected crash or recover");
        var reader=new BufferedReader(new InputStreamReader(System.in,StandardCharsets.UTF_8));
        String url=reader.readLine(),user=reader.readLine(),password=reader.readLine();
        String endpoint=reader.readLine(),token=reader.readLine(),keyEncoded=reader.readLine();
        Path marker=Path.of(reader.readLine());
        var ds=new PGSimpleDataSource();
        ds.setURL(url);ds.setUser(user);ds.setPassword(password);
        var command=new SyntheticPaymentCommand("ATM00001","SYN000000001",
                123456,"1116123000",10000,"710","010000");
        var institutions=new SyntheticInstitutionIds("00000000001","00000000002");
        String de90="0200"+"123456"+"1116123000"+"00000000001"+"00000000002";
        var repository=new JdbcPaymentReversalAttemptRepository(ds);
        var client=new SyntheticAuthorityClient(URI.create(endpoint),token);
        var verifier=new SyntheticReversalOutcomeEvidence.AuthorityVerifier(
                KeyFactory.getInstance("Ed25519").generatePublic(
                        new X509EncodedKeySpec(Base64.getDecoder().decode(keyEncoded))));
        if("crash".equals(args[0])){
            var lifecycle=new SyntheticPaymentCommandService(
                    new JdbcPaymentLifecycleRepository(ds));
            var submitted=lifecycle.submit(command);
            if(submitted.status()!=JdbcPaymentLifecycleRepository.CreateStatus.CREATED)
                throw new AssertionError("Original payment already exists");
            var approved=lifecycle.saveIssuerDecision(command.paymentId(),0,
                    new SyntheticIssuerAuthorization.Decision(
                            SyntheticPaymentLifecycle.Authorization.APPROVED,"00"));
            var dispensing=lifecycle.beginDispense(command.paymentId(),approved.payment().version());
            var failed=lifecycle.resolveDispense(command.paymentId(),dispensing.version(),
                    SyntheticPaymentLifecycle.Dispense.FAILED);
            lifecycle.beginReversal(command.paymentId(),failed.version());
            var registered=repository.register(command,de90,institutions);
            if(!registered.created() || !"PENDING".equals(registered.attempt().status()))
                throw new AssertionError("Reversal registration not durable");
            var receipt=client.observe(registered.attempt(),command,true).orElseThrow(
                    ()->new AssertionError("Independent authority did not commit a receipt"));
            verifier.verify(registered.attempt(),command,receipt);
            if(!"PENDING".equals(repository.find(command.paymentId()).orElseThrow().status()))
                throw new AssertionError("Unexpected local reconciliation before crash");
            Files.writeString(marker,"AUTHORITY_COMMITTED_LOCAL_PENDING");
            Thread.sleep(60000); // Parent must force-terminate this JVM.
            throw new AssertionError("Payment crash probe was not terminated");
        }
        if("recover".equals(args[0])){
            var original=repository.find(command.paymentId()).orElseThrow();
            if(!"PENDING".equals(original.status()) && !"CONFIRMED".equals(original.status()))
                throw new AssertionError("Unexpected durable state before inquiry");
            var recovered=new SyntheticAuthorityReconciliation(repository,client,verifier)
                    .submitOrInquire(command,de90,institutions);
            if(!"CONFIRMED".equals(recovered.status()) || !original.token().equals(recovered.token()))
                throw new AssertionError("Read-only inquiry failed to reconcile original identity");
            Files.writeString(marker,"READ_ONLY_INQUIRY_RECONCILED");
            return;
        }
        throw new IllegalArgumentException("Unsupported B2 child mode");
    }
}
