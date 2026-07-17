package com.word2sql.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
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

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 可视化Agent
 *
 * 职责：根据数据特征自动选择最合适的图表类型，生成标准ECharts配置JSON
 *
 * 图表选择策略：
 * - 时间序列数据 → 折线图 (line)
 * - 分类对比数据 → 柱状图 (bar)
 * - 占比/份额数据 → 饼图 (pie)
 * - 多维数据 → 雷达图 (radar)
 * - 散点分布 → 散点图 (scatter)
 * - 排行数据 → 水平柱状图 (bar horizontal)
 */
@Component
public class VisualizationAgent implements BaseAgent {

    private static final Logger log = LoggerFactory.getLogger(VisualizationAgent.class);

    private final ChatLanguageModel chatModel;
    private final ObjectMapper objectMapper;

    private static final String SYSTEM_PROMPT = """
            你是一个专业的数据可视化专家。你的任务是根据给定的数据，选择最合适的图表类型，并生成标准的Apache ECharts配置JSON。

            图表选择规则：
            1. 时间序列数据（日期+数值）→ 折线图 (line)
            2. 分类对比数据（类别+数值）→ 柱状图 (bar)
            3. 占比/份额数据（部分与整体关系）→ 饼图 (pie)
            4. 多维度对比数据 → 分组柱状图 或 堆叠柱状图
            5. 排行数据（超过7个类别）→ 水平柱状图 (yAxis为category)
            6. 单值指标 → 仪表盘 (gauge)
            7. 如果数据包含多个指标，使用组合图表或多系列

            ECharts配置要求：
            1. 生成完整的option配置对象（不包含外层{}包裹的额外内容）
            2. 必须包含：title, tooltip, legend(多系列时), xAxis, yAxis, series
            3. tooltip必须配置trigger和formatter
            4. 使用美观的配色方案
            5. 标题使用中文，与数据含义匹配
            6. 数值较大的使用千分位格式化
            7. 日期轴使用合适的格式化

            输出格式：直接输出ECharts option JSON对象，不要有其他文字说明。
            确保输出的是合法的JSON。
            """;

    public VisualizationAgent(ChatLanguageModel chatModel) {
        this.chatModel = chatModel;
        this.objectMapper = new ObjectMapper();
    }

    @Override
    public String getName() {
        return "VisualizationAgent";
    }

    @Override
    public AgentResult execute(TaskContext context) {
        long startTime = System.currentTimeMillis();
        StringBuilder thinkingProcess = new StringBuilder();

        log.info("可视化Agent开始执行, taskId={}", context.getTaskId());

        Map<String, String> chartConfigs = new LinkedHashMap<>();

        for (Map.Entry<String, Object> entry : context.getQueryResults().entrySet()) {
            String subTaskId = entry.getKey();
            Object queryResult = entry.getValue();

            if (queryResult instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> result = (Map<String, Object>) queryResult;
                if (result.containsKey("error")) {
                    thinkingProcess.append(String.format("[%s] 跳过（查询有错误）\n", subTaskId));
                    continue;
                }

                try {
                    String chartConfig = generateChartConfig(result, context, subTaskId);
                    chartConfigs.put(subTaskId, chartConfig);
                    thinkingProcess.append(String.format("[%s] 图表配置生成成功\n", subTaskId));

                    // 更新子任务
                    context.getSubTasks().stream()
                            .filter(st -> st.getId().equals(subTaskId))
                            .findFirst()
                            .ifPresent(st -> st.setChartConfig(chartConfig));

                } catch (Exception e) {
                    log.error("图表配置生成失败, subTaskId={}", subTaskId, e);
                    thinkingProcess.append(String.format("[%s] 图表生成失败: %s\n", subTaskId, e.getMessage()));
                }
            }
        }

        context.setChartConfigs(chartConfigs);

        long elapsed = System.currentTimeMillis() - startTime;
        log.info("可视化Agent执行完成, 生成{}个图表配置, 耗时{}ms", chartConfigs.size(), elapsed);

        return AgentResult.success(getName(), chartConfigs)
                .withExecutionTime(elapsed)
                .withThinkingProcess(thinkingProcess.toString());
    }

    /**
     * 为单个查询结果生成ECharts配置
     */
    private String generateChartConfig(Map<String, Object> queryResult, TaskContext context, String subTaskId) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> data = (List<Map<String, Object>>) queryResult.get("data");
        String description = (String) queryResult.getOrDefault("description", "");
        String sql = (String) queryResult.getOrDefault("sql", "");

        if (data == null || data.isEmpty()) {
            return generateEmptyChartConfig(description);
        }

        // 准备数据摘要（避免发送过多数据给LLM）
        String dataSummary = buildDataSummary(data, queryResult);

        String userPrompt = String.format("""
                请为以下数据生成ECharts配置JSON：

                数据描述：%s
                数据列：%s
                数据行数：%d
                数据样例（前5行）：
                %s

                原始查询SQL：
                %s

                用户需求背景：%s
                """,
                description,
                queryResult.get("columns"),
                queryResult.get("rowCount"),
                dataSummary,
                sql,
                context.getUserRequest()
        );

        SystemMessage sys = SystemMessage.from(SYSTEM_PROMPT);
        UserMessage user = UserMessage.from(userPrompt);

        Response<AiMessage> response = chatModel.generate(List.of(sys, user));
        String llmOutput = response.content().text();

        // 提取JSON
        return extractJson(llmOutput);
    }

    /**
     * 构建数据摘要
     */
    private String buildDataSummary(List<Map<String, Object>> data, Map<String, Object> queryResult) {
        StringBuilder sb = new StringBuilder();
        int limit = Math.min(5, data.size());
        for (int i = 0; i < limit; i++) {
            sb.append(data.get(i).toString()).append("\n");
        }
        if (data.size() > 5) {
            sb.append("... 共").append(data.size()).append("行数据");
        }
        return sb.toString();
    }

    /**
     * 生成空数据时的默认图表配置
     */
    private String generateEmptyChartConfig(String description) {
        return """
                {
                  "title": { "text": "%s", "left": "center" },
                  "series": [{ "type": "pie", "data": [] }]
                }
                """.formatted(description.isEmpty() ? "暂无数据" : description);
    }

    /**
     * 从LLM输出中提取JSON
     */
    private String extractJson(String text) {
        // 尝试匹配```json ... ```
        Pattern codeBlockPattern = Pattern.compile("```(?:json)?\\s*([\\s\\S]*?)```");
        Matcher matcher = codeBlockPattern.matcher(text);
        if (matcher.find()) {
            return matcher.group(1).trim();
        }
        // 尝试匹配 { ... }
        Pattern jsonPattern = Pattern.compile("(\\{[\\s\\S]*\\})");
        matcher = jsonPattern.matcher(text);
        if (matcher.find()) {
            return matcher.group(1).trim();
        }
        return text.trim();
    }
}
