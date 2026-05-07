package org.sn.platform.system.kb.dto;

/**
 * 前索引生成方式。
 * <p>
 * 该枚举保留给现有链路兼容使用，对应“分片之后如何构造前索引”。
 */
public enum ChunkRuleType {
    /** 生成摘要后再参与召回。 */
    SUMMARY("SUMMARY", "摘要索引"),
    /** 生成父子块索引结构参与召回。 */
    PARENT_CHILD("PARENT_CHILD", "父子索引"),
    /** 为片段生成假设性问题后参与召回。 */
    HYPOTHETICAL_QUESTION("HYPOTHETICAL_QUESTION", "假设性问题索引"),
    /** 基于元数据标签和关键词参与召回。 */
    METADATA("METADATA", "元数据索引");

    /** 面向接口和存储的稳定编码。 */
    private final String code;

    /** 面向页面展示和注释理解的中文名称。 */
    private final String name;

    ChunkRuleType(String code, String name) {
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
