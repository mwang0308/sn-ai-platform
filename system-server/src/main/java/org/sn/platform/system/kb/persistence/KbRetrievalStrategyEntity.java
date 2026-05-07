package org.sn.platform.system.kb.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * 检索策略实体。
 * <p>
 * 对应表：kb_retrieval_strategy
 * <p>
 * 用来保存后台配置的查询阶段检索策略，包括主检索方式、文件管理检索方式、
 * 召回阈值、重排开关以及作用域信息。
 */
@Entity
@Table(name = "kb_retrieval_strategy")
public class KbRetrievalStrategyEntity {

    /** 策略编码，主键。 */
    @Id
    @Column(name = "strategy_code", length = 64, nullable = false)
    private String strategyCode;

    /** 策略名称。 */
    @Column(name = "name", length = 128, nullable = false)
    private String name;

    /** 主检索方式，例如 HYBRID、SUMMARY_INDEX。 */
    @Column(name = "retrieval_mode", length = 64)
    private String retrievalMode;

    /** 文件管理检索方式，仅文件管理类检索策略使用。 */
    @Column(name = "file_retrieval_mode", length = 64)
    private String fileRetrievalMode;

    /** 作用域展示文案。 */
    @Column(name = "scope_label", length = 128)
    private String scopeLabel;

    /** 作用域类型。 */
    @Column(name = "scope_type", length = 32, nullable = false)
    private String scopeType;

    /** 作用域ID。 */
    @Column(name = "scope_id", length = 64)
    private String scopeId;

    /** 首轮召回数量。 */
    @Column(name = "recall_top_k")
    private Integer recallTopK;

    /** 候选集数量。 */
    @Column(name = "candidate_top_k")
    private Integer candidateTopK;

    /** 重排后保留数量。 */
    @Column(name = "rerank_top_n")
    private Integer rerankTopN;

    /** 相似度阈值。 */
    @Column(name = "similarity_threshold")
    private Double similarityThreshold;

    /** 是否启用查询改写。 */
    @Column(name = "enable_query_rewrite")
    private Boolean enableQueryRewrite;

    /** 是否启用多查询扩展。 */
    @Column(name = "enable_multi_query")
    private Boolean enableMultiQuery;

    /** 是否启用重排。 */
    @Column(name = "enable_rerank")
    private Boolean enableRerank;

    /** 是否启用上下文压缩。 */
    @Column(name = "enable_compress")
    private Boolean enableCompress;

    /** 策略说明。 */
    @Column(name = "description", length = 1024)
    private String description;

    /** 标签 JSON。 */
    @Column(name = "tags_json", columnDefinition = "TEXT")
    private String tagsJson;

    /** 创建时间。 */
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** 更新时间。 */
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public String getStrategyCode() {
        return strategyCode;
    }

    public void setStrategyCode(String strategyCode) {
        this.strategyCode = strategyCode;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getRetrievalMode() {
        return retrievalMode;
    }

    public void setRetrievalMode(String retrievalMode) {
        this.retrievalMode = retrievalMode;
    }

    public String getFileRetrievalMode() {
        return fileRetrievalMode;
    }

    public void setFileRetrievalMode(String fileRetrievalMode) {
        this.fileRetrievalMode = fileRetrievalMode;
    }

    public String getScopeLabel() {
        return scopeLabel;
    }

    public void setScopeLabel(String scopeLabel) {
        this.scopeLabel = scopeLabel;
    }

    public String getScopeType() {
        return scopeType;
    }

    public void setScopeType(String scopeType) {
        this.scopeType = scopeType;
    }

    public String getScopeId() {
        return scopeId;
    }

    public void setScopeId(String scopeId) {
        this.scopeId = scopeId;
    }

    public Integer getRecallTopK() {
        return recallTopK;
    }

    public void setRecallTopK(Integer recallTopK) {
        this.recallTopK = recallTopK;
    }

    public Integer getCandidateTopK() {
        return candidateTopK;
    }

    public void setCandidateTopK(Integer candidateTopK) {
        this.candidateTopK = candidateTopK;
    }

    public Integer getRerankTopN() {
        return rerankTopN;
    }

    public void setRerankTopN(Integer rerankTopN) {
        this.rerankTopN = rerankTopN;
    }

    public Double getSimilarityThreshold() {
        return similarityThreshold;
    }

    public void setSimilarityThreshold(Double similarityThreshold) {
        this.similarityThreshold = similarityThreshold;
    }

    public Boolean getEnableQueryRewrite() {
        return enableQueryRewrite;
    }

    public void setEnableQueryRewrite(Boolean enableQueryRewrite) {
        this.enableQueryRewrite = enableQueryRewrite;
    }

    public Boolean getEnableMultiQuery() {
        return enableMultiQuery;
    }

    public void setEnableMultiQuery(Boolean enableMultiQuery) {
        this.enableMultiQuery = enableMultiQuery;
    }

    public Boolean getEnableRerank() {
        return enableRerank;
    }

    public void setEnableRerank(Boolean enableRerank) {
        this.enableRerank = enableRerank;
    }

    public Boolean getEnableCompress() {
        return enableCompress;
    }

    public void setEnableCompress(Boolean enableCompress) {
        this.enableCompress = enableCompress;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getTagsJson() {
        return tagsJson;
    }

    public void setTagsJson(String tagsJson) {
        this.tagsJson = tagsJson;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
