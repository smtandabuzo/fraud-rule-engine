package com.fraudengine.payment.authority;

import com.sun.net.httpserver.HttpServer;
import org.postgresql.ds.PGSimpleDataSource;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.Executors;

/** Disposable loopback fixture; no production wiring. Secrets arrive over stdin. */
public final class AuthorityProcess {
    public static void main(String[] args) throws Exception {
        var input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        var ds = new PGSimpleDataSource();
        ds.setURL(input.readLine()); ds.setUser(input.readLine()); ds.setPassword(input.readLine());
        ds.setConnectTimeout(1); ds.setSocketTimeout(2);
        var token = input.readLine();
        var keys = AuthoritySigningIdentity.loadOrCreate(java.nio.file.Path.of(input.readLine()));
        var authority = new SyntheticCompensationAuthority(ds, keys.getPrivate());
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 8);
        server.setExecutor(Executors.newFixedThreadPool(4));
        server.createContext("/authority", exchange -> {
            try {
                var supplied = exchange.getRequestHeaders().getFirst("Authorization");
                if (supplied == null || !MessageDigest.isEqual(
                        ("Bearer " + token).getBytes(StandardCharsets.UTF_8),
                        supplied.getBytes(StandardCharsets.UTF_8))) {
                    exchange.sendResponseHeaders(401, -1); return;
                }
                var path = exchange.getRequestURI().getPath();
                Optional<SyntheticCompensationAuthority.Receipt> receipt;
                if ("POST".equals(exchange.getRequestMethod()) && path.equals("/authority/submit")) {
                    var body = exchange.getRequestBody().readNBytes(1025);
                    if (body.length > 1024) throw new IllegalArgumentException();
                    var fields = new String(body, StandardCharsets.US_ASCII).split("\\n", -1);
                    if (fields.length != 6) throw new IllegalArgumentException();
                    receipt = Optional.of(authority.submit(new SyntheticCompensationAuthority.Command(
                            UUID.fromString(fields[0]), UUID.fromString(fields[1]), fields[2],
                            fields[3], Long.parseLong(fields[4]), fields[5])));
                } else if ("GET".equals(exchange.getRequestMethod()) && path.startsWith("/authority/inquire/")) {
                    receipt = authority.inquire(UUID.fromString(path.substring("/authority/inquire/".length())));
                } else { exchange.sendResponseHeaders(404, -1); return; }
                if (receipt.isEmpty()) { exchange.sendResponseHeaders(404, -1); return; }
                // Explicit test-only fault: commit succeeds but response exceeds client deadline.
                if ("delay".equals(exchange.getRequestHeaders().getFirst("X-Fixture-Fault"))) Thread.sleep(3500);
                var r = receipt.orElseThrow();
                var bytes = String.join("\n", r.operationId().toString(), r.paymentId().toString(),
                        r.digest(), r.source(), r.observedAt().toString(), r.signature(), r.outcome()).getBytes(StandardCharsets.US_ASCII);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            } catch (SyntheticCompensationAuthority.Conflict e) { exchange.sendResponseHeaders(409, -1);
            } catch (SyntheticCompensationAuthority.Unavailable e) { exchange.sendResponseHeaders(503, -1);
            } catch (IllegalArgumentException e) { exchange.sendResponseHeaders(400, -1);
            } catch (InterruptedException e) { Thread.currentThread().interrupt();
            } finally { exchange.close(); }
        });
        server.start();
        System.out.println(server.getAddress().getPort() + " " + Base64.getEncoder().encodeToString(keys.getPublic().getEncoded()));
        System.out.flush();
    }
}
