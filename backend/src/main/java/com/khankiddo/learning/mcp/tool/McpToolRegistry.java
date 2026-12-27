package com.khankiddo.learning.mcp.tool;

import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class McpToolRegistry {

    private final Map<String, McpTool> toolsByName;

    public McpToolRegistry(List<McpTool> tools) {
        Map<String, McpTool> map = new LinkedHashMap<>();
        tools.stream()
                .sorted(Comparator.comparing(McpTool::name))
                .forEach(tool -> map.put(tool.name(), tool));
        this.toolsByName = Collections.unmodifiableMap(map);
    }

    public List<Map<String, Object>> listToolDefinitions() {
        return toolsByName.values().stream()
                .map(tool -> {
                    Map<String, Object> def = new LinkedHashMap<>();
                    def.put("name", tool.name());
                    def.put("description", tool.description());
                    def.put("inputSchema", tool.inputSchema());
                    if (tool.annotations() != null && !tool.annotations().isEmpty()) {
                        def.put("annotations", tool.annotations());
                    }
                    return def;
                })
                .toList();
    }

    public Optional<McpTool> find(String name) {
        if (name == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(toolsByName.get(name));
    }
}
