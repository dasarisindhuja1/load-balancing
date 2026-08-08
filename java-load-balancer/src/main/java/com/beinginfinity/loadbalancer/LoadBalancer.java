package com.beinginfinity.loadbalancer;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

public class LoadBalancer {

    public static void main(String[] args) throws Exception {
        Properties cfg = new Properties();
        try (InputStream in = LoadBalancer.class.getResourceAsStream("/lb-config.properties")) {
            if (in != null) cfg.load(in);
            else {
                File f = new File("lb-config.properties");
                if (f.exists()) try (InputStream fis = new FileInputStream(f)) { cfg.load(fis); }
            }
        }

        String alg = cfg.getProperty("algorithm", "round_robin").trim().toLowerCase();
        String backendsRaw = cfg.getProperty("backends", "backend1:7070,backend2:7070,backend3:7070,backend4:7070,backend6:7070");
        List<String> backends = new ArrayList<>();
        for (String s : backendsRaw.split(",")) {
            String t = s.trim();
            if (!t.isEmpty()) backends.add(t);
        }
        if (backends.isEmpty()) throw new IllegalStateException("No backends configured");

        int port = Integer.parseInt(Optional.ofNullable(System.getenv("PORT")).orElse("8080"));

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/", new ProxyHandler(backends, alg));
        server.setExecutor(Executors.newFixedThreadPool(32));
        System.out.println("Java Load Balancer listening on port " + port + " using algorithm=" + alg);
        server.start();
    }

    static class ProxyHandler implements HttpHandler {
        private final List<String> backends;
        private final String algorithm;
        private final AtomicInteger rr = new AtomicInteger(0);
        private final HttpClient client;

        ProxyHandler(List<String> backends, String algorithm) {
            this.backends = List.copyOf(backends);
            this.algorithm = algorithm;
            this.client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();
        }

        private String pickBackend() {
            if ("random".equals(algorithm)) {
                return backends.get(ThreadLocalRandom.current().nextInt(backends.size()));
            }
            int idx = Math.abs(rr.getAndIncrement()) % backends.size();
            return backends.get(idx);
        }

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String backend = pickBackend();
            String target = "http://" + backend + exchange.getRequestURI().toString();
            try {
                byte[] reqBody = readAll(exchange.getRequestBody());

                HttpRequest.Builder rb = HttpRequest.newBuilder()
                        .uri(URI.create(target))
                        .timeout(Duration.ofSeconds(30))
                        .method(exchange.getRequestMethod(), reqBody.length == 0 ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(reqBody));

                // copy headers (skip some hop-by-hop headers)
                Headers headers = exchange.getRequestHeaders();
                for (String name : headers.keySet()) {
                    if (name.equalsIgnoreCase("Host") || name.equalsIgnoreCase("Connection") || name.equalsIgnoreCase("Keep-Alive") || name.equalsIgnoreCase("Proxy-Connection") || name.equalsIgnoreCase("Transfer-Encoding")) continue;
                    for (String v : headers.get(name)) rb.header(name, v);
                }

                HttpResponse<byte[]> resp = client.send(rb.build(), HttpResponse.BodyHandlers.ofByteArray());

                // set response headers
                Headers respHd = exchange.getResponseHeaders();
                resp.headers().map().forEach((k, vals) -> {
                    if (k.equalsIgnoreCase("transfer-encoding") || k.equalsIgnoreCase("connection")) return;
                    for (String v : vals) respHd.add(k, v);
                });

                int status = resp.statusCode();
                byte[] body = resp.body() == null ? new byte[0] : resp.body();
                exchange.sendResponseHeaders(status, body.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(body);
                }

            } catch (Exception e) {
                String msg = "Upstream error: " + e.getMessage();
                exchange.sendResponseHeaders(502, msg.getBytes().length);
                try (OutputStream os = exchange.getResponseBody()) { os.write(msg.getBytes()); }
            }
        }

        private static byte[] readAll(InputStream in) throws IOException {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] tmp = new byte[4096];
            int r;
            while ((r = in.read(tmp)) != -1) buf.write(tmp, 0, r);
            return buf.toByteArray();
        }
    }
}
