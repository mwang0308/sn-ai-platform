package org.sn.platform.system.kb.dto;

/**
 * 文档分片方式。
 * <p>
 * 这一层解决的是“原文如何切开并管理”，服务于文件管理、原文定位和后续前索引生成，
 * 不等同于向量检索阶段使用的前索引方式。
 */
public enum ChunkingMode {
    /** 按句子切分，适合问答型文本、FAQ、制度说明。 */
    SENTENCE("SENTENCE", "按句子"),
    /** 按固定大小切分，适合通用场景和快速建库。 */
    SIZE("SIZE", "按大小"),
    /** 递归切分，通常先按段落再按句子收敛。 */
    RECURSIVE("RECURSIVE", "按递归"),
    /** 按标题、章节、条款等文档结构切分。 */
    DOCUMENT_STRUCTURE("DOCUMENT_STRUCTURE", "按文档结构"),
    /** 按指定分隔符切分，例如换行、双换行、自定义标记。 */
    DELIMITER("DELIMITER", "按分隔符"),
    /** 父子分片，保留父块上下文并拆出子块。 */
    PARENT_CHILD("PARENT_CHILD", "按父子关系");

    /** 面向接口和存储的稳定编码。 */
    private final String code;

    /** 面向页面展示和注释理解的中文名称。 */
    private final String name;

    ChunkingMode(String code, String name) {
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
