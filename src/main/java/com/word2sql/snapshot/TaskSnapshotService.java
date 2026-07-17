package com.word2sql.snapshot;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.word2sql.model.TaskContext;
import com.word2sql.model.TaskSnapshot;
import com.word2sql.model.TaskState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 任务快照服务
 *
 * 每个节点执行后自动持久化状态快照，支持：
 * - 重试：从最近快照恢复
 * - 回退：回退到指定节点的快照
 * - 重新规划：从PLANNING阶段快照恢复
 *
 * 存储结构：
 * - word2sql:snapshot:{taskId}:{seq} -> TaskSnapshot JSON
 * - word2sql:snapshot:{taskId}:counter -> 序列号计数器
 * - word2sql:snapshot:{taskId}:index -> 快照ID列表
 */
@Service
public class TaskSnapshotService {

    private static final Logger log = LoggerFactory.getLogger(TaskSnapshotService.class);
    private static final String KEY_PREFIX = "word2sql:snapshot:";
    private static final Duration SNAPSHOT_TTL = Duration.ofDays(7);

    private final RedisTemplate<String, Object> redisTemplate;
    private final ObjectMapper objectMapper;

    public TaskSnapshotService(RedisTemplate<String, Object> redisTemplate) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = new ObjectMapper();
        this.objectMapper.registerModule(new JavaTimeModule());
    }

    /**
     * 保存快照
     */
    public TaskSnapshot saveSnapshot(TaskContext context, String triggerEvent) {
        String taskId = context.getTaskId();
        long seq = getNextSequence(taskId);

        TaskSnapshot snapshot = new TaskSnapshot(taskId, context.getCurrentState(), context, triggerEvent, seq);

        try {
            String key = KEY_PREFIX + taskId + ":" + seq;
            String json = objectMapper.writeValueAsString(snapshot);
            redisTemplate.opsForValue().set(key, json, SNAPSHOT_TTL);

            // 维护索引
            String indexKey = KEY_PREFIX + taskId + ":index";
            redisTemplate.opsForList().rightPush(indexKey, String.valueOf(seq));
            redisTemplate.expire(indexKey, SNAPSHOT_TTL);

            log.info("快照已保存: taskId={}, seq={}, state={}, event={}", taskId, seq, context.getCurrentState(), triggerEvent);
            return snapshot;
        } catch (JsonProcessingException e) {
            log.error("快照序列化失败: taskId={}", taskId, e);
            throw new RuntimeException("快照序列化失败", e);
        }
    }

    /**
     * 获取最新快照
     */
    public Optional<TaskSnapshot> getLatestSnapshot(String taskId) {
        List<TaskSnapshot> snapshots = getAllSnapshots(taskId);
        if (snapshots.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(snapshots.get(snapshots.size() - 1));
    }

    /**
     * 获取指定状态的快照（用于回退）
     */
    public Optional<TaskSnapshot> getSnapshotByState(String taskId, TaskState state) {
        List<TaskSnapshot> snapshots = getAllSnapshots(taskId);
        // 找到指定状态的最后一个快照
        for (int i = snapshots.size() - 1; i >= 0; i--) {
            if (snapshots.get(i).getState() == state) {
                return Optional.of(snapshots.get(i));
            }
        }
        return Optional.empty();
    }

    /**
     * 获取指定序列号的快照
     */
    public Optional<TaskSnapshot> getSnapshotBySeq(String taskId, long seq) {
        String key = KEY_PREFIX + taskId + ":" + seq;
        Object json = redisTemplate.opsForValue().get(key);
        if (json == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(json.toString(), TaskSnapshot.class));
        } catch (JsonProcessingException e) {
            log.error("快照反序列化失败: taskId={}, seq={}", taskId, seq, e);
            return Optional.empty();
        }
    }

    /**
     * 获取任务的所有快照
     */
    public List<TaskSnapshot> getAllSnapshots(String taskId) {
        String indexKey = KEY_PREFIX + taskId + ":index";
        List<Object> indices = redisTemplate.opsForList().range(indexKey, 0, -1);
        if (indices == null || indices.isEmpty()) {
            return Collections.emptyList();
        }

        return indices.stream()
                .map(idx -> getSnapshotBySeq(taskId, Long.parseLong(idx.toString())))
                .filter(Optional::isPresent)
                .map(Optional::get)
                .sorted(Comparator.comparingLong(TaskSnapshot::getSequenceNumber))
                .collect(Collectors.toList());
    }

    /**
     * 恢复到指定快照的上下文
     */
    public TaskContext restoreFromSnapshot(String taskId, TaskState targetState) {
        Optional<TaskSnapshot> snapshotOpt = getSnapshotByState(taskId, targetState);
        if (snapshotOpt.isEmpty()) {
            throw new IllegalArgumentException("找不到状态 " + targetState + " 的快照, taskId=" + taskId);
        }
        TaskSnapshot snapshot = snapshotOpt.get();
        log.info("从快照恢复: taskId={}, seq={}, state={}", taskId, snapshot.getSequenceNumber(), targetState);
        return snapshot.getContextSnapshot();
    }

    /**
     * 删除任务的所有快照
     */
    public void deleteSnapshots(String taskId) {
        String indexKey = KEY_PREFIX + taskId + ":index";
        List<Object> indices = redisTemplate.opsForList().range(indexKey, 0, -1);
        if (indices != null) {
            for (Object idx : indices) {
                redisTemplate.delete(KEY_PREFIX + taskId + ":" + idx);
            }
        }
        redisTemplate.delete(indexKey);
        redisTemplate.delete(KEY_PREFIX + taskId + ":counter");
        log.info("快照已全部删除: taskId={}", taskId);
    }

    private long getNextSequence(String taskId) {
        String counterKey = KEY_PREFIX + taskId + ":counter";
        Long seq = redisTemplate.opsForValue().increment(counterKey);
        if (seq != null && seq == 1L) {
            redisTemplate.expire(counterKey, SNAPSHOT_TTL);
        }
        return seq != null ? seq : 1L;
    }
}
