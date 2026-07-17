package com.word2sql.agent;

import com.word2sql.model.AgentResult;
import com.word2sql.model.TaskContext;

/**
 * Agent基础接口 - 所有Agent的统一抽象
 */
public interface BaseAgent {

    /**
     * Agent名称
     */
    String getName();

    /**
     * 执行Agent逻辑
     *
     * @param context 共享任务上下文
     * @return 执行结果
     */
    AgentResult execute(TaskContext context);
}
