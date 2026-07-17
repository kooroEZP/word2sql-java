package com.word2sql.orchestrator;

import com.word2sql.agent.*;
import com.word2sql.context.ContextManager;
import com.word2sql.fsm.TaskStateMachine;
import com.word2sql.model.*;
import com.word2sql.snapshot.TaskSnapshotService;
import com.word2sql.trace.TraceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Agent编排器 - 多Agent协作的核心调度器
 *
 * 基于有限状态机编排5个Agent的协作流程：
 * CREATED -> PLANNING -> DATA_QUERYING -> VISUALIZING -> REPORT_GENERATING -> VALIDATING -> COMPLETED
 *
 * 支持：
 * - 自动流转：状态机驱动Agent依次执行
 * - 失败重试：数据查询失败自动修正重试（最多3次）
 * - 回退修正：校验不通过时回退到对应Agent节点重新执行
 * - 快照恢复：每个节点保存快照，支持从快照恢复
 * - 全链路追踪：记录每个Agent的完整执行信息
 * - 异步执行：支持异步提交和同步等待
 */
@Service
public class AgentOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(AgentOrchestrator.class);

    private static final int MAX_VALIDATION_ROLLBACKS = 2;

    private final TaskStateMachine stateMachine;
    private final ContextManager contextManager;
    private final TaskSnapshotService snapshotService;
    private final TraceService traceService;

    private final PlanningAgent planningAgent;
    private final DataQueryAgent dataQueryAgent;
    private final VisualizationAgent visualizationAgent;
    private final ReportAgent reportAgent;
    private final ValidationAgent validationAgent;

    public AgentOrchestrator(TaskStateMachine stateMachine,
                             ContextManager contextManager,
                             TaskSnapshotService snapshotService,
                             TraceService traceService,
                             PlanningAgent planningAgent,
                             DataQueryAgent dataQueryAgent,
                             VisualizationAgent visualizationAgent,
                             ReportAgent reportAgent,
                             ValidationAgent validationAgent) {
        this.stateMachine = stateMachine;
        this.contextManager = contextManager;
        this.snapshotService = snapshotService;
        this.traceService = traceService;
        this.planningAgent = planningAgent;
        this.dataQueryAgent = dataQueryAgent;
        this.visualizationAgent = visualizationAgent;
        this.reportAgent = reportAgent;
        this.validationAgent = validationAgent;
    }

    /**
     * 同步执行完整的分析流程
     *
     * @param userRequest 用户的自然语言需求
     * @return 最终的任务上下文
     */
    public TaskContext execute(String userRequest) {
        // 1. 创建任务上下文
        TaskContext context = new TaskContext(userRequest);
        return executeWithContext(context);
    }

    /**
     * 使用预创建的上下文执行分析流程（用于异步场景保证taskId一致）
     */
    public TaskContext executeWithContext(TaskContext context) {
        contextManager.save(context);
        snapshotService.saveSnapshot(context, "TASK_CREATED");

        log.info("========== 任务开始 ==========");
        log.info("taskId={}, request={}", context.getTaskId(), context.getUserRequest());

        return runPipeline(context);
    }

    /**
     * 异步执行分析流程
     */
    @Async
    public CompletableFuture<TaskContext> executeAsync(String userRequest) {
        TaskContext context = execute(userRequest);
        return CompletableFuture.completedFuture(context);
    }

    /**
     * 从快照恢复并继续执行
     */
    public TaskContext resume(String taskId) {
        Optional<TaskContext> contextOpt = contextManager.load(taskId);
        if (contextOpt.isEmpty()) {
            throw new IllegalArgumentException("任务不存在: " + taskId);
        }

        TaskContext context = contextOpt.get();
        if (context.getCurrentState().isTerminal()) {
            throw new IllegalStateException("任务已结束，无法恢复: " + context.getCurrentState());
        }

        log.info("========== 任务恢复 ==========");
        log.info("taskId={}, state={}", taskId, context.getCurrentState());

        return runPipeline(context);
    }

    /**
     * 获取任务状态
     */
    public Optional<TaskContext> getTaskStatus(String taskId) {
        return contextManager.load(taskId);
    }

    /**
     * 核心编排流程 - 基于状态机驱动Agent执行
     */
    private TaskContext runPipeline(TaskContext context) {
        int validationRollbackCount = 0;

        while (!context.getCurrentState().isTerminal()) {
            TaskState currentState = context.getCurrentState();
            log.info("--- 当前状态: {} ---", currentState.getDisplayName());

            try {
                switch (currentState) {
                    case CREATED -> {
                        // 触发规划
                        stateMachine.fire(context, "START_PLANNING");
                        contextManager.save(context);
                    }

                    case PLANNING -> {
                        AgentResult result = executeAgent(planningAgent, context);
                        if (result.isSuccess()) {
                            stateMachine.fire(context, "PLAN_COMPLETE");
                        } else {
                            stateMachine.fire(context, "PLAN_FAILED");
                            context.addError("规划失败: " + result.getErrorMessage());
                        }
                        snapshotService.saveSnapshot(context, "PLANNING_DONE");
                        contextManager.save(context);
                    }

                    case DATA_QUERYING -> {
                        AgentResult result = executeAgent(dataQueryAgent, context);
                        if (result.isSuccess()) {
                            stateMachine.fire(context, "QUERY_COMPLETE");
                        } else {
                            // 检查是否有子任务失败
                            boolean anySuccess = context.getSubTasks().stream()
                                    .anyMatch(st -> "SUCCESS".equals(st.getStatus()));
                            if (anySuccess) {
                                // 部分成功，继续流程
                                stateMachine.fire(context, "QUERY_COMPLETE");
                                context.addError("部分查询失败，但继续流程");
                            } else {
                                stateMachine.fire(context, "QUERY_FAILED_FINAL");
                                context.addError("所有查询失败: " + result.getErrorMessage());
                            }
                        }
                        snapshotService.saveSnapshot(context, "DATA_QUERY_DONE");
                        contextManager.save(context);
                    }

                    case VISUALIZING -> {
                        AgentResult result = executeAgent(visualizationAgent, context);
                        if (result.isSuccess()) {
                            stateMachine.fire(context, "VISUALIZE_COMPLETE");
                        } else {
                            stateMachine.fire(context, "VISUALIZE_FAILED");
                            context.addError("可视化失败: " + result.getErrorMessage());
                        }
                        snapshotService.saveSnapshot(context, "VISUALIZE_DONE");
                        contextManager.save(context);
                    }

                    case REPORT_GENERATING -> {
                        AgentResult result = executeAgent(reportAgent, context);
                        if (result.isSuccess()) {
                            stateMachine.fire(context, "REPORT_COMPLETE");
                        } else {
                            stateMachine.fire(context, "REPORT_FAILED");
                            context.addError("报告生成失败: " + result.getErrorMessage());
                        }
                        snapshotService.saveSnapshot(context, "REPORT_DONE");
                        contextManager.save(context);
                    }

                    case VALIDATING -> {
                        AgentResult result = executeAgent(validationAgent, context);
                        if (result.isSuccess()) {
                            stateMachine.fire(context, "VALIDATION_PASSED");
                        } else {
                            // 校验不通过，判断是否回退
                            if (validationRollbackCount < MAX_VALIDATION_ROLLBACKS) {
                                validationRollbackCount++;
                                String rollbackTarget = context.getRollbackTargetAgent();
                                log.info("校验不通过，第{}次回退到: {}", validationRollbackCount, rollbackTarget);

                                stateMachine.rollback(context, rollbackTarget);
                                context.addError("校验不通过（第" + validationRollbackCount + "次回退）: " + context.getValidationMessage());
                            } else {
                                stateMachine.fire(context, "VALIDATION_FAILED_FINAL");
                                context.addError("校验最终失败（回退次数耗尽）");
                            }
                        }
                        snapshotService.saveSnapshot(context, "VALIDATION_DONE");
                        contextManager.save(context);
                    }

                    case ROLLBACK -> {
                        // ROLLBACK状态应该已经被处理了，这里不应该到达
                        log.warn("意外的ROLLBACK状态，强制回退到DATA_QUERYING");
                        stateMachine.fire(context, "ROLLBACK_TO_QUERY");
                        contextManager.save(context);
                    }

                    default -> {
                        log.error("未处理的状态: {}", currentState);
                        stateMachine.fire(context, "PLAN_FAILED");
                        contextManager.save(context);
                    }
                }
            } catch (IllegalStateException e) {
                log.error("状态转换异常: {}", e.getMessage());
                context.setCurrentState(TaskState.FAILED);
                context.addError("状态转换异常: " + e.getMessage());
                contextManager.save(context);
                break;
            } catch (Exception e) {
                log.error("Agent执行异常", e);
                context.setCurrentState(TaskState.FAILED);
                context.addError("执行异常: " + e.getMessage());
                contextManager.save(context);
                break;
            }
        }

        log.info("========== 任务结束 ==========");
        log.info("taskId={}, finalState={}", context.getTaskId(), context.getCurrentState());

        return context;
    }

    /**
     * 执行单个Agent并记录追踪信息
     */
    private AgentResult executeAgent(BaseAgent agent, TaskContext context) {
        TraceRecord trace = traceService.startTrace(context.getTaskId(), agent.getName(), context.getCurrentState());

        log.info("Agent开始执行: {}", agent.getName());

        try {
            AgentResult result = agent.execute(context);

            trace.setOutput(result.getData() != null ? result.getData().toString().substring(0,
                    Math.min(500, result.getData().toString().length())) : "");
            trace.setThinkingProcess(result.getThinkingProcess());
            trace.setExecutionTimeMs(result.getExecutionTimeMs());
            trace.setTokenUsage(result.getTokenUsage());
            trace.complete(result.isSuccess());

            if (!result.isSuccess()) {
                trace.setErrorMessage(result.getErrorMessage());
            }

            traceService.save(trace);

            log.info("Agent执行完成: {}, success={}, time={}ms",
                    agent.getName(), result.isSuccess(), result.getExecutionTimeMs());

            return result;
        } catch (Exception e) {
            trace.complete(false);
            trace.setErrorMessage(e.getMessage());
            traceService.save(trace);

            log.error("Agent执行异常: {}", agent.getName(), e);
            return AgentResult.failure(agent.getName(), "执行异常: " + e.getMessage());
        }
    }
}
