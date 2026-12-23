package com.khankiddo.learning.reading.parser;

import java.io.InputStream;
import java.util.Set;

/**
 * 阅读文档解析扩展点（OCP）：新增格式只需实现本接口并注册为 Spring Bean，并在配置允许列表放开扩展名。
 */
public interface ReadingDocumentParser {

    String format();

    Set<String> supportedExtensions();

    ParsedReadingDocument parse(InputStream inputStream, String filename);
}
