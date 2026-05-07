package org.sn.platform.system.kb.dto;

/**
 * 文件管理检索方式。
 * <p>
 * 用来描述命中检索结果后，页面或服务应该优先回到哪种原文组织形态，
 * 重点是提升文件管理视角下的可定位性和可阅读性。
 */
public enum FileRetrievalMode {
    /** 回到具体段落或片段，适合通用文本定位。 */
    SEGMENT_LOCATE("SEGMENT_LOCATE", "片段定位"),
    /** 回到章节、标题或目录结构，适合结构化文档。 */
    SECTION_NAVIGATION("SECTION_NAVIGATION", "章节导航"),
    /** 命中子块后优先回填父块上下文。 */
    PARENT_CONTEXT("PARENT_CONTEXT", "父级上下文");

    /** 面向接口和存储的稳定编码。 */
    private final String code;

    /** 面向页面展示和注释理解的中文名称。 */
    private final String name;

    FileRetrievalMode(String code, String name) {
        this.code = code;
        this.name = name;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }
}
