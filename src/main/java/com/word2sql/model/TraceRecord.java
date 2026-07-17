package com.word2sql.model;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 链路追踪记录 - 记录每个Agent的完整执行信息
 */
public class TraceRecord {

    private String traceId;
    private String taskId;
    private String agentName;
    private TaskState state;
    private String input;
    private String output;
    private String thinkingProcess;
    private boolean success;
    private String errorMessage;
    private long executionTimeMs;
    private int tokenUsage;
    private int retryCount;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Map<String, Object> extra;

    public TraceRecord() {
        this.startTime = LocalDateTime.now();
    }

    public void complete(boolean success) {
        this.endTime = LocalDateTime.now();
        this.success = success;
        if (this.startTime != null && this.endTime != null) {
            this.executionTimeMs = java.time.Duration.between(this.startTime, this.endTime).toMillis();
        }
    }

    // ===== Getters and Setters =====

    public String getTraceId() { return traceId; }
    public void setTraceId(String traceId) { this.traceId = traceId; }

    public String getTaskId() { return taskId; }
    public void setTaskId(String taskId) { this.taskId = taskId; }

    public String getAgentName() { return agentName; }
    public void setAgentName(String agentName) { this.agentName = agentName; }

    public TaskState getState() { return state; }
    public void setState(TaskState state) { this.state = state; }

    public String getInput() { return input; }
    public void setInput(String input) { this.input = input; }

    public String getOutput() { return output; }
    public void setOutput(String output) { this.output = output; }

    public String getThinkingProcess() { return thinkingProcess; }
    public void setThinkingProcess(String thinkingProcess) { this.thinkingProcess = thinkingProcess; }

    public boolean isSuccess() { return success; }
    public void setSuccess(boolean success) { this.success = success; }

    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }

    public long getExecutionTimeMs() { return executionTimeMs; }
    public void setExecutionTimeMs(long executionTimeMs) { this.executionTimeMs = executionTimeMs; }

    public int getTokenUsage() { return tokenUsage; }
    public void setTokenUsage(int tokenUsage) { this.tokenUsage = tokenUsage; }

    public int getRetryCount() { return retryCount; }
    public void setRetryCount(int retryCount) { this.retryCount = retryCount; }

    public LocalDateTime getStartTime() { return startTime; }
    public void setStartTime(LocalDateTime startTime) { this.startTime = startTime; }

    public LocalDateTime getEndTime() { return endTime; }
    public void setEndTime(LocalDateTime endTime) { this.endTime = endTime; }

    public Map<String, Object> getExtra() { return extra; }
    public void setExtra(Map<String, Object> extra) { this.extra = extra; }
}
