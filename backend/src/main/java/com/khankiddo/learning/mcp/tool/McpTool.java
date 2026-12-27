package com.khankiddo.learning.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;

/**
 * MCP 工具扩展点（OCP）：新增工具只需注册实现类为 Spring Bean。
 */
public interface McpTool {

    String name();

    String description();

    Map<String, Object> inputSchema();

    Map<String, Object> annotations();

    Object execute(JsonNode arguments);
}
