package com.fraudengine.transaction.iso8583;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.Duration;
import java.util.Objects;

/**
 * Synthetic-only loopback TCP client for the Spec 07 demonstration profile.
 * A correlated 0210 is a protocol response, NOT evidence of posting or cash dispense.
 */
public final class HeadlessAtmTcpClient {
    public enum Status { RESPONSE_APPROVED_UNVERIFIED, DECLINED, UNKNOWN }
    public record Result(Status status, String responseCode) {
        public Result { Objects.requireNonNull(status); }
    }

    private final int port;
    private final int connectTimeoutMillis;
    private final int readTimeoutMillis;

    public HeadlessAtmTcpClient(int port, Duration connectTimeout, Duration readTimeout) {
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Invalid loopback port");
        this.port = port;
        this.connectTimeoutMillis = positiveMillis(connectTimeout);
        this.readTimeoutMillis = positiveMillis(readTimeout);
    }

    private static int positiveMillis(Duration timeout) {
        if (timeout == null || timeout.isZero() || timeout.isNegative()
                || timeout.toMillis() < 1 || timeout.toMillis() > Integer.MAX_VALUE)
            throw new IllegalArgumentException("Timeout must be between 1ms and Integer.MAX_VALUE ms");
        return (int) timeout.toMillis();
    }

    public Result submit(AtmSimulationRequestFactory.Scenario scenario) {
        AtmProfileCodec.Message request = AtmSimulationRequestFactory.withdrawal(scenario);
        try (Socket socket = new Socket()) {
            // No unencrypted remote endpoint: the current profile is loopback-only.
            socket.connect(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port),
                    connectTimeoutMillis);
            socket.setSoTimeout(readTimeoutMillis);
            AtmProfileFraming.write(socket.getOutputStream(), request);
            AtmProfileCodec.Message response = AtmProfileFraming.read(socket.getInputStream());
            if (response == null || !"0210".equals(response.mti()))
                return new Result(Status.UNKNOWN, null);
            for (int field : new int[]{3, 4, 11, 37, 41, 49}) {
                if (!request.fields().get(field).equals(response.fields().get(field)))
                    return new Result(Status.UNKNOWN, null);
            }
            String code = response.fields().get(39);
            if ("00".equals(code))
                return new Result(Status.RESPONSE_APPROVED_UNVERIFIED, code);
            if ("91".equals(code) || "96".equals(code))
                return new Result(Status.UNKNOWN, code);
            return new Result(Status.DECLINED, code);
        } catch (IOException communicationOrProtocolFailure) {
            return new Result(Status.UNKNOWN, null);
        }
    }
}
