package com.khankiddo.learning.reading.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingCollectedCardDto {

    private String cardId;
    private String type;
    private String front;
    private String back;
    private String reason;
    private String sourceRef;
}
