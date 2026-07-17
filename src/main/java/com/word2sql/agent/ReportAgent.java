package com.word2sql.agent;

import com.word2sql.model.AgentResult;
import com.word2sql.model.SubTask;
import com.word2sql.model.TaskContext;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 报告生成Agent
 *
 * 职责：基于查询数据和图表配置，输出结构化的文字分析报告
 *
 * 报告结构：
 * 1. 概述摘要
 * 2. 各维度详细分析
 * 3. 关键发现与洞察
 * 4. 建议与结论
 */
@Component
public class ReportAgent implements BaseAgent {

    private static final Logger log = LoggerFactory.getLogger(ReportAgent.class);

    private final ChatLanguageModel chatModel;

    private static final String SYSTEM_PROMPT = """
            你是一个专业的数据分析师和报告撰写专家。你的任务是基于给定的数据分析结果，撰写一份结构清晰、洞察深入的数据分析报告。

            报告要求：
            1. 使用Markdown格式输出
            2. 结构包含：概述摘要、详细分析、关键发现、建议结论
            3. 数据引用准确，分析有深度
            4. 语言专业但易懂，适合非技术人员阅读
            5. 突出关键数据点和异常值
            6. 给出可操作的业务建议
            7. 适当使用表格展示关键数据
            8. 每个图表对应的分析要有解读和洞察

            输出格式：直接输出Markdown格式的报告内容。
            """;

    public ReportAgent(ChatLanguageModel chatModel) {
        this.chatModel = chatModel;
    }

    @Override
    public String getName() {
        return "ReportAgent";
    }

    @Override
    public AgentResult execute(TaskContext context) {
        long startTime = System.currentTimeMillis();

        log.info("报告生成Agent开始执行, taskId={}", context.getTaskId());

        try {
            // 构建报告生成的输入数据
            String reportInput = buildReportInput(context);

            SystemMessage sys = SystemMessage.from(SYSTEM_PROMPT);
            UserMessage user = UserMessage.from(reportInput);

            Response<AiMessage> response = chatModel.generate(List.of(sys, user));
            String report = response.content().text();

            context.setReport(report);

            long elapsed = System.currentTimeMillis() - startTime;
            log.info("报告生成完成, 报告长度={}字符, 耗时{}ms", report.length(), elapsed);

            return AgentResult.success(getName(), report)
                    .withExecutionTime(elapsed)
                    .withThinkingProcess("基于查询结果和图表数据生成分析报告");

        } catch (Exception e) {
            long elapsed = System.currentTimeMillis() - startTime;
            log.error("报告生成Agent执行异常", e);
            return AgentResult.failure(getName(), "报告生成异常: " + e.getMessage())
                    .withExecutionTime(elapsed);
        }
    }

    /**
     * 构建报告生成的输入数据描述
     */
    private String buildReportInput(TaskContext context) {
        StringBuilder sb = new StringBuilder();

        sb.append("# 用户需求\n");
        sb.append(context.getUserRequest()).append("\n\n");

        sb.append("# 执行计划\n");
        sb.append(context.getExecutionPlan()).append("\n\n");

        sb.append("# 查询结果数据\n\n");

        for (SubTask subTask : context.getSubTasks()) {
            String subTaskId = subTask.getId();
            Object queryResult = context.getQueryResults().get(subTaskId);

            sb.append(String.format("## %s\n", subTask.getDescription()));
            sb.append(String.format("查询问题: %s\n\n", subTask.getNaturalLanguageQuery()));

            if (queryResult instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> result = (Map<String, Object>) queryResult;

                sb.append(String.format("SQL: `%s`\n\n", result.getOrDefault("sql", "")));
                sb.append(String.format("返回行数: %s\n\n", result.getOrDefault("rowCount", 0)));

                // 展示数据（限制展示量）
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> data = (List<Map<String, Object>>) result.get("data");
                if (data != null && !data.isEmpty()) {
                    sb.append("数据:\n");
                    int limit = Math.min(20, data.size());
                    for (int i = 0; i < limit; i++) {
                        sb.append("- ").append(data.get(i).toString()).append("\n");
                    }
                    if (data.size() > 20) {
                        sb.append(String.format("... 共%d行数据\n", data.size()));
                    }
                    sb.append("\n");
                }
            }
        }

        // 图表信息
        if (!context.getChartConfigs().isEmpty()) {
            sb.append("# 图表配置\n");
            sb.append("已为各查询结果生成了ECharts图表配置，共")
                    .append(context.getChartConfigs().size()).append("个图表。\n\n");
        }

        sb.append("\n请基于以上数据分析结果，撰写一份完整的数据分析报告。");

        return sb.toString();
    }
}
