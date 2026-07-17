package com.word2sql.model;

/**
 * 任务状态枚举 - 有限状态机的状态定义
 * 每个状态对应一个Agent的执行阶段
 */
public enum TaskState {

    CREATED("已创建", "任务初始化完成，等待规划"),
    PLANNING("规划中", "任务规划Agent正在拆解需求"),
    DATA_QUERYING("数据查询中", "数据查询Agent正在执行SQL"),
    VISUALIZING("可视化生成中", "可视化Agent正在生成图表"),
    REPORT_GENERATING("报告生成中", "报告生成Agent正在撰写报告"),
    VALIDATING("校验中", "结果校验Agent正在验证"),
    COMPLETED("已完成", "所有流程执行完毕"),
    FAILED("失败", "任务执行失败"),
    ROLLBACK("回退中", "校验不通过，回退到对应节点");

    private final String displayName;
    private final String description;

    TaskState(String displayName, String description) {
        this.displayName = displayName;
        this.description = description;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDescription() {
        return description;
    }

    /**
     * 判断是否为终态
     */
    public boolean isTerminal() {
        return this == COMPLETED || this == FAILED;
    }

    /**
     * 判断是否为可回退状态
     */
    public boolean isRollbackable() {
        return this == DATA_QUERYING || this == VISUALIZING || this == REPORT_GENERATING;
    }
}
