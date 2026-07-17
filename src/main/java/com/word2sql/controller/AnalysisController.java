package com.word2sql.controller;

import com.word2sql.context.ContextManager;
import com.word2sql.fsm.TaskStateMachine;
import com.word2sql.model.TaskContext;
import com.word2sql.model.TaskSnapshot;
import com.word2sql.model.TraceRecord;
import com.word2sql.orchestrator.AgentOrchestrator;
import com.word2sql.snapshot.TaskSnapshotService;
import com.word2sql.sql.MetadataService;
import com.word2sql.trace.TraceService;
import jakarta.validation.constraints.NotBlank;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * 数据分析REST接口层
 *
 * 提供：
 * - 提交分析任务（同步/异步）
 * - 查询任务状态和结果
 * - 获取执行链路追踪
 * - 获取任务快照历史
 * - 恢复/重试任务
 * - 获取数据库元数据
 */
@RestController
@RequestMapping("/api/analysis")
public class AnalysisController {

    private static final Logger log = LoggerFactory.getLogger(AnalysisController.class);

    private final AgentOrchestrator orchestrator;
    private final ContextManager contextManager;
    private final TraceService traceService;
    private final TaskSnapshotService snapshotService;
    private final TaskStateMachine stateMachine;
    private final MetadataService metadataService;

    public AnalysisController(AgentOrchestrator orchestrator,
                              ContextManager contextManager,
                              TraceService traceService,
                              TaskSnapshotService snapshotService,
                              TaskStateMachine stateMachine,
                              MetadataService metadataService) {
        this.orchestrator = orchestrator;
        this.contextManager = contextManager;
        this.traceService = traceService;
        this.snapshotService = snapshotService;
        this.stateMachine = stateMachine;
        this.metadataService = metadataService;
    }

    /**
     * 提交分析任务（同步）
     * POST /api/analysis/execute
     */
    @PostMapping("/execute")
    public ResponseEntity<Map<String, Object>> execute(
            @RequestBody Map<String, @NotBlank String> request) {

        String userRequest = request.get("request");
        if (userRequest == null || userRequest.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "request参数不能为空"));
        }

        log.info("收到分析请求: {}", userRequest);

        try {
            TaskContext result = orchestrator.execute(userRequest);
            return ResponseEntity.ok(buildResponse(result));
        } catch (Exception e) {
            log.error("分析任务执行失败", e);
            return ResponseEntity.internalServerError().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 提交分析任务（异步）
     * POST /api/analysis/execute/async
     * 返回taskId，通过taskId查询结果
     */
    @PostMapping("/execute/async")
    public ResponseEntity<Map<String, Object>> executeAsync(
            @RequestBody Map<String, @NotBlank String> request) {

        String userRequest = request.get("request");
        if (userRequest == null || userRequest.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "request参数不能为空"));
        }

        // 先同步创建任务上下文获取taskId，再异步执行后续流程
        com.word2sql.model.TaskContext context = new com.word2sql.model.TaskContext(userRequest);
        String taskId = context.getTaskId();

        // 异步执行完整流程，使用预创建的context保证taskId一致
        CompletableFuture.supplyAsync(() -> orchestrator.executeWithContext(context));

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("taskId", taskId);
        response.put("status", "SUBMITTED");
        response.put("message", "任务已提交，请通过taskId查询执行状态和结果");

        return ResponseEntity.accepted().body(response);
    }

    /**
     * 查询任务状态和结果
     * GET /api/analysis/status/{taskId}
     */
    @GetMapping("/status/{taskId}")
    public ResponseEntity<Map<String, Object>> getStatus(@PathVariable String taskId) {
        Optional<TaskContext> contextOpt = contextManager.load(taskId);
        if (contextOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(buildResponse(contextOpt.get()));
    }

    /**
     * 获取执行链路追踪
     * GET /api/analysis/trace/{taskId}
     */
    @GetMapping("/trace/{taskId}")
    public ResponseEntity<Map<String, Object>> getTrace(@PathVariable String taskId) {
        if (!contextManager.exists(taskId)) {
            return ResponseEntity.notFound().build();
        }

        Map<String, Object> traceSummary = traceService.getTraceSummary(taskId);
        List<TraceRecord> traces = traceService.getTraces(taskId);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("taskId", taskId);
        response.put("summary", traceSummary);
        response.put("details", traces);

        return ResponseEntity.ok(response);
    }

    /**
     * 获取任务快照历史
     * GET /api/analysis/snapshots/{taskId}
     */
    @GetMapping("/snapshots/{taskId}")
    public ResponseEntity<Map<String, Object>> getSnapshots(@PathVariable String taskId) {
        List<TaskSnapshot> snapshots = snapshotService.getAllSnapshots(taskId);
        if (snapshots.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("taskId", taskId);
        response.put("snapshotCount", snapshots.size());
        response.put("snapshots", snapshots.stream().map(s -> {
            Map<String, Object> snap = new LinkedHashMap<>();
            snap.put("snapshotId", s.getSnapshotId());
            snap.put("state", s.getState());
            snap.put("triggerEvent", s.getTriggerEvent());
            snap.put("sequenceNumber", s.getSequenceNumber());
            snap.put("createdAt", s.getCreatedAt());
            return snap;
        }).toList());

        return ResponseEntity.ok(response);
    }

    /**
     * 恢复/重试任务
     * POST /api/analysis/resume/{taskId}
     */
    @PostMapping("/resume/{taskId}")
    public ResponseEntity<Map<String, Object>> resumeTask(@PathVariable String taskId) {
        try {
            TaskContext result = orchestrator.resume(taskId);
            return ResponseEntity.ok(buildResponse(result));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取数据库元数据
     * GET /api/analysis/metadata
     */
    @GetMapping("/metadata")
    public ResponseEntity<Map<String, Object>> getMetadata() {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("tables", metadataService.getAllTables());
        response.put("metadata", metadataService.getDatabaseMetadata());
        return ResponseEntity.ok(response);
    }

    /**
     * 获取状态机定义
     * GET /api/analysis/fsm
     */
    @GetMapping("/fsm")
    public ResponseEntity<Map<String, Object>> getFsmDefinition() {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("transitions", stateMachine.getAllTransitions().stream().map(t -> {
            Map<String, String> transition = new LinkedHashMap<>();
            transition.put("from", t.getFrom().name());
            transition.put("to", t.getTo().name());
            transition.put("event", t.getEvent());
            transition.put("description", t.getDescription());
            return transition;
        }).toList());
        return ResponseEntity.ok(response);
    }

    /**
     * 构建统一的API响应
     */
    private Map<String, Object> buildResponse(TaskContext context) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("taskId", context.getTaskId());
        response.put("state", context.getCurrentState());
        response.put("stateDescription", context.getCurrentState().getDescription());
        response.put("userRequest", context.getUserRequest());
        response.put("executionPlan", context.getExecutionPlan());
        response.put("subTasks", context.getSubTasks());
        response.put("queryResults", context.getQueryResults());
        response.put("generatedSqls", context.getGeneratedSqls());
        response.put("chartConfigs", context.getChartConfigs());
        response.put("report", context.getReport());
        response.put("validationPassed", context.isValidationPassed());
        response.put("validationMessage", context.getValidationMessage());
        response.put("errors", context.getErrors());
        response.put("createdAt", context.getCreatedAt());
        response.put("updatedAt", context.getUpdatedAt());

        // 追踪摘要
        if (context.getCurrentState().isTerminal()) {
            response.put("traceSummary", traceService.getTraceSummary(context.getTaskId()));
        }

        return response;
    }
}
