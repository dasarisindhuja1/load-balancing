package com.beinginfinity.loadbalancer;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;

/**
 * Entry point for the proxy server. Starts an HttpServer and forwards requests
 * to upstream backends chosen by the `LoadBalancer`.
 */
public class ProxyServer {
    public static void main(String[] args) throws Exception {
        ConfigLoader cfg = new ConfigLoader();
        String algorithm = cfg.getAlgorithm();
        List<String> backends = cfg.getBackends();

        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));

        LoadBalancer lb = new LoadBalancer(backends, algorithm);

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/", new ProxyHandler(lb));
        server.setExecutor(Executors.newFixedThreadPool(32));
        System.out.println("ProxyServer listening on port " + port + " using algorithm=" + algorithm);
        server.start();
    }

    static class ProxyHandler implements HttpHandler {
        private final LoadBalancer lb;
        private final HttpClient client;

        ProxyHandler(LoadBalancer lb) {
            this.lb = lb;
            this.client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();
        }

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String backend = lb.pickBackend();
            String target = "http://" + backend + exchange.getRequestURI().toString();
            System.out.println("Forwarding request to " + backend);

            try {
                byte[] reqBody = readAll(exchange.getRequestBody());

                HttpRequest.Builder rb = HttpRequest.newBuilder()
                        .uri(URI.create(target))
                        .timeout(Duration.ofSeconds(30))
                        .method(exchange.getRequestMethod(), reqBody.length == 0 ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(reqBody));

                Headers headers = exchange.getRequestHeaders();
                for (String name : headers.keySet()) {
                    if (name.equalsIgnoreCase("Host") || name.equalsIgnoreCase("Connection") || name.equalsIgnoreCase("Keep-Alive") || name.equalsIgnoreCase("Proxy-Connection") || name.equalsIgnoreCase("Transfer-Encoding")) continue;
                    for (String v : headers.get(name)) rb.header(name, v);
                }

                HttpResponse<byte[]> resp = client.send(rb.build(), HttpResponse.BodyHandlers.ofByteArray());

                Headers respHd = exchange.getResponseHeaders();
                resp.headers().map().forEach((k, vals) -> {
                    if (k.equalsIgnoreCase("transfer-encoding") || k.equalsIgnoreCase("connection")) return;
                    for (String v : vals) respHd.add(k, v);
                });

                int status = resp.statusCode();
                byte[] body = resp.body() == null ? new byte[0] : resp.body();
                exchange.sendResponseHeaders(status, body.length);
                try (OutputStream os = exchange.getResponseBody()) { os.write(body); }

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
