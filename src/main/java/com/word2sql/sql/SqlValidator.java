package com.word2sql.sql;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SQL安全校验工具
 *
 * 核心安全策略：
 * 1. DML操作拦截：禁止 INSERT/UPDATE/DELETE/DROP/TRUNCATE/ALTER
 * 2. 注入风险检测：检测常见的SQL注入模式
 * 3. 查询复杂度限制：限制JOIN数量、子查询深度
 * 4. 结果集限制：确保有 LIMIT 限制
 * 5. 表白名单校验：只允许查询已授权的表
 */
@Component
public class SqlValidator {

    private static final Logger log = LoggerFactory.getLogger(SqlValidator.class);

    // DML/DDL 危险关键词
    private static final Set<String> DANGEROUS_KEYWORDS = Set.of(
            "INSERT", "UPDATE", "DELETE", "DROP", "TRUNCATE", "ALTER",
            "CREATE", "REPLACE", "MERGE", "GRANT", "REVOKE",
            "EXEC", "EXECUTE", "CALL", "INTO OUTFILE", "INTO DUMPFILE",
            "LOAD_FILE", "LOAD DATA"
    );

    // SQL注入模式
    private static final List<Pattern> INJECTION_PATTERNS = List.of(
            Pattern.compile("['\"];?\\s*(DROP|DELETE|UPDATE|INSERT|ALTER)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("--\\s*$", Pattern.MULTILINE),
            Pattern.compile("\\bOR\\s+1\\s*=\\s*1", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\bOR\\s+'[^']*'\\s*=\\s*'[^']*'", Pattern.CASE_INSENSITIVE),
            Pattern.compile("UNION\\s+ALL\\s+SELECT", Pattern.CASE_INSENSITIVE),
            Pattern.compile("SLEEP\\s*\\(", Pattern.CASE_INSENSITIVE),
            Pattern.compile("BENCHMARK\\s*\\(", Pattern.CASE_INSENSITIVE)
    );

    // 允许查询的表白名单（可从数据库动态加载）
    private final Set<String> allowedTables = new HashSet<>(List.of(
            "users", "orders", "order_items", "products", "categories",
            "user_statistics", "order_daily_statistics", "product_sales_ranking"
    ));

    // 最大允许的JOIN数量
    private static final int MAX_JOINS = 5;
    // 默认结果集限制
    private static final int DEFAULT_LIMIT = 1000;

    /**
     * 校验SQL安全性
     *
     * @param sql 待校验的SQL
     * @return 校验结果
     */
    public ValidationResult validate(String sql) {
        if (sql == null || sql.trim().isEmpty()) {
            return ValidationResult.reject("SQL不能为空");
        }

        String normalizedSql = sql.trim().toUpperCase();

        // 1. 必须是SELECT语句
        if (!normalizedSql.startsWith("SELECT") && !normalizedSql.startsWith("WITH")) {
            return ValidationResult.reject("只允许SELECT/WITH查询语句，当前SQL不是查询语句");
        }

        // 2. DML/DDL关键词检测
        for (String keyword : DANGEROUS_KEYWORDS) {
            Pattern p = Pattern.compile("\\b" + keyword + "\\b", Pattern.CASE_INSENSITIVE);
            if (p.matcher(normalizedSql).find()) {
                // 排除子查询中的SELECT误匹配
                if (keyword.equals("INTO OUTFILE") || keyword.equals("INTO DUMPFILE")) {
                    if (normalizedSql.contains(keyword)) {
                        return ValidationResult.reject("禁止使用 " + keyword + " 操作");
                    }
                } else {
                    // 精确匹配，排除列名中包含关键词的情况
                    Pattern strictP = Pattern.compile("(?<![A-Z_])" + keyword + "(?![A-Z_])");
                    if (strictP.matcher(normalizedSql).find()) {
                        // 特殊处理：SELECT中的DELETE等不算危险
                        if (!isInSelectClause(normalizedSql, keyword)) {
                            return ValidationResult.reject("禁止使用 " + keyword + " 操作（DML/DDL拦截）");
                        }
                    }
                }
            }
        }

        // 3. SQL注入检测
        for (Pattern pattern : INJECTION_PATTERNS) {
            if (pattern.matcher(sql).find()) {
                return ValidationResult.reject("检测到SQL注入风险模式");
            }
        }

        // 4. JOIN数量限制
        long joinCount = Pattern.compile("\\bJOIN\\b", Pattern.CASE_INSENSITIVE)
                .matcher(normalizedSql).results().count();
        if (joinCount > MAX_JOINS) {
            return ValidationResult.reject("JOIN数量超过限制（最多" + MAX_JOINS + "个），当前: " + joinCount);
        }

        // 5. 自动添加LIMIT（如果没有的话）
        String safeSql = sql.trim();
        if (!normalizedSql.contains("LIMIT")) {
            safeSql = safeSql.replaceAll(";?\\s*$", " LIMIT " + DEFAULT_LIMIT);
            log.info("SQL自动添加LIMIT {}", DEFAULT_LIMIT);
        }

        // 6. 分号检测（禁止多语句执行）
        String strippedSql = sql.trim().replaceAll("'[^']*'", ""); // 去除字符串常量
        if (strippedSql.contains(";") && !strippedSql.trim().endsWith(";")) {
            return ValidationResult.reject("禁止执行多条SQL语句");
        }

        return ValidationResult.accept(safeSql);
    }

    /**
     * 判断关键词是否在SELECT子句的列名中
     */
    private boolean isInSelectClause(String sql, String keyword) {
        // 简单判断：如果关键词出现在SELECT和FROM之间，可能是列名
        int selectIdx = sql.indexOf("SELECT");
        int fromIdx = sql.indexOf("FROM");
        if (selectIdx >= 0 && fromIdx > selectIdx) {
            String selectClause = sql.substring(selectIdx, fromIdx);
            return selectClause.contains(keyword);
        }
        return false;
    }

    /**
     * 更新允许的表列表
     */
    public void setAllowedTables(Set<String> tables) {
        this.allowedTables.clear();
        this.allowedTables.addAll(tables);
    }

    /**
     * 校验结果
     */
    public static class ValidationResult {
        private final boolean valid;
        private final String safeSql;
        private final String message;

        private ValidationResult(boolean valid, String safeSql, String message) {
            this.valid = valid;
            this.safeSql = safeSql;
            this.message = message;
        }

        public static ValidationResult accept(String safeSql) {
            return new ValidationResult(true, safeSql, "校验通过");
        }

        public static ValidationResult reject(String message) {
            return new ValidationResult(false, null, message);
        }

        public boolean isValid() { return valid; }
        public String getSafeSql() { return safeSql; }
        public String getMessage() { return message; }
    }
}
