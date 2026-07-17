package com.word2sql.sql;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 数据库元数据服务
 *
 * 为Text-to-SQL提供表结构元数据注入：
 * - 表名、字段名、字段类型、字段注释
 * - 字段字典（枚举值说明）
 * - 表关系（外键）
 * - 示例数据
 */
@Service
public class MetadataService {

    private static final Logger log = LoggerFactory.getLogger(MetadataService.class);

    private final JdbcTemplate jdbcTemplate;
    private String cachedMetadata;

    public MetadataService(DataSource dataSource) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
    }

    /**
     * 获取完整的数据库元数据描述（用于注入到LLM Prompt中）
     */
    public String getDatabaseMetadata() {
        if (cachedMetadata != null) {
            return cachedMetadata;
        }
        cachedMetadata = buildMetadataDescription();
        return cachedMetadata;
    }

    /**
     * 刷新缓存的元数据
     */
    public void refreshMetadata() {
        cachedMetadata = null;
        getDatabaseMetadata();
    }

    /**
     * 构建数据库元数据描述
     */
    private String buildMetadataDescription() {
        StringBuilder sb = new StringBuilder();
        sb.append("=== 数据库表结构 ===\n\n");

        List<String> tables = getAllTables();
        for (String table : tables) {
            sb.append(buildTableDescription(table));
            sb.append("\n");
        }

        // 添加字段字典
        sb.append("\n=== 字段字典（枚举值说明） ===\n\n");
        sb.append(buildFieldDictionary());

        // 添加表关系
        sb.append("\n=== 表关系 ===\n\n");
        sb.append(buildTableRelations());

        log.info("数据库元数据已构建，包含{}张表", tables.size());
        return sb.toString();
    }

    /**
     * 获取所有用户表
     */
    public List<String> getAllTables() {
        return jdbcTemplate.queryForList(
                "SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_TYPE = 'BASE TABLE' ORDER BY TABLE_NAME",
                String.class
        );
    }

    /**
     * 构建单张表的描述
     */
    private String buildTableDescription(String tableName) {
        StringBuilder sb = new StringBuilder();

        // 获取表注释
        String tableComment = jdbcTemplate.queryForObject(
                "SELECT TABLE_COMMENT FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?",
                String.class, tableName
        );

        sb.append(String.format("表名: %s", tableName));
        if (tableComment != null && !tableComment.isEmpty()) {
            sb.append(String.format(" (%s)", tableComment));
        }
        sb.append("\n");

        // 获取字段信息
        List<Map<String, Object>> columns = jdbcTemplate.queryForList(
                "SELECT COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_KEY, COLUMN_COMMENT, EXTRA " +
                        "FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? ORDER BY ORDINAL_POSITION",
                tableName
        );

        for (Map<String, Object> col : columns) {
            String colName = (String) col.get("COLUMN_NAME");
            String colType = (String) col.get("COLUMN_TYPE");
            String nullable = (String) col.get("IS_NULLABLE");
            String key = (String) col.get("COLUMN_KEY");
            String comment = (String) col.get("COLUMN_COMMENT");
            String extra = (String) col.get("EXTRA");

            sb.append(String.format("  - %s (%s)", colName, colType));
            if ("PRI".equals(key)) sb.append(" [主键]");
            if ("UNI".equals(key)) sb.append(" [唯一]");
            if ("NO".equals(nullable)) sb.append(" [非空]");
            if (extra != null && extra.contains("auto_increment")) sb.append(" [自增]");
            if (comment != null && !comment.isEmpty()) sb.append(String.format(" -- %s", comment));
            sb.append("\n");
        }

        // 添加2条示例数据
        try {
            List<Map<String, Object>> sampleData = jdbcTemplate.queryForList(
                    "SELECT * FROM `" + tableName + "` LIMIT 2"
            );
            if (!sampleData.isEmpty()) {
                sb.append("  示例数据:\n");
                for (Map<String, Object> row : sampleData) {
                    sb.append("    ").append(row.toString()).append("\n");
                }
            }
        } catch (Exception e) {
            log.debug("获取表{}示例数据失败: {}", tableName, e.getMessage());
        }

        return sb.toString();
    }

    /**
     * 构建字段字典（枚举值说明）
     */
    private String buildFieldDictionary() {
        StringBuilder sb = new StringBuilder();

        // 订单状态
        sb.append("orders.status (订单状态):\n");
        sb.append("  0=待支付, 1=已支付, 2=已发货, 3=已完成, 4=已取消, 5=已退款\n\n");

        // 用户状态
        sb.append("users.status (用户状态):\n");
        sb.append("  0=禁用, 1=正常\n\n");

        // 商品状态
        sb.append("products.status (商品状态):\n");
        sb.append("  0=下架, 1=上架\n\n");

        // 支付方式
        sb.append("orders.payment_method (支付方式):\n");
        sb.append("  1=支付宝, 2=微信, 3=银行卡, 4=其他\n\n");

        return sb.toString();
    }

    /**
     * 构建表关系描述
     */
    private String buildTableRelations() {
        StringBuilder sb = new StringBuilder();
        sb.append("users.id = orders.user_id (用户-订单: 一对多)\n");
        sb.append("orders.id = order_items.order_id (订单-订单项: 一对多)\n");
        sb.append("products.id = order_items.product_id (商品-订单项: 一对多)\n");
        sb.append("categories.id = products.category_id (分类-商品: 一对多)\n");
        sb.append("users.id = user_statistics.user_id (用户-统计: 一对一)\n");
        return sb.toString();
    }

    /**
     * 获取指定表的CREATE TABLE语句
     */
    public String getCreateTableSql(String tableName) {
        try {
            Map<String, Object> result = jdbcTemplate.queryForMap("SHOW CREATE TABLE `" + tableName + "`");
            return (String) result.get("Create Table");
        } catch (Exception e) {
            return "无法获取表 " + tableName + " 的CREATE语句";
        }
    }

    /**
     * 获取所有表的CREATE TABLE语句（用于完整元数据注入）
     */
    public String getAllCreateTableSql() {
        List<String> tables = getAllTables();
        return tables.stream()
                .map(this::getCreateTableSql)
                .collect(Collectors.joining("\n\n"));
    }
}
