package org.sn.platform.system.kb.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "kb_chunk")
public class KbChunkEntity {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "document_id", length = 64)
    private String documentId;

    @Column(name = "directory_id", length = 64)
    private String directoryId;

    @Column(name = "chunk_text")
    private String chunkText;

    @Column(name = "page_no")
    private Integer pageNo;

    @Column(name = "chunk_rule_type", length = 32)
    private String chunkRuleType;

    @Column(name = "chunk_role", length = 32)
    private String chunkRole;

    @Column(name = "parent_chunk_id", length = 64)
    private String parentChunkId;

    @Column(name = "chunk_order")
    private Integer chunkOrder;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "is_deleted", nullable = false)
    private boolean deleted;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getDocumentId() {
        return documentId;
    }

    public void setDocumentId(String documentId) {
        this.documentId = documentId;
    }

    public String getDirectoryId() {
        return directoryId;
    }

    public void setDirectoryId(String directoryId) {
        this.directoryId = directoryId;
    }

    public String getChunkText() {
        return chunkText;
    }

    public void setChunkText(String chunkText) {
        this.chunkText = chunkText;
    }

    public Integer getPageNo() {
        return pageNo;
    }

    public void setPageNo(Integer pageNo) {
        this.pageNo = pageNo;
    }

    public String getChunkRuleType() {
        return chunkRuleType;
    }

    public void setChunkRuleType(String chunkRuleType) {
        this.chunkRuleType = chunkRuleType;
    }

    public String getChunkRole() {
        return chunkRole;
    }

    public void setChunkRole(String chunkRole) {
        this.chunkRole = chunkRole;
    }

    public String getParentChunkId() {
        return parentChunkId;
    }

    public void setParentChunkId(String parentChunkId) {
        this.parentChunkId = parentChunkId;
    }

    public Integer getChunkOrder() {
        return chunkOrder;
    }

    public void setChunkOrder(Integer chunkOrder) {
        this.chunkOrder = chunkOrder;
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

    public boolean isDeleted() {
        return deleted;
    }

    public void setDeleted(boolean deleted) {
        this.deleted = deleted;
    }
}
