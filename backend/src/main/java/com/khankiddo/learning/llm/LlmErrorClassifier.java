package com.khankiddo.learning.llm;

import dev.langchain4j.exception.AuthenticationException;
import dev.langchain4j.exception.HttpException;
import dev.langchain4j.exception.InternalServerException;
import dev.langchain4j.exception.InvalidRequestException;
import dev.langchain4j.exception.ModelNotFoundException;
import dev.langchain4j.exception.RateLimitException;
import dev.langchain4j.exception.RetriableException;
import dev.langchain4j.exception.TimeoutException;
import dev.langchain4j.exception.UnsupportedFeatureException;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;

/**
 * 将 LangChain4j / 网络 / 结构化输出异常映射为统一的 {@link LlmErrorCategory}。
 */
public final class LlmErrorClassifier {

    private LlmErrorClassifier() {
    }

    public static LlmErrorCategory classify(Throwable error) {
        Throwable current = error;
        while (current != null) {
            LlmErrorCategory matched = classifySingle(current);
            if (matched != null) {
                return matched;
            }
            current = current.getCause();
        }
        return LlmErrorCategory.UNKNOWN;
    }

    private static LlmErrorCategory classifySingle(Throwable current) {
        if (current instanceof StructuredLlmOutputException outputEx) {
            return outputEx.getKind() == StructuredLlmOutputException.Kind.TRUNCATED
                    ? LlmErrorCategory.OUTPUT_TRUNCATED
                    : LlmErrorCategory.OUTPUT_INVALID;
        }
        if (current instanceof RateLimitException) {
            return LlmErrorCategory.RATE_LIMITED;
        }
        if (current instanceof TimeoutException
                || current instanceof java.util.concurrent.TimeoutException
                || current instanceof SocketTimeoutException
                || current instanceof HttpTimeoutException) {
            return LlmErrorCategory.TIMEOUT;
        }
        if (current instanceof AuthenticationException) {
            return LlmErrorCategory.AUTH_OR_FORBIDDEN;
        }
        if (current instanceof InvalidRequestException
                || current instanceof ModelNotFoundException
                || current instanceof UnsupportedFeatureException) {
            return LlmErrorCategory.BAD_REQUEST;
        }
        if (current instanceof InternalServerException
                || current instanceof RetriableException) {
            return LlmErrorCategory.TRANSIENT_SERVER;
        }
        if (current instanceof HttpException httpEx) {
            return classifyStatusCode(httpEx.statusCode());
        }
        if (current instanceof IOException) {
            return LlmErrorCategory.TRANSIENT_SERVER;
        }
        return null;
    }

    private static LlmErrorCategory classifyStatusCode(int statusCode) {
        if (statusCode == 429) {
            return LlmErrorCategory.RATE_LIMITED;
        }
        if (statusCode == 401 || statusCode == 403) {
            return LlmErrorCategory.AUTH_OR_FORBIDDEN;
        }
        if (statusCode == 408) {
            return LlmErrorCategory.TIMEOUT;
        }
        if (statusCode >= 500 && statusCode <= 599) {
            return LlmErrorCategory.TRANSIENT_SERVER;
        }
        if (statusCode >= 400 && statusCode <= 499) {
            return LlmErrorCategory.BAD_REQUEST;
        }
        return null;
    }
}
