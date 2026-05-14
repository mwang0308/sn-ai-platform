package org.sn.platform.ai.internal.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "expense_case")
public class ExpenseCaseEntity implements Serializable {

    private static final long serialVersionUID = 1L;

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

    @Column(name = "expense_type", length = 64)
    private String expenseType;

    @Column(name = "expense_type_name", length = 128)
    private String expenseTypeName;

    @Column(name = "company_code", length = 64)
    private String companyCode;

    @Column(name = "company_name", length = 128)
    private String companyName;

    @Column(name = "cost_center", length = 128)
    private String costCenter;

    @Column(name = "cost_center_name", length = 128)
    private String costCenterName;

    @Column(name = "profit_center", length = 128)
    private String profitCenter;

    @Column(name = "profit_center_name", length = 128)
    private String profitCenterName;

    @Column(name = "image_info", length = 4000)
    private String imageInfo;

    @Column(name = "selected_image_id", length = 128)
    private String selectedImageId;

    @Column(name = "application_id", length = 128)
    private String applicationId;

    @Column(name = "expense_content", length = 2000)
    private String expenseContent;

    @Column(name = "invoice_provided")
    private Boolean invoiceProvided;

    @Column(name = "amount_confirmed")
    private Boolean amountConfirmed;

    @Column(name = "current_step", length = 64)
    private String currentStep;

    @Column(name = "workflow_payload_json", columnDefinition = "TEXT")
    private String workflowPayloadJson;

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

    public String getExpenseType() {
        return expenseType;
    }

    public void setExpenseType(String expenseType) {
        this.expenseType = expenseType;
    }

    public String getExpenseTypeName() {
        return expenseTypeName;
    }

    public void setExpenseTypeName(String expenseTypeName) {
        this.expenseTypeName = expenseTypeName;
    }

    public String getCompanyCode() {
        return companyCode;
    }

    public void setCompanyCode(String companyCode) {
        this.companyCode = companyCode;
    }

    public String getCompanyName() {
        return companyName;
    }

    public void setCompanyName(String companyName) {
        this.companyName = companyName;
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

    public String getCostCenterName() {
        return costCenterName;
    }

    public void setCostCenterName(String costCenterName) {
        this.costCenterName = costCenterName;
    }

    public String getProfitCenter() {
        return profitCenter;
    }

    public void setProfitCenter(String profitCenter) {
        this.profitCenter = profitCenter;
    }

    public String getProfitCenterName() {
        return profitCenterName;
    }

    public void setProfitCenterName(String profitCenterName) {
        this.profitCenterName = profitCenterName;
    }

    public String getImageInfo() {
        return imageInfo;
    }

    public void setImageInfo(String imageInfo) {
        this.imageInfo = imageInfo;
    }

    public String getSelectedImageId() {
        return selectedImageId;
    }

    public void setSelectedImageId(String selectedImageId) {
        this.selectedImageId = selectedImageId;
    }

    public String getApplicationId() {
        return applicationId;
    }

    public void setApplicationId(String applicationId) {
        this.applicationId = applicationId;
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

    public Boolean getAmountConfirmed() {
        return amountConfirmed;
    }

    public void setAmountConfirmed(Boolean amountConfirmed) {
        this.amountConfirmed = amountConfirmed;
    }

    public String getCurrentStep() {
        return currentStep;
    }

    public void setCurrentStep(String currentStep) {
        this.currentStep = currentStep;
    }

    public String getWorkflowPayloadJson() {
        return workflowPayloadJson;
    }

    public void setWorkflowPayloadJson(String workflowPayloadJson) {
        this.workflowPayloadJson = workflowPayloadJson;
    }
}
