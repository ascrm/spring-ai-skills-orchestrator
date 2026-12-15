package com.skills.orchestrator.tools;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 读取并缓存 classpath:fixtures/ 下的内置故障排查仿真样本数据。
 */
@Component
public class IncidentFixtureLoader {

    private final Map<String, String> cache = new ConcurrentHashMap<>();

    public String readText(String relativePath) {
        return cache.computeIfAbsent(relativePath, path -> {
            ClassPathResource resource = new ClassPathResource("fixtures/" + path);
            if (!resource.exists()) {
                throw new IllegalArgumentException("Fixture not found: " + path);
            }
            try {
                return resource.getContentAsString(StandardCharsets.UTF_8);
            } catch (IOException ex) {
                throw new IllegalStateException("Failed to read fixture: " + path, ex);
            }
        });
    }

    public List<String> readLines(String relativePath) {
        return readText(relativePath).lines().toList();
    }
}
