package com.skills.orchestrator;

import com.skills.orchestrator.config.OrchestratorProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(OrchestratorProperties.class)
public class SkillsOrchestratorApplication {

    public static void main(String[] args) {
        SpringApplication.run(SkillsOrchestratorApplication.class, args);
    }
}
