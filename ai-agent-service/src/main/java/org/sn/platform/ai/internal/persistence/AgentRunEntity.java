package org.sn.platform.ai.internal.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "agent_run")
public class AgentRunEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", length = 64, nullable = false, unique = true)
    private String runId;

    @Column(name = "conversation_id", length = 64)
    private String conversationId;

    @Column(name = "user_id", length = 64)
    private String userId;

    @Column(name = "knowledge_base_id", length = 64)
    private String knowledgeBaseId;

    @Column(name = "trace_id", length = 64)
    private String traceId;

    @Column(name = "input_type", length = 32)
    private String inputType;

    @Column(name = "input_content", columnDefinition = "TEXT")
    private String inputContent;

    @Column(name = "intent", length = 32)
    private String intent;

    @Column(name = "next_action", length = 64)
    private String nextAction;

    @Column(name = "confidence")
    private Double confidence;

    @Column(name = "need_human")
    private Boolean needHuman;

    @Column(name = "message", columnDefinition = "TEXT")
    private String message;

    @Column(name = "follow_up_suggestion", columnDefinition = "TEXT")
    private String followUpSuggestion;

    @Column(name = "required_slots_json", columnDefinition = "TEXT")
    private String requiredSlotsJson;

    @Column(name = "request_json", columnDefinition = "TEXT")
    private String requestJson;

    @Column(name = "response_json", columnDefinition = "TEXT")
    private String responseJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getRunId() {
        return runId;
    }

    public void setRunId(String runId) {
        this.runId = runId;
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

    public String getKnowledgeBaseId() {
        return knowledgeBaseId;
    }

    public void setKnowledgeBaseId(String knowledgeBaseId) {
        this.knowledgeBaseId = knowledgeBaseId;
    }

    public String getTraceId() {
        return traceId;
    }

    public void setTraceId(String traceId) {
        this.traceId = traceId;
    }

    public String getInputType() {
        return inputType;
    }

    public void setInputType(String inputType) {
        this.inputType = inputType;
    }

    public String getInputContent() {
        return inputContent;
    }

    public void setInputContent(String inputContent) {
        this.inputContent = inputContent;
    }

    public String getIntent() {
        return intent;
    }

    public void setIntent(String intent) {
        this.intent = intent;
    }

    public String getNextAction() {
        return nextAction;
    }

    public void setNextAction(String nextAction) {
        this.nextAction = nextAction;
    }

    public Double getConfidence() {
        return confidence;
    }

    public void setConfidence(Double confidence) {
        this.confidence = confidence;
    }

    public Boolean getNeedHuman() {
        return needHuman;
    }

    public void setNeedHuman(Boolean needHuman) {
        this.needHuman = needHuman;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getFollowUpSuggestion() {
        return followUpSuggestion;
    }

    public void setFollowUpSuggestion(String followUpSuggestion) {
        this.followUpSuggestion = followUpSuggestion;
    }

    public String getRequiredSlotsJson() {
        return requiredSlotsJson;
    }

    public void setRequiredSlotsJson(String requiredSlotsJson) {
        this.requiredSlotsJson = requiredSlotsJson;
    }

    public String getRequestJson() {
        return requestJson;
    }

    public void setRequestJson(String requestJson) {
        this.requestJson = requestJson;
    }

    public String getResponseJson() {
        return responseJson;
    }

    public void setResponseJson(String responseJson) {
        this.responseJson = responseJson;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
