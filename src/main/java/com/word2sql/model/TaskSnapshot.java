package com.word2sql.model;

import java.time.LocalDateTime;

/**
 * 任务快照 - 用于任务持久化、重试、回退
 * 每个状态转换节点自动保存快照
 */
public class TaskSnapshot {

    private String snapshotId;
    private String taskId;
    private TaskState state;
    private TaskContext contextSnapshot;
    private String triggerEvent;
    private long sequenceNumber;
    private LocalDateTime createdAt;

    public TaskSnapshot() {
        this.createdAt = LocalDateTime.now();
    }

    public TaskSnapshot(String taskId, TaskState state, TaskContext contextSnapshot, String triggerEvent, long sequenceNumber) {
        this();
        this.snapshotId = taskId + "_snap_" + sequenceNumber;
        this.taskId = taskId;
        this.state = state;
        this.contextSnapshot = contextSnapshot;
        this.triggerEvent = triggerEvent;
        this.sequenceNumber = sequenceNumber;
    }

    // ===== Getters and Setters =====

    public String getSnapshotId() { return snapshotId; }
    public void setSnapshotId(String snapshotId) { this.snapshotId = snapshotId; }

    public String getTaskId() { return taskId; }
    public void setTaskId(String taskId) { this.taskId = taskId; }

    public TaskState getState() { return state; }
    public void setState(TaskState state) { this.state = state; }

    public TaskContext getContextSnapshot() { return contextSnapshot; }
    public void setContextSnapshot(TaskContext contextSnapshot) { this.contextSnapshot = contextSnapshot; }

    public String getTriggerEvent() { return triggerEvent; }
    public void setTriggerEvent(String triggerEvent) { this.triggerEvent = triggerEvent; }

    public long getSequenceNumber() { return sequenceNumber; }
    public void setSequenceNumber(long sequenceNumber) { this.sequenceNumber = sequenceNumber; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
