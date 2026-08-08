package com.beinginfinity.loadbalancer;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Encapsulates backend selection algorithms.
 */
public class LoadBalancer {
    private final List<String> backends;
    private final String algorithm;
    private final AtomicInteger rrCounter = new AtomicInteger(0);

    public LoadBalancer(List<String> backends, String algorithm) {
        this.backends = List.copyOf(backends);
        this.algorithm = algorithm == null ? "round_robin" : algorithm;
    }

    /**
     * Pick a backend according to configured algorithm.
     */
    public String pickBackend() {
        if ("random".equalsIgnoreCase(algorithm)) {
            int idx = ThreadLocalRandom.current().nextInt(backends.size());
            return backends.get(idx);
        }
        int idx = Math.abs(rrCounter.getAndIncrement()) % backends.size();
        return backends.get(idx);
    }
}
