package com.word2sql.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 任务上下文 - 所有Agent共享的信息池
 * 贯穿整个多Agent协作流程，保证信息同步一致
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class TaskContext {

    private String taskId;
    private String userRequest;
    private TaskState currentState;
    private TaskState previousState;

    // 规划结果
    private List<SubTask> subTasks = new ArrayList<>();
    private String executionPlan;

    // 数据查询结果（按子任务ID索引）
    private Map<String, Object> queryResults = new LinkedHashMap<>();
    private Map<String, String> generatedSqls = new LinkedHashMap<>();

    // 可视化结果
    private Map<String, String> chartConfigs = new LinkedHashMap<>();

    // 报告结果
    private String report;

    // 校验结果
    private boolean validationPassed;
    private String validationMessage;
    private String rollbackTargetAgent;

    // 错误追踪
    private List<String> errors = new ArrayList<>();
    private Map<String, String> sqlErrors = new LinkedHashMap<>();

    // 元数据
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Map<String, Object> metadata = new HashMap<>();

    public TaskContext() {
        this.taskId = UUID.randomUUID().toString().replace("-", "");
        this.currentState = TaskState.CREATED;
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    public TaskContext(String userRequest) {
        this();
        this.userRequest = userRequest;
    }

    /**
     * 添加错误记录
     */
    public void addError(String error) {
        this.errors.add("[" + LocalDateTime.now() + "] " + error);
        this.updatedAt = LocalDateTime.now();
    }

    /**
     * 记录SQL执行错误（用于自修正）
     */
    public void addSqlError(String subTaskId, String error) {
        this.sqlErrors.put(subTaskId, error);
        this.updatedAt = LocalDateTime.now();
    }

    /**
     * 获取最近一次SQL错误（用于自修正提示）
     */
    public String getLastSqlError(String subTaskId) {
        return this.sqlErrors.getOrDefault(subTaskId, "");
    }

    // ===== Getters and Setters =====

    public String getTaskId() { return taskId; }
    public void setTaskId(String taskId) { this.taskId = taskId; }

    public String getUserRequest() { return userRequest; }
    public void setUserRequest(String userRequest) { this.userRequest = userRequest; }

    public TaskState getCurrentState() { return currentState; }
    public void setCurrentState(TaskState currentState) {
        this.previousState = this.currentState;
        this.currentState = currentState;
        this.updatedAt = LocalDateTime.now();
    }

    public TaskState getPreviousState() { return previousState; }
    public void setPreviousState(TaskState previousState) { this.previousState = previousState; }

    public List<SubTask> getSubTasks() { return subTasks; }
    public void setSubTasks(List<SubTask> subTasks) { this.subTasks = subTasks; }

    public String getExecutionPlan() { return executionPlan; }
    public void setExecutionPlan(String executionPlan) { this.executionPlan = executionPlan; }

    public Map<String, Object> getQueryResults() { return queryResults; }
    public void setQueryResults(Map<String, Object> queryResults) { this.queryResults = queryResults; }

    public Map<String, String> getGeneratedSqls() { return generatedSqls; }
    public void setGeneratedSqls(Map<String, String> generatedSqls) { this.generatedSqls = generatedSqls; }

    public Map<String, String> getChartConfigs() { return chartConfigs; }
    public void setChartConfigs(Map<String, String> chartConfigs) { this.chartConfigs = chartConfigs; }

    public String getReport() { return report; }
    public void setReport(String report) { this.report = report; }

    public boolean isValidationPassed() { return validationPassed; }
    public void setValidationPassed(boolean validationPassed) { this.validationPassed = validationPassed; }

    public String getValidationMessage() { return validationMessage; }
    public void setValidationMessage(String validationMessage) { this.validationMessage = validationMessage; }

    public String getRollbackTargetAgent() { return rollbackTargetAgent; }
    public void setRollbackTargetAgent(String rollbackTargetAgent) { this.rollbackTargetAgent = rollbackTargetAgent; }

    public List<String> getErrors() { return errors; }
    public void setErrors(List<String> errors) { this.errors = errors; }

    public Map<String, String> getSqlErrors() { return sqlErrors; }
    public void setSqlErrors(Map<String, String> sqlErrors) { this.sqlErrors = sqlErrors; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    public Map<String, Object> getMetadata() { return metadata; }
    public void setMetadata(Map<String, Object> metadata) { this.metadata = metadata; }
}
