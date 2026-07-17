package com.word2sql.fsm;

import com.word2sql.model.TaskContext;
import com.word2sql.model.TaskState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 基于有限状态机的多Agent编排器
 *
 * 定义任务状态、流转规则、失败回退机制：
 * CREATED -> PLANNING -> DATA_QUERYING -> VISUALIZING -> REPORT_GENERATING -> VALIDATING -> COMPLETED
 * 任何阶段失败可回退到对应节点修正
 *
 * 回退规则：
 * - VALIDATING失败 -> 根据校验结果回退到 DATA_QUERYING / VISUALIZING / REPORT_GENERATING
 * - DATA_QUERYING失败 -> 自动重试（最多3次），超限则 FAILED
 * - VISUALIZING/REPORT_GENERATING 失败 -> 重试1次后 FAILED
 */
@Component
public class TaskStateMachine {

    private static final Logger log = LoggerFactory.getLogger(TaskStateMachine.class);

    // 合法的转换规则表
    private final Map<String, StateTransition> transitions = new LinkedHashMap<>();

    // 回退目标映射
    private static final Map<String, TaskState> ROLLBACK_TARGETS = Map.of(
            "DATA_QUERY", TaskState.DATA_QUERYING,
            "VISUALIZATION", TaskState.VISUALIZING,
            "REPORT", TaskState.REPORT_GENERATING
    );

    public TaskStateMachine() {
        registerTransitions();
    }

    /**
     * 注册所有合法的状态转换
     */
    private void registerTransitions() {
        // 正常流程
        register(TaskState.CREATED, TaskState.PLANNING, "START_PLANNING", "开始任务规划");
        register(TaskState.PLANNING, TaskState.DATA_QUERYING, "PLAN_COMPLETE", "规划完成，开始数据查询");
        register(TaskState.DATA_QUERYING, TaskState.VISUALIZING, "QUERY_COMPLETE", "查询完成，开始可视化");
        register(TaskState.VISUALIZING, TaskState.REPORT_GENERATING, "VISUALIZE_COMPLETE", "可视化完成，开始生成报告");
        register(TaskState.REPORT_GENERATING, TaskState.VALIDATING, "REPORT_COMPLETE", "报告完成，开始校验");
        register(TaskState.VALIDATING, TaskState.COMPLETED, "VALIDATION_PASSED", "校验通过，任务完成");

        // 失败转换
        register(TaskState.PLANNING, TaskState.FAILED, "PLAN_FAILED", "规划失败");
        register(TaskState.DATA_QUERYING, TaskState.FAILED, "QUERY_FAILED_FINAL", "查询最终失败（重试耗尽）");
        register(TaskState.VISUALIZING, TaskState.FAILED, "VISUALIZE_FAILED", "可视化失败");
        register(TaskState.REPORT_GENERATING, TaskState.FAILED, "REPORT_FAILED", "报告生成失败");
        register(TaskState.VALIDATING, TaskState.FAILED, "VALIDATION_FAILED_FINAL", "校验最终失败");

        // 回退转换
        register(TaskState.VALIDATING, TaskState.ROLLBACK, "VALIDATION_REJECTED", "校验不通过，触发回退");
        register(TaskState.ROLLBACK, TaskState.DATA_QUERYING, "ROLLBACK_TO_QUERY", "回退到数据查询阶段");
        register(TaskState.ROLLBACK, TaskState.VISUALIZING, "ROLLBACK_TO_VISUALIZE", "回退到可视化阶段");
        register(TaskState.ROLLBACK, TaskState.REPORT_GENERATING, "ROLLBACK_TO_REPORT", "回退到报告生成阶段");
        register(TaskState.ROLLBACK, TaskState.PLANNING, "ROLLBACK_TO_PLAN", "回退到重新规划");

        // 重试转换（同状态自循环）
        register(TaskState.DATA_QUERYING, TaskState.DATA_QUERYING, "QUERY_RETRY", "查询失败，自动重试");
    }

    private void register(TaskState from, TaskState to, String event, String description) {
        String key = from.name() + ":" + event;
        transitions.put(key, new StateTransition(from, to, event, description));
    }

    /**
     * 尝试执行状态转换
     *
     * @param context 当前任务上下文
     * @param event   触发事件
     * @return 转换后的新状态
     * @throws IllegalStateException 如果转换不合法
     */
    public TaskState fire(TaskContext context, String event) {
        TaskState currentState = context.getCurrentState();
        String key = currentState.name() + ":" + event;

        StateTransition transition = transitions.get(key);
        if (transition == null) {
            throw new IllegalStateException(
                    String.format("非法状态转换: 当前状态=%s, 事件=%s", currentState, event));
        }

        TaskState newState = transition.getTo();
        log.info("状态转换: {} --[{}]--> {} | {}", currentState, event, newState, transition.getDescription());

        context.setCurrentState(newState);
        return newState;
    }

    /**
     * 触发回退到指定Agent阶段
     *
     * @param context       任务上下文
     * @param rollbackTarget 回退目标标识 (DATA_QUERY / VISUALIZATION / REPORT)
     * @return 回退后的状态
     */
    public TaskState rollback(TaskContext context, String rollbackTarget) {
        // 先进入ROLLBACK状态
        fire(context, "VALIDATION_REJECTED");

        TaskState targetState = ROLLBACK_TARGETS.get(rollbackTarget);
        if (targetState == null) {
            log.warn("未知的回退目标: {}, 默认回退到DATA_QUERYING", rollbackTarget);
            targetState = TaskState.DATA_QUERYING;
        }

        // 根据目标状态选择回退事件
        String rollbackEvent = switch (targetState) {
            case DATA_QUERYING -> "ROLLBACK_TO_QUERY";
            case VISUALIZING -> "ROLLBACK_TO_VISUALIZE";
            case REPORT_GENERATING -> "ROLLBACK_TO_REPORT";
            case PLANNING -> "ROLLBACK_TO_PLAN";
            default -> "ROLLBACK_TO_QUERY";
        };

        return fire(context, rollbackEvent);
    }

    /**
     * 检查指定的状态转换是否合法
     */
    public boolean canTransit(TaskState currentState, String event) {
        String key = currentState.name() + ":" + event;
        return transitions.containsKey(key);
    }

    /**
     * 获取当前状态可触发的所有事件
     */
    public List<String> getAvailableEvents(TaskState currentState) {
        List<String> events = new ArrayList<>();
        for (Map.Entry<String, StateTransition> entry : transitions.entrySet()) {
            if (entry.getValue().getFrom() == currentState) {
                events.add(entry.getValue().getEvent());
            }
        }
        return events;
    }

    /**
     * 获取所有转换规则（用于调试和展示）
     */
    public List<StateTransition> getAllTransitions() {
        return new ArrayList<>(transitions.values());
    }
}
