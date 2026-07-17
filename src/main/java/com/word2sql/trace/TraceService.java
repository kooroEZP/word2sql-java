package com.word2sql.trace;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.word2sql.model.TraceRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 全链路追踪服务
 *
 * 记录每个Agent的完整执行信息：
 * - 输入/输出
 * - 思考过程
 * - 耗时
 * - 成功/失败
 * - Token使用量
 * - 重试次数
 *
 * 存储结构：
 * - word2sql:trace:{taskId}:{traceId} -> TraceRecord JSON
 * - word2sql:trace:{taskId}:index -> TraceRecord ID列表（有序）
 */
@Service
public class TraceService {

    private static final Logger log = LoggerFactory.getLogger(TraceService.class);
    private static final String KEY_PREFIX = "word2sql:trace:";
    private static final Duration TRACE_TTL = Duration.ofDays(7);

    private final RedisTemplate<String, Object> redisTemplate;
    private final ObjectMapper objectMapper;

    public TraceService(RedisTemplate<String, Object> redisTemplate) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = new ObjectMapper();
        this.objectMapper.registerModule(new JavaTimeModule());
    }

    /**
     * 创建新的追踪记录
     */
    public TraceRecord startTrace(String taskId, String agentName, com.word2sql.model.TaskState state) {
        TraceRecord record = new TraceRecord();
        record.setTraceId(UUID.randomUUID().toString().replace("-", "").substring(0, 16));
        record.setTaskId(taskId);
        record.setAgentName(agentName);
        record.setState(state);
        return record;
    }

    /**
     * 完成追踪记录并保存
     */
    public void endTrace(TraceRecord record, boolean success, String output, String errorMessage) {
        record.complete(success);
        record.setOutput(output);
        record.setErrorMessage(errorMessage);
        save(record);
    }

    /**
     * 保存追踪记录
     */
    public void save(TraceRecord record) {
        try {
            String key = KEY_PREFIX + record.getTaskId() + ":" + record.getTraceId();
            String json = objectMapper.writeValueAsString(record);
            redisTemplate.opsForValue().set(key, json, TRACE_TTL);

            // 维护索引
            String indexKey = KEY_PREFIX + record.getTaskId() + ":index";
            redisTemplate.opsForList().rightPush(indexKey, record.getTraceId());
            redisTemplate.expire(indexKey, TRACE_TTL);

            log.debug("追踪记录已保存: taskId={}, agent={}, success={}, time={}ms",
                    record.getTaskId(), record.getAgentName(), record.isSuccess(), record.getExecutionTimeMs());
        } catch (JsonProcessingException e) {
            log.error("追踪记录序列化失败", e);
        }
    }

    /**
     * 获取任务的所有追踪记录
     */
    public List<TraceRecord> getTraces(String taskId) {
        String indexKey = KEY_PREFIX + taskId + ":index";
        List<Object> traceIds = redisTemplate.opsForList().range(indexKey, 0, -1);

        if (traceIds == null || traceIds.isEmpty()) {
            return Collections.emptyList();
        }

        return traceIds.stream()
                .map(id -> getTrace(taskId, id.toString()))
                .filter(Optional::isPresent)
                .map(Optional::get)
                .collect(Collectors.toList());
    }

    /**
     * 获取单条追踪记录
     */
    public Optional<TraceRecord> getTrace(String taskId, String traceId) {
        String key = KEY_PREFIX + taskId + ":" + traceId;
        Object json = redisTemplate.opsForValue().get(key);
        if (json == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(json.toString(), TraceRecord.class));
        } catch (JsonProcessingException e) {
            log.error("追踪记录反序列化失败", e);
            return Optional.empty();
        }
    }

    /**
     * 生成追踪摘要（用于API返回）
     */
    public Map<String, Object> getTraceSummary(String taskId) {
        List<TraceRecord> traces = getTraces(taskId);

        long totalTime = traces.stream().mapToLong(TraceRecord::getExecutionTimeMs).sum();
        long totalTokens = traces.stream().mapToLong(TraceRecord::getTokenUsage).sum();
        long successCount = traces.stream().filter(TraceRecord::isSuccess).count();
        long failCount = traces.stream().filter(t -> !t.isSuccess()).count();

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalSteps", traces.size());
        summary.put("totalTimeMs", totalTime);
        summary.put("totalTokens", totalTokens);
        summary.put("successCount", successCount);
        summary.put("failCount", failCount);
        summary.put("steps", traces.stream().map(t -> {
            Map<String, Object> step = new LinkedHashMap<>();
            step.put("agentName", t.getAgentName());
            step.put("state", t.getState());
            step.put("success", t.isSuccess());
            step.put("executionTimeMs", t.getExecutionTimeMs());
            step.put("retryCount", t.getRetryCount());
            step.put("errorMessage", t.getErrorMessage());
            return step;
        }).collect(Collectors.toList()));

        return summary;
    }

    /**
     * 删除任务的所有追踪记录
     */
    public void deleteTraces(String taskId) {
        String indexKey = KEY_PREFIX + taskId + ":index";
        List<Object> traceIds = redisTemplate.opsForList().range(indexKey, 0, -1);
        if (traceIds != null) {
            for (Object id : traceIds) {
                redisTemplate.delete(KEY_PREFIX + taskId + ":" + id);
            }
        }
        redisTemplate.delete(indexKey);
    }
}
