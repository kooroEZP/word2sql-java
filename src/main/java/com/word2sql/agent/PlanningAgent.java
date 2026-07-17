package com.word2sql.agent;

import com.fasterxml.jackson.core.type.TypeReference;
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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 任务规划Agent
 *
 * 职责：接收用户自然语言需求，拆解为可执行的子任务，生成执行计划。
 * 输出：子任务列表 + 执行计划描述。
 *
 * 规划策略：
 * - 分析用户意图，判断需要哪些数据查询
 * - 每个查询需求生成一个SubTask
 * - 考虑查询之间的依赖关系
 * - 标注每个子任务的类型（QUERY / ANALYSIS / REPORT）
 */
@Component
public class PlanningAgent implements BaseAgent {

    private static final Logger log = LoggerFactory.getLogger(PlanningAgent.class);

    private final ChatLanguageModel chatModel;
    private final ObjectMapper objectMapper;

    private static final String SYSTEM_PROMPT = """
            你是一个专业的数据分析任务规划专家。你的职责是将用户的数据分析需求拆解为可执行的子任务。

            工作规则：
            1. 仔细分析用户的需求，识别出需要的数据查询
            2. 每个独立的数据查询需求对应一个子任务
            3. 子任务类型包括：QUERY（数据查询）、ANALYSIS（数据分析）
            4. 为每个子任务生成清晰的自然语言描述和具体的查询问题
            5. 考虑子任务之间的依赖关系和执行顺序

            你必须以JSON数组格式输出，每个子任务包含：
            - description: 子任务描述
            - type: 子任务类型（QUERY 或 ANALYSIS）
            - naturalLanguageQuery: 具体的数据查询问题（用自然语言描述要查询什么数据）

            输出示例：
            ```json
            [
              {
                "description": "查询最近30天的销售总额",
                "type": "QUERY",
                "naturalLanguageQuery": "查询最近30天每天的订单总金额，按日期排序"
              },
              {
                "description": "分析各品类销售占比",
                "type": "QUERY",
                "naturalLanguageQuery": "查询各商品品类的销售总金额和销售数量，按销售金额降序排列"
              }
            ]
            ```

            重要：只输出JSON，不要有其他文字。确保JSON格式正确。
            """;

    public PlanningAgent(ChatLanguageModel chatModel) {
        this.chatModel = chatModel;
        this.objectMapper = new ObjectMapper();
    }

    @Override
    public String getName() {
        return "PlanningAgent";
    }

    @Override
    public AgentResult execute(TaskContext context) {
        long startTime = System.currentTimeMillis();
        String userRequest = context.getUserRequest();

        log.info("任务规划Agent开始执行, taskId={}, request={}", context.getTaskId(), userRequest);

        try {
            // 构建消息
            SystemMessage systemMessage = SystemMessage.from(SYSTEM_PROMPT);
            UserMessage userMessage = UserMessage.from("请分析以下需求并拆解为子任务：\n\n" + userRequest);

            // 调用LLM
            Response<AiMessage> response = chatModel.generate(List.of(systemMessage, userMessage));
            String llmOutput = response.content().text();

            log.debug("规划Agent LLM输出: {}", llmOutput);

            // 解析JSON输出
            List<SubTask> subTasks = parseSubTasks(llmOutput);

            if (subTasks.isEmpty()) {
                long elapsed = System.currentTimeMillis() - startTime;
                return AgentResult.failure(getName(), "任务规划失败：无法解析子任务")
                        .withExecutionTime(elapsed)
                        .withThinkingProcess(llmOutput);
            }

            // 设置到上下文
            context.setSubTasks(subTasks);
            context.setExecutionPlan(buildExecutionPlan(subTasks));

            long elapsed = System.currentTimeMillis() - startTime;
            log.info("任务规划完成, 共{}个子任务, 耗时{}ms", subTasks.size(), elapsed);

            return AgentResult.success(getName(), subTasks)
                    .withExecutionTime(elapsed)
                    .withThinkingProcess(llmOutput);

        } catch (Exception e) {
            long elapsed = System.currentTimeMillis() - startTime;
            log.error("任务规划Agent执行异常", e);
            return AgentResult.failure(getName(), "任务规划异常: " + e.getMessage())
                    .withExecutionTime(elapsed);
        }
    }

    /**
     * 从LLM输出中解析子任务列表
     */
    private List<SubTask> parseSubTasks(String llmOutput) {
        try {
            // 提取JSON部分（处理可能的markdown代码块包裹）
            String json = extractJson(llmOutput);

            List<java.util.Map<String, String>> rawList = objectMapper.readValue(
                    json, new TypeReference<>() {});

            List<SubTask> subTasks = new ArrayList<>();
            for (int i = 0; i < rawList.size(); i++) {
                java.util.Map<String, String> raw = rawList.get(i);
                SubTask subTask = new SubTask(
                        "task_" + (i + 1),
                        raw.getOrDefault("description", ""),
                        raw.getOrDefault("type", "QUERY"),
                        raw.getOrDefault("naturalLanguageQuery", "")
                );
                subTasks.add(subTask);
            }
            return subTasks;
        } catch (Exception e) {
            log.error("解析子任务失败, output={}", llmOutput, e);
            return new ArrayList<>();
        }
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
        // 尝试匹配 [...]
        Pattern arrayPattern = Pattern.compile("(\\[[\\s\\S]*\\])");
        matcher = arrayPattern.matcher(text);
        if (matcher.find()) {
            return matcher.group(1).trim();
        }
        return text.trim();
    }

    /**
     * 构建执行计划描述
     */
    private String buildExecutionPlan(List<SubTask> subTasks) {
        StringBuilder plan = new StringBuilder("执行计划：\n");
        for (int i = 0; i < subTasks.size(); i++) {
            SubTask task = subTasks.get(i);
            plan.append(String.format("步骤%d [%s]: %s - %s\n",
                    i + 1, task.getType(), task.getDescription(), task.getNaturalLanguageQuery()));
        }
        return plan.toString();
    }
}
