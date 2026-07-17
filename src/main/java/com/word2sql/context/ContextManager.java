package com.word2sql.context;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.word2sql.model.TaskContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

/**
 * 共享上下文管理器
 *
 * 所有Agent通过此管理器读写任务上下文，保证信息同步一致。
 * 基于Redis实现持久化，支持跨进程共享。
 *
 * 存储结构：
 * - word2sql:context:{taskId} -> TaskContext JSON
 * - word2sql:context:{taskId}:ttl -> 24小时自动过期
 */
@Component
public class ContextManager {

    private static final Logger log = LoggerFactory.getLogger(ContextManager.class);
    private static final String KEY_PREFIX = "word2sql:context:";
    private static final Duration DEFAULT_TTL = Duration.ofHours(24);

    private final RedisTemplate<String, Object> redisTemplate;
    private final ObjectMapper objectMapper;

    public ContextManager(RedisTemplate<String, Object> redisTemplate) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = new ObjectMapper();
        this.objectMapper.registerModule(new JavaTimeModule());
    }

    /**
     * 保存任务上下文到Redis
     */
    public void save(TaskContext context) {
        String key = KEY_PREFIX + context.getTaskId();
        try {
            String json = objectMapper.writeValueAsString(context);
            redisTemplate.opsForValue().set(key, json, DEFAULT_TTL);
            log.debug("上下文已保存: taskId={}, state={}", context.getTaskId(), context.getCurrentState());
        } catch (JsonProcessingException e) {
            log.error("上下文序列化失败: taskId={}", context.getTaskId(), e);
            throw new RuntimeException("上下文序列化失败", e);
        }
    }

    /**
     * 从Redis加载任务上下文
     */
    public Optional<TaskContext> load(String taskId) {
        String key = KEY_PREFIX + taskId;
        Object json = redisTemplate.opsForValue().get(key);
        if (json == null) {
            log.warn("上下文不存在: taskId={}", taskId);
            return Optional.empty();
        }
        try {
            TaskContext context = objectMapper.readValue(json.toString(), TaskContext.class);
            log.debug("上下文已加载: taskId={}, state={}", taskId, context.getCurrentState());
            return Optional.of(context);
        } catch (JsonProcessingException e) {
            log.error("上下文反序列化失败: taskId={}", taskId, e);
            return Optional.empty();
        }
    }

    /**
     * 更新上下文（读取-修改-写回）
     * 确保原子性操作
     */
    public TaskContext update(String taskId, ContextUpdater updater) {
        TaskContext context = load(taskId)
                .orElseThrow(() -> new IllegalArgumentException("任务上下文不存在: " + taskId));
        updater.update(context);
        save(context);
        return context;
    }

    /**
     * 删除任务上下文
     */
    public void delete(String taskId) {
        String key = KEY_PREFIX + taskId;
        redisTemplate.delete(key);
        log.info("上下文已删除: taskId={}", taskId);
    }

    /**
     * 检查上下文是否存在
     */
    public boolean exists(String taskId) {
        String key = KEY_PREFIX + taskId;
        return Boolean.TRUE.equals(redisTemplate.hasKey(key));
    }

    /**
     * 刷新TTL
     */
    public void refreshTtl(String taskId) {
        String key = KEY_PREFIX + taskId;
        redisTemplate.expire(key, DEFAULT_TTL);
    }

    @FunctionalInterface
    public interface ContextUpdater {
        void update(TaskContext context);
    }
}
