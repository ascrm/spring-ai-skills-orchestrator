package com.skills.orchestrator.metrics;

import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingRegistry;
import com.knuddels.jtokkit.api.EncodingType;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.stereotype.Component;

import java.util.Collection;

/**
 * 基于 jtokkit (cl100k_base) 的精确 Token 估算器，用于量化渐进式披露节省率与上下文隔离压缩率。
 */
@Component
public class TokenEstimator {

    private final Encoding encoding;

    public TokenEstimator() {
        EncodingRegistry registry = Encodings.newDefaultEncodingRegistry();
        this.encoding = registry.getEncoding(EncodingType.CL100K_BASE);
    }

    public int countTokens(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        return encoding.countTokens(text);
    }

    /**
     * 估算一组 ToolCallback 注入到模型 Function Calling Schema 中占用的 Token 数量。
     */
    public int countToolSchemaTokens(Collection<ToolCallback> callbacks) {
        if (callbacks == null || callbacks.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (ToolCallback callback : callbacks) {
            ToolDefinition def = callback.getToolDefinition();
            String schemaText = def.name() + " " + def.description() + " " + def.inputSchema();
            total += countTokens(schemaText);
        }
        return total;
    }
}
