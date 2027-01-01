package com.khankiddo.learning.llm;

/**
 * 结构化输出协议档位。
 */
public enum StructuredOutputMode {
    /** API response_format = json_schema + strict = true，system prompt 保持原样。 */
    JSON_SCHEMA_STRICT,
    /** API response_format = json_object + strict = false，system prompt 追加 Schema 与根对象约束，省略 max_tokens。 */
    JSON_OBJECT_PROMPT_SCHEMA,
    /** 不设置 API response_format，system prompt 追加强约束 JSON 指令与 Schema，省略 max_tokens。 */
    PROMPT_ONLY_JSON,
    /** 不设置 API response_format，system prompt 保持原样，保留 max_tokens（兼容关闭 strict-json-schema）。 */
    NONE
}
