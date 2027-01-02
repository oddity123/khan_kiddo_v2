package com.khankiddo.learning.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 网站备案等站点信息（页脚展示）
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.site")
public class SiteProperties {

    public static final String DEFAULT_ICP_URL = "https://beian.miit.gov.cn/";
    public static final String DEFAULT_PSB_URL = "https://beian.mps.gov.cn/";

    /**
     * ICP 备案号，如：鄂ICP备2026025924号
     */
    private String icpNumber;

    /**
     * 工信部备案查询链接
     */
    private String icpUrl = DEFAULT_ICP_URL;

    /**
     * 公安备案号，如：鄂公网安备42010202002911号
     */
    private String psbNumber;

    /**
     * 公安备案查询链接
     */
    private String psbUrl = DEFAULT_PSB_URL;

    public String effectiveIcpUrl() {
        return StringUtils.hasText(icpUrl) ? icpUrl.trim() : DEFAULT_ICP_URL;
    }

    public String effectivePsbUrl() {
        return StringUtils.hasText(psbUrl) ? psbUrl.trim() : DEFAULT_PSB_URL;
    }
}
