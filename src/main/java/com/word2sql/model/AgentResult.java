package com.word2sql.model;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Agent执行结果 - 统一的Agent输出封装
 */
public class AgentResult {

    private boolean success;
    private String agentName;
    private Object data;
    private String errorMessage;
    private long executionTimeMs;
    private int tokenUsage;
    private String thinkingProcess;
    private LocalDateTime timestamp;

    public AgentResult() {
        this.timestamp = LocalDateTime.now();
    }

    public static AgentResult success(String agentName, Object data) {
        AgentResult result = new AgentResult();
        result.success = true;
        result.agentName = agentName;
        result.data = data;
        return result;
    }

    public static AgentResult failure(String agentName, String errorMessage) {
        AgentResult result = new AgentResult();
        result.success = false;
        result.agentName = agentName;
        result.errorMessage = errorMessage;
        return result;
    }

    public AgentResult withExecutionTime(long ms) {
        this.executionTimeMs = ms;
        return this;
    }

    public AgentResult withTokenUsage(int tokens) {
        this.tokenUsage = tokens;
        return this;
    }

    public AgentResult withThinkingProcess(String thinking) {
        this.thinkingProcess = thinking;
        return this;
    }

    // ===== Getters and Setters =====

    public boolean isSuccess() { return success; }
    public void setSuccess(boolean success) { this.success = success; }

    public String getAgentName() { return agentName; }
    public void setAgentName(String agentName) { this.agentName = agentName; }

    public Object getData() { return data; }
    public void setData(Object data) { this.data = data; }

    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }

    public long getExecutionTimeMs() { return executionTimeMs; }
    public void setExecutionTimeMs(long executionTimeMs) { this.executionTimeMs = executionTimeMs; }

    public int getTokenUsage() { return tokenUsage; }
    public void setTokenUsage(int tokenUsage) { this.tokenUsage = tokenUsage; }

    public String getThinkingProcess() { return thinkingProcess; }
    public void setThinkingProcess(String thinkingProcess) { this.thinkingProcess = thinkingProcess; }

    public LocalDateTime getTimestamp() { return timestamp; }
    public void setTimestamp(LocalDateTime timestamp) { this.timestamp = timestamp; }
}
