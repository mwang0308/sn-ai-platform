package org.sn.platform.system.kb.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "kb_retrieval_strategy")
public class KbRetrievalStrategyEntity {

    @Id
    @Column(name = "strategy_code", length = 64, nullable = false)
    private String strategyCode;

    @Column(name = "name", length = 128, nullable = false)
    private String name;

    @Column(name = "scope_label", length = 128)
    private String scopeLabel;

    @Column(name = "scope_type", length = 32, nullable = false)
    private String scopeType;

    @Column(name = "scope_id", length = 64)
    private String scopeId;

    @Column(name = "recall_top_k")
    private Integer recallTopK;

    @Column(name = "candidate_top_k")
    private Integer candidateTopK;

    @Column(name = "rerank_top_n")
    private Integer rerankTopN;

    @Column(name = "similarity_threshold")
    private Double similarityThreshold;

    @Column(name = "enable_query_rewrite")
    private Boolean enableQueryRewrite;

    @Column(name = "enable_multi_query")
    private Boolean enableMultiQuery;

    @Column(name = "enable_rerank")
    private Boolean enableRerank;

    @Column(name = "enable_compress")
    private Boolean enableCompress;

    @Column(name = "description", length = 1024)
    private String description;

    @Column(name = "tags_json", columnDefinition = "TEXT")
    private String tagsJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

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

