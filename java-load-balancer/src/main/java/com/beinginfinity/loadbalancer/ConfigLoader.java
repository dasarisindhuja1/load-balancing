package com.beinginfinity.loadbalancer;

import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Loads configuration from `config.properties`.
 * Expected properties:
 *  - algorithm=round_robin|random
 *  - backends=host1:port,host2:port,...
 */
public class ConfigLoader {
    private final Properties props = new Properties();

    public ConfigLoader() throws Exception {
        // Try classpath resource first, then file in working dir
        try (InputStream in = ConfigLoader.class.getResourceAsStream("/config.properties")) {
            if (in != null) props.load(in);
            else {
                try (InputStream fis = new FileInputStream("config.properties")) { props.load(fis); }
            }
        }
    }

    public String getAlgorithm() {
        return props.getProperty("algorithm", "round_robin").trim().toLowerCase();
    }

    public List<String> getBackends() {
        String backendsRaw = props.getProperty("backends", "backend1:7070,backend2:7070,backend3:7070");
        String[] parts = backendsRaw.split(",");
        List<String> list = new ArrayList<>();
        for (String p : parts) {
            String t = p.trim();
            if (!t.isEmpty()) list.add(t);
        }
        return list;
    }
}
