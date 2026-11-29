package com.khankiddo.learning.knowledge;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import org.springframework.util.StringUtils;

public enum CardPolicy {

    NORMAL("normal"),
    CHANNEL("channel"),
    BACKFILL("backfill"),
    RARE("rare");

    private final String jsonValue;

    CardPolicy(String jsonValue) {
        this.jsonValue = jsonValue;
    }

    @JsonValue
    public String getJsonValue() {
        return jsonValue;
    }

    @JsonCreator
    public static CardPolicy fromJson(String value) {
        if (!StringUtils.hasText(value)) {
            throw new IllegalArgumentException("cardPolicy is required");
        }
        return switch (value.trim().toLowerCase()) {
            case "normal" -> NORMAL;
            case "channel" -> CHANNEL;
            case "backfill" -> BACKFILL;
            case "rare" -> RARE;
            default -> throw new IllegalArgumentException("Unknown cardPolicy: " + value);
        };
    }
}
