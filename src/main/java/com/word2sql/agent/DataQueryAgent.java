package com.word2sql.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.word2sql.model.AgentResult;
import com.word2sql.model.SubTask;
import com.word2sql.model.TaskContext;
import com.word2sql.sql.MetadataService;
import com.word2sql.sql.SqlValidator;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 数据查询Agent
 *
 * 职责：自然语言转SQL -> SQL安全校验 -> 执行查询 -> 失败自动修正重试
 *
 * 核心流程：
 * 1. 接收子任务的自然语言查询描述
 * 2. 注入数据库表结构元数据到Prompt
 * 3. LLM生成SQL
 * 4. SQL安全校验（DML拦截、注入检测）
 * 5. 执行SQL查询
 * 6. 如果执行失败，将错误信息反馈给LLM进行自动修正（最多3次）
 */
@Component
public class DataQueryAgent implements BaseAgent {

    private static final Logger log = LoggerFactory.getLogger(DataQueryAgent.class);

    private final ChatLanguageModel chatModel;
    private final JdbcTemplate jdbcTemplate;
    private final SqlValidator sqlValidator;
    private final MetadataService metadataService;
    private final ObjectMapper objectMapper;

    private static final int MAX_RETRIES = 3;

    private static final String SYSTEM_PROMPT_TEMPLATE = """
            你是一个专业的MySQL SQL编写专家。根据用户的自然语言描述，生成准确的MySQL查询SQL。

            数据库表结构信息：
            %s

            规则：
            1. 只生成SELECT查询语句，禁止生成任何DML/DDL语句
            2. 使用标准的MySQL语法
            3. 合理使用JOIN、GROUP BY、ORDER BY、HAVING等
            4. 对于时间范围查询，使用合适的日期函数
            5. 确保SQL性能合理，避免全表扫描
            6. 适当使用LIMIT限制结果集大小
            7. 字段名和表名使用反引号包裹
            8. 只输出SQL语句，不要有其他文字说明
            """;

    private static final String RETRY_PROMPT_TEMPLATE = """
            你之前生成的SQL执行出错了，请根据错误信息修正SQL。

            原始SQL：
            %s

            错误信息：
            %s

            原始查询需求：
            %s

            请输出修正后的SQL，只输出SQL语句，不要有其他文字。
            """;

    public DataQueryAgent(ChatLanguageModel chatModel,
                          DataSource dataSource,
                          SqlValidator sqlValidator,
                          MetadataService metadataService) {
        this.chatModel = chatModel;
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.sqlValidator = sqlValidator;
        this.metadataService = metadataService;
        this.objectMapper = new ObjectMapper();
    }

    @Override
    public String getName() {
        return "DataQueryAgent";
    }

    @Override
    public AgentResult execute(TaskContext context) {
        long startTime = System.currentTimeMillis();
        List<SubTask> subTasks = context.getSubTasks();

        log.info("数据查询Agent开始执行, taskId={}, 子任务数={}", context.getTaskId(), subTasks.size());

        Map<String, Object> allResults = new LinkedHashMap<>();
        Map<String, String> allSqls = new LinkedHashMap<>();
        StringBuilder thinkingProcess = new StringBuilder();
        boolean hasFailure = false;

        for (SubTask subTask : subTasks) {
            if (!"QUERY".equals(subTask.getType()) && !"ANALYSIS".equals(subTask.getType())) {
                continue;
            }

            subTask.setStatus("RUNNING");
            AgentResult queryResult = executeSingleQuery(context, subTask, thinkingProcess);

            if (queryResult.isSuccess()) {
                subTask.setStatus("SUCCESS");
                // generatedSql已在executeSingleQuery中通过subTask.setGeneratedSql设置
                allResults.put(subTask.getId(), queryResult.getData());
                allSqls.put(subTask.getId(), subTask.getGeneratedSql() != null ? subTask.getGeneratedSql() : "");
            } else {
                subTask.setStatus("FAILED");
                subTask.setErrorMessage(queryResult.getErrorMessage());
                allResults.put(subTask.getId(), Map.of("error", queryResult.getErrorMessage()));
                hasFailure = true;
            }
        }

        // 更新上下文
        context.getQueryResults().putAll(allResults);
        context.getGeneratedSqls().putAll(allSqls);

        long elapsed = System.currentTimeMillis() - startTime;

        if (hasFailure) {
            // 部分失败不算整体失败，让校验Agent来判断
            log.warn("部分子任务查询失败, taskId={}", context.getTaskId());
        }

        log.info("数据查询Agent执行完成, 耗时{}ms", elapsed);

        return AgentResult.success(getName(), allResults)
                .withExecutionTime(elapsed)
                .withThinkingProcess(thinkingProcess.toString());
    }

    /**
     * 执行单个子任务的查询（带自动重试）
     */
    private AgentResult executeSingleQuery(TaskContext context, SubTask subTask, StringBuilder thinkingProcess) {
        String metadata = metadataService.getDatabaseMetadata();
        String systemPrompt = String.format(SYSTEM_PROMPT_TEMPLATE, metadata);

        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            try {
                String sql;
                if (attempt == 1) {
                    // 首次生成SQL
                    sql = generateSql(systemPrompt, subTask.getNaturalLanguageQuery());
                } else {
                    // 重试：带上错误信息
                    String lastError = context.getLastSqlError(subTask.getId());
                    String previousSql = subTask.getGeneratedSql();
                    sql = retryGenerateSql(systemPrompt, previousSql, lastError, subTask.getNaturalLanguageQuery());
                }

                thinkingProcess.append(String.format("[%s] 尝试#%d SQL: %s\n", subTask.getId(), attempt, sql));

                // SQL安全校验
                SqlValidator.ValidationResult validation = sqlValidator.validate(sql);
                if (!validation.isValid()) {
                    String errorMsg = "SQL安全校验不通过: " + validation.getMessage();
                    thinkingProcess.append(String.format("[%s] %s\n", subTask.getId(), errorMsg));
                    context.addSqlError(subTask.getId(), errorMsg);
                    subTask.incrementRetry();
                    if (attempt < MAX_RETRIES) continue;
                    return AgentResult.failure(getName(), errorMsg);
                }

                String safeSql = validation.getSafeSql();
                subTask.setGeneratedSql(safeSql);

                // 执行SQL
                List<Map<String, Object>> results = jdbcTemplate.queryForList(safeSql);

                thinkingProcess.append(String.format("[%s] 查询成功, 返回%d条记录\n", subTask.getId(), results.size()));

                // 封装结果
                Map<String, Object> queryResult = new LinkedHashMap<>();
                queryResult.put("sql", safeSql);
                queryResult.put("data", results);
                queryResult.put("rowCount", results.size());
                queryResult.put("columns", results.isEmpty() ? Collections.emptyList() : new ArrayList<>(results.get(0).keySet()));
                queryResult.put("description", subTask.getDescription());

                return AgentResult.success(getName(), queryResult);

            } catch (Exception e) {
                String errorMsg = e.getMessage();
                thinkingProcess.append(String.format("[%s] 尝试#%d 失败: %s\n", subTask.getId(), attempt, errorMsg));
                context.addSqlError(subTask.getId(), errorMsg);
                subTask.incrementRetry();

                log.warn("SQL执行失败 (尝试{}/{}): {}", attempt, MAX_RETRIES, errorMsg);

                if (attempt >= MAX_RETRIES) {
                    return AgentResult.failure(getName(), "SQL执行失败（重试" + MAX_RETRIES + "次后）: " + errorMsg);
                }
            }
        }

        return AgentResult.failure(getName(), "查询失败: 超过最大重试次数");
    }

    /**
     * 调用LLM生成SQL
     */
    private String generateSql(String systemPrompt, String naturalLanguageQuery) {
        SystemMessage sys = SystemMessage.from(systemPrompt);
        UserMessage user = UserMessage.from(naturalLanguageQuery);

        Response<AiMessage> response = chatModel.generate(List.of(sys, user));
        return extractSql(response.content().text());
    }

    /**
     * 重试时调用LLM修正SQL
     */
    private String retryGenerateSql(String systemPrompt, String previousSql, String error, String originalQuery) {
        SystemMessage sys = SystemMessage.from(systemPrompt);
        UserMessage user = UserMessage.from(String.format(RETRY_PROMPT_TEMPLATE, previousSql, error, originalQuery));

        Response<AiMessage> response = chatModel.generate(List.of(sys, user));
        return extractSql(response.content().text());
    }

    /**
     * 从LLM输出中提取SQL
     */
    private String extractSql(String text) {
        // 尝试匹配```sql ... ```
        Pattern codeBlockPattern = Pattern.compile("```(?:sql)?\\s*([\\s\\S]*?)```");
        Matcher matcher = codeBlockPattern.matcher(text);
        if (matcher.find()) {
            return matcher.group(1).trim();
        }
        // 去除多余文字，只保留SQL
        return text.trim()
                .replaceAll("^(?i)(here.*?sql[:\\s]*|the.*?query[:\\s]*|sql[:\\s]*)", "")
                .trim();
    }
}
