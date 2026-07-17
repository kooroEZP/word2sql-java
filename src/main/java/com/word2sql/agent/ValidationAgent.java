package com.word2sql.agent;

import com.word2sql.model.AgentResult;
import com.word2sql.model.TaskContext;
import com.word2sql.sql.SqlValidator;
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
 * 结果校验Agent
 *
 * 职责：校验SQL风险、数据逻辑、报告完整性
 * 校验不通过时指定回退到对应的Agent节点修正
 *
 * 校验维度：
 * 1. SQL安全校验：重新检查所有生成的SQL是否存在安全风险
 * 2. 数据逻辑校验：检查数据是否合理（空结果、异常值、数据一致性）
 * 3. 报告完整性校验：报告是否覆盖了所有查询结果，分析是否合理
 * 4. 图表合理性校验：图表类型是否与数据特征匹配
 */
@Component
public class ValidationAgent implements BaseAgent {

    private static final Logger log = LoggerFactory.getLogger(ValidationAgent.class);

    private final ChatLanguageModel chatModel;
    private final SqlValidator sqlValidator;

    private static final String SYSTEM_PROMPT = """
            你是一个严格的数据分析报告审核专家。你的任务是审核数据分析流程的结果是否合格。

            审核维度：
            1. 数据逻辑：查询结果数据是否合理（是否有空结果、异常值、数据不一致）
            2. 报告完整性：报告是否覆盖了所有查询结果，分析是否深入，结论是否合理
            3. 图表匹配性：图表类型是否与数据特征匹配

            输出格式（JSON）：
            ```json
            {
              "passed": true/false,
              "score": 0-100,
              "issues": [
                {
                  "type": "DATA/VISUALIZATION/REPORT",
                  "severity": "HIGH/MEDIUM/LOW",
                  "description": "问题描述",
                  "rollbackTarget": "DATA_QUERY/VISUALIZATION/REPORT"
                }
              ],
              "summary": "总体评价"
            }
            ```

            判断规则：
            - 如果所有查询都有有效数据、报告覆盖了所有数据、图表配置合理 → passed=true
            - 如果存在HIGH级别问题 → passed=false，并指定回退目标
            - 如果只是MEDIUM/LOW问题 → 可以passed=true，但记录问题
            - 只输出JSON，不要有其他文字
            """;

    public ValidationAgent(ChatLanguageModel chatModel, SqlValidator sqlValidator) {
        this.chatModel = chatModel;
        this.sqlValidator = sqlValidator;
    }

    @Override
    public String getName() {
        return "ValidationAgent";
    }

    @Override
    public AgentResult execute(TaskContext context) {
        long startTime = System.currentTimeMillis();
        StringBuilder thinkingProcess = new StringBuilder();

        log.info("结果校验Agent开始执行, taskId={}", context.getTaskId());

        List<ValidationIssue> issues = new ArrayList<>();

        // 1. SQL安全复核
        thinkingProcess.append("=== SQL安全复核 ===\n");
        for (Map.Entry<String, String> sqlEntry : context.getGeneratedSqls().entrySet()) {
            SqlValidator.ValidationResult result = sqlValidator.validate(sqlEntry.getValue());
            if (!result.isValid()) {
                issues.add(new ValidationIssue("DATA", "HIGH",
                        "SQL安全风险: " + result.getMessage(), "DATA_QUERY"));
                thinkingProcess.append(String.format("[%s] SQL安全校验失败: %s\n", sqlEntry.getKey(), result.getMessage()));
            } else {
                thinkingProcess.append(String.format("[%s] SQL安全校验通过\n", sqlEntry.getKey()));
            }
        }

        // 2. 数据完整性检查
        thinkingProcess.append("\n=== 数据完整性检查 ===\n");
        for (String subTaskId : context.getGeneratedSqls().keySet()) {
            Object queryResult = context.getQueryResults().get(subTaskId);
            if (queryResult == null) {
                issues.add(new ValidationIssue("DATA", "HIGH",
                        "子任务 " + subTaskId + " 无查询结果", "DATA_QUERY"));
                thinkingProcess.append(String.format("[%s] 无查询结果\n", subTaskId));
            } else if (queryResult instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> result = (Map<String, Object>) queryResult;
                if (result.containsKey("error")) {
                    issues.add(new ValidationIssue("DATA", "HIGH",
                            "子任务 " + subTaskId + " 查询失败: " + result.get("error"), "DATA_QUERY"));
                    thinkingProcess.append(String.format("[%s] 查询失败: %s\n", subTaskId, result.get("error")));
                } else {
                    Integer rowCount = (Integer) result.get("rowCount");
                    if (rowCount != null && rowCount == 0) {
                        issues.add(new ValidationIssue("DATA", "MEDIUM",
                                "子任务 " + subTaskId + " 查询结果为空", "DATA_QUERY"));
                        thinkingProcess.append(String.format("[%s] 查询结果为空\n", subTaskId));
                    } else {
                        thinkingProcess.append(String.format("[%s] 数据正常, %d条记录\n", subTaskId, rowCount));
                    }
                }
            }
        }

        // 3. 报告完整性检查
        thinkingProcess.append("\n=== 报告完整性检查 ===\n");
        String report = context.getReport();
        if (report == null || report.trim().isEmpty()) {
            issues.add(new ValidationIssue("REPORT", "HIGH", "报告为空", "REPORT"));
            thinkingProcess.append("报告为空\n");
        } else if (report.length() < 100) {
            issues.add(new ValidationIssue("REPORT", "MEDIUM", "报告内容过短", "REPORT"));
            thinkingProcess.append("报告内容过短\n");
        } else {
            thinkingProcess.append(String.format("报告长度: %d字符, 内容完整\n", report.length()));
        }

        // 4. 图表配置检查
        thinkingProcess.append("\n=== 图表配置检查 ===\n");
        for (String subTaskId : context.getQueryResults().keySet()) {
            if (!context.getChartConfigs().containsKey(subTaskId)) {
                Object queryResult = context.getQueryResults().get(subTaskId);
                if (queryResult instanceof Map && !((Map<?, ?>) queryResult).containsKey("error")) {
                    issues.add(new ValidationIssue("VISUALIZATION", "LOW",
                            "子任务 " + subTaskId + " 缺少图表配置", "VISUALIZATION"));
                    thinkingProcess.append(String.format("[%s] 缺少图表配置\n", subTaskId));
                }
            } else {
                thinkingProcess.append(String.format("[%s] 图表配置存在\n", subTaskId));
            }
        }

        // 5. 使用LLM进行综合评审
        thinkingProcess.append("\n=== LLM综合评审 ===\n");
        boolean llmPassed = true;
        String llmReview = "";
        try {
            String reviewInput = buildReviewInput(context, issues);
            SystemMessage sys = SystemMessage.from(SYSTEM_PROMPT);
            UserMessage user = UserMessage.from(reviewInput);

            Response<AiMessage> response = chatModel.generate(List.of(sys, user));
            llmReview = response.content().text();
            thinkingProcess.append("LLM评审结果: ").append(llmReview).append("\n");

            // 解析LLM评审结果
            llmPassed = parseLlmPassed(llmReview);
        } catch (Exception e) {
            log.warn("LLM评审失败，使用规则校验结果: {}", e.getMessage());
            thinkingProcess.append("LLM评审失败: ").append(e.getMessage()).append("\n");
        }

        // 综合判断
        boolean hasHighIssue = issues.stream().anyMatch(i -> "HIGH".equals(i.severity));
        boolean passed = !hasHighIssue && llmPassed;

        context.setValidationPassed(passed);

        // 确定回退目标（选择最高优先级的回退目标）
        String rollbackTarget = determineRollbackTarget(issues);
        context.setRollbackTargetAgent(rollbackTarget);

        String validationSummary = buildValidationSummary(issues, passed);
        context.setValidationMessage(validationSummary);

        long elapsed = System.currentTimeMillis() - startTime;
        log.info("结果校验完成, passed={}, issues={}, 耗时{}ms", passed, issues.size(), elapsed);

        Map<String, Object> resultData = new LinkedHashMap<>();
        resultData.put("passed", passed);
        resultData.put("issues", issues);
        resultData.put("rollbackTarget", rollbackTarget);
        resultData.put("summary", validationSummary);
        resultData.put("llmReview", llmReview);

        if (passed) {
            return AgentResult.success(getName(), resultData)
                    .withExecutionTime(elapsed)
                    .withThinkingProcess(thinkingProcess.toString());
        } else {
            return AgentResult.failure(getName(), validationSummary)
                    .withExecutionTime(elapsed)
                    .withThinkingProcess(thinkingProcess.toString());
        }
    }

    private String buildReviewInput(TaskContext context, List<ValidationIssue> ruleIssues) {
        StringBuilder sb = new StringBuilder();
        sb.append("用户需求: ").append(context.getUserRequest()).append("\n\n");
        sb.append("查询数量: ").append(context.getQueryResults().size()).append("\n");
        sb.append("图表数量: ").append(context.getChartConfigs().size()).append("\n");
        sb.append("报告长度: ").append(context.getReport() != null ? context.getReport().length() : 0).append("字符\n\n");

        if (!ruleIssues.isEmpty()) {
            sb.append("规则检查发现的问题:\n");
            for (ValidationIssue issue : ruleIssues) {
                sb.append(String.format("- [%s/%s] %s\n", issue.type, issue.severity, issue.description));
            }
        } else {
            sb.append("规则检查未发现问题。\n");
        }

        sb.append("\n请综合评审以上数据分析结果的质量。");
        return sb.toString();
    }

    private boolean parseLlmPassed(String llmReview) {
        try {
            String json = extractJson(llmReview);
            return json.contains("\"passed\": true") || json.contains("\"passed\":true");
        } catch (Exception e) {
            return true; // 解析失败时信任规则校验结果
        }
    }

    private String determineRollbackTarget(List<ValidationIssue> issues) {
        // 优先级：DATA_QUERY > VISUALIZATION > REPORT
        for (ValidationIssue issue : issues) {
            if ("HIGH".equals(issue.severity) && issue.rollbackTarget != null) {
                return issue.rollbackTarget;
            }
        }
        return "DATA_QUERY";
    }

    private String buildValidationSummary(List<ValidationIssue> issues, boolean passed) {
        StringBuilder sb = new StringBuilder();
        sb.append(passed ? "校验通过" : "校验不通过").append("\n");
        if (!issues.isEmpty()) {
            sb.append("发现的问题:\n");
            for (ValidationIssue issue : issues) {
                sb.append(String.format("- [%s/%s] %s\n", issue.type, issue.severity, issue.description));
            }
        }
        return sb.toString();
    }

    private String extractJson(String text) {
        Pattern codeBlockPattern = Pattern.compile("```(?:json)?\\s*([\\s\\S]*?)```");
        Matcher matcher = codeBlockPattern.matcher(text);
        if (matcher.find()) {
            return matcher.group(1).trim();
        }
        Pattern jsonPattern = Pattern.compile("(\\{[\\s\\S]*\\})");
        matcher = jsonPattern.matcher(text);
        if (matcher.find()) {
            return matcher.group(1).trim();
        }
        return text.trim();
    }

    /**
     * 校验问题记录
     */
    public static class ValidationIssue {
        public final String type;         // DATA / VISUALIZATION / REPORT
        public final String severity;     // HIGH / MEDIUM / LOW
        public final String description;
        public final String rollbackTarget;

        public ValidationIssue(String type, String severity, String description, String rollbackTarget) {
            this.type = type;
            this.severity = severity;
            this.description = description;
            this.rollbackTarget = rollbackTarget;
        }
    }
}
