package com.word2sql.fsm;

import com.word2sql.model.TaskState;

/**
 * 状态转换定义 - 描述从一个状态到另一个状态的合法转换
 */
public class StateTransition {

    private final TaskState from;
    private final TaskState to;
    private final String event;
    private final String description;

    public StateTransition(TaskState from, TaskState to, String event, String description) {
        this.from = from;
        this.to = to;
        this.event = event;
        this.description = description;
    }

    public TaskState getFrom() { return from; }
    public TaskState getTo() { return to; }
    public String getEvent() { return event; }
    public String getDescription() { return description; }

    @Override
    public String toString() {
        return String.format("%s --[%s]--> %s (%s)", from, event, to, description);
    }
}
