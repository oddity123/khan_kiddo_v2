package com.khankiddo.learning.reading.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingConfigDto {

    private List<String> allowedExtensions;
    private long maxFileSizeBytes;
}
