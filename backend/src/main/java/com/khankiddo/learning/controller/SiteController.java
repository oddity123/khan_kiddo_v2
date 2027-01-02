package com.khankiddo.learning.controller;

import com.khankiddo.learning.config.SiteProperties;
import com.khankiddo.learning.dto.SiteInfoResponse;
import com.khankiddo.learning.util.TextSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/site")
@RequiredArgsConstructor
public class SiteController {

    private final SiteProperties siteProperties;

    @GetMapping
    public SiteInfoResponse siteInfo() {
        return SiteInfoResponse.builder()
                .icpNumber(TextSupport.trimToNull(siteProperties.getIcpNumber()))
                .icpUrl(siteProperties.effectiveIcpUrl())
                .psbNumber(TextSupport.trimToNull(siteProperties.getPsbNumber()))
                .psbUrl(siteProperties.effectivePsbUrl())
                .build();
    }
}
