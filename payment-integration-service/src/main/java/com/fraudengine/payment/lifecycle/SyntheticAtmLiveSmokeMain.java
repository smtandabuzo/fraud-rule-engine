package com.fraudengine.payment.lifecycle;

import com.fraudengine.transaction.iso8583.AtmSimulationRequestFactory;
import com.fraudengine.transaction.iso8583.HeadlessAtmTcpClient;
import org.postgresql.ds.PGSimpleDataSource;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Operator-controlled integration verifier for a SEPARATE running payment
 * listener and fraud-service process. Unlike SyntheticAtmLocalDemoMain, this
 * executable does not create its own listener or inject a fraud verdict.
 * Only synthetic fixed test data; never use real card/customer credentials.
 */
public final class SyntheticAtmLiveSmokeMain {
    private SyntheticAtmLiveSmokeMain() {}

    private static String required(String key) {
        String value=System.getenv(key);
        if(value==null || value.isBlank())
            throw new IllegalStateException("Missing required integration setting: "+key);
        return value;
    }

    public static void main(String[] args) throws Exception {
        int port=Integer.parseInt(required("SYNTHETIC_ATM_LOCAL_PORT"));
        if(port<1 || port>65535) throw new IllegalArgumentException("Invalid listener port");
        String rrn=required("SYNTHETIC_ATM_LIVE_RRN");
        if(!rrn.matches("[A-Z0-9]{12}"))
            throw new IllegalArgumentException("Invalid synthetic RRN");
        String expected=required("SYNTHETIC_ATM_EXPECTED_CODE");
        if(!expected.matches("00|05|51|91"))
            throw new IllegalArgumentException("Invalid expected ISO response");

        var ds=new PGSimpleDataSource();
        ds.setURL(required("SYNTHETIC_PAYMENT_JDBC_URL"));
        ds.setUser(required("SYNTHETIC_PAYMENT_DB_USER"));
        ds.setPassword(required("SYNTHETIC_PAYMENT_DB_PASSWORD"));
        try(var connection=ds.getConnection()) {
            if(!connection.isValid(3))
                throw new IllegalStateException("Payment database unavailable");
        }

        var request=new AtmSimulationRequestFactory.Scenario("ATM00001",rrn,123456,
                10_000,LocalDateTime.of(2026,11,16,12,30));
        var client=new HeadlessAtmTcpClient(port,Duration.ofSeconds(2),
                Duration.ofSeconds(5));
        var result=client.submit(request);
        if(!expected.equals(result.responseCode()))
            throw new IllegalStateException("Live ATM response differs from expected code: expected="
                    + expected + " actual=" + result.responseCode()
                    + " (synthetic test; inspect persisted result and payment/fraud logs)");

        var command=new SyntheticPaymentCommand("ATM00001",rrn,123456,
                "1116123000",10_000,"710","010000");
        var record=new JdbcPaymentLifecycleRepository(ds)
                .findRecordedAuthorization(command.paymentId()).orElseThrow(() ->
                        new IllegalStateException("No durable result for live ATM request"));
        var requiredAuth=switch(expected) {
            case "00" -> SyntheticPaymentLifecycle.Authorization.APPROVED;
            case "05","51" -> SyntheticPaymentLifecycle.Authorization.DECLINED;
            default -> SyntheticPaymentLifecycle.Authorization.UNKNOWN;
        };
        String expectedIssuer=("00".equals(expected)||"51".equals(expected))?expected:null;
        if(record.payment().authorization()!=requiredAuth
                || !Objects.equals(expectedIssuer,record.issuerResponseCode()))
            throw new IllegalStateException("Live ATM durable result does not match wire decision");

        // This proves a remote process was contacted, but not the authenticity
        // of the fraud backend; that requires fraud-service audit/tracing evidence.
        System.out.println("mode=SEPARATE_ATM_RUNTIME"
                +" response="+result.responseCode()
                +" persistedAuthorization="+record.payment().authorization()
                +" persistedIssuerCode="+
                Objects.toString(record.issuerResponseCode(),"NONE")
                +" sourceFraudVerification=REQUIRES_SERVICE_TRACE");
    }
}
