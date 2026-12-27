package com.khankiddo.learning.mcp;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/mcp")
@RequiredArgsConstructor
public class McpController {

    private final McpJsonRpcService mcpJsonRpcService;
    private final ObjectMapper objectMapper;

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> post(@RequestBody String rawBody) {
        JsonNode payload;
        try {
            payload = objectMapper.readTree(rawBody);
        } catch (JsonProcessingException ex) {
            return ResponseEntity.badRequest()
                    .header("MCP-Protocol-Version", McpJsonRpcService.DEFAULT_PROTOCOL_VERSION)
                    .body(mcpJsonRpcService.parseError());
        }

        Optional<Map<String, Object>> response = mcpJsonRpcService.handle(payload);
        if (response.isEmpty()) {
            return ResponseEntity.accepted().build();
        }
        String protocolVersion = McpJsonRpcService.DEFAULT_PROTOCOL_VERSION;
        Object result = response.get().get("result");
        if (result instanceof Map<?, ?> resultMap && resultMap.get("protocolVersion") instanceof String pv) {
            protocolVersion = pv;
        }
        return ResponseEntity.ok()
                .header("MCP-Protocol-Version", protocolVersion)
                .body(response.get());
    }

    @GetMapping
    public ResponseEntity<Void> get() {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .header(HttpHeaders.ALLOW, "POST")
                .build();
    }

    @DeleteMapping
    public ResponseEntity<Void> delete() {
        return ResponseEntity.noContent().build();
    }
}
