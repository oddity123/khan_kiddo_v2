package com.khankiddo.learning.mcp.oauth;

import lombok.Getter;

@Getter
public class McpOAuthException extends RuntimeException {

    private final String error;

    public McpOAuthException(String error, String description) {
        super(description);
        this.error = error;
    }
}
