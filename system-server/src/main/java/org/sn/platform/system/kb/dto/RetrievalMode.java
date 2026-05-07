package org.sn.platform.system.kb.dto;

/**
 * 检索策略的主检索方式。
 * <p>
 * 这一层描述的是问答或文件检索在执行时采用哪类召回入口，
 * 与“文档如何分片”是两套不同维度的配置。
 */
public enum RetrievalMode {
    /** 以摘要作为召回入口。 */
    SUMMARY_INDEX("SUMMARY_INDEX", "摘要索引"),
    /** 以父子索引结构作为召回入口。 */
    PARENT_CHILD_INDEX("PARENT_CHILD_INDEX", "父子索引"),
    /** 以假设性问题作为召回入口。 */
    HYPOTHETICAL_QUESTION_INDEX("HYPOTHETICAL_QUESTION_INDEX", "假设性问题索引"),
    /** 以元数据标签和关键词作为召回入口。 */
    METADATA_INDEX("METADATA_INDEX", "元数据索引"),
    /** 混合多种检索手段执行召回。 */
    HYBRID("HYBRID", "混合检索"),
    /** 面向文件管理场景的检索方式。 */
    FILE_MANAGER("FILE_MANAGER", "文件管理检索");

    /** 面向接口和存储的稳定编码。 */
    private final String code;

    /** 面向页面展示和注释理解的中文名称。 */
    private final String name;

    RetrievalMode(String code, String name) {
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
