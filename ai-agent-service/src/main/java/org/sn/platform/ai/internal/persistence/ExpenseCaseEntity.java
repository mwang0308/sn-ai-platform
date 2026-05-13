package org.sn.platform.ai.internal.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "expense_case")
public class ExpenseCaseEntity {

    @Id
    @Column(name = "case_id", length = 64, nullable = false)
    private String caseId;

    @Column(name = "conversation_id", length = 64)
    private String conversationId;

    @Column(name = "user_id", length = 64)
    private String userId;

    @Column(name = "status", length = 32, nullable = false)
    private String status;

    @Column(name = "claimed_amount", precision = 12, scale = 2)
    private BigDecimal claimedAmount;

    @Column(name = "cost_center", length = 128)
    private String costCenter;

    @Column(name = "image_info", length = 4000)
    private String imageInfo;

    @Column(name = "expense_content", length = 2000)
    private String expenseContent;

    @Column(name = "invoice_provided")
    private Boolean invoiceProvided;

    @Column(name = "last_user_content", length = 2000)
    private String lastUserContent;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public String getCaseId() {
        return caseId;
    }

    public void setCaseId(String caseId) {
        this.caseId = caseId;
    }

    public String getConversationId() {
        return conversationId;
    }

    public void setConversationId(String conversationId) {
        this.conversationId = conversationId;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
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

    public BigDecimal getClaimedAmount() {
        return claimedAmount;
    }

    public void setClaimedAmount(BigDecimal claimedAmount) {
        this.claimedAmount = claimedAmount;
    }

    public Boolean getInvoiceProvided() {
        return invoiceProvided;
    }

    public void setInvoiceProvided(Boolean invoiceProvided) {
        this.invoiceProvided = invoiceProvided;
    }

    public String getCostCenter() {
        return costCenter;
    }

    public void setCostCenter(String costCenter) {
        this.costCenter = costCenter;
    }

    public String getImageInfo() {
        return imageInfo;
    }

    public void setImageInfo(String imageInfo) {
        this.imageInfo = imageInfo;
    }

    public String getExpenseContent() {
        return expenseContent;
    }

    public void setExpenseContent(String expenseContent) {
        this.expenseContent = expenseContent;
    }

    public String getLastUserContent() {
        return lastUserContent;
    }

    public void setLastUserContent(String lastUserContent) {
        this.lastUserContent = lastUserContent;
    }
}
