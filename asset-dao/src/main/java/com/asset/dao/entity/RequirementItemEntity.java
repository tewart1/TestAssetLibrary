package com.asset.dao.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * requirement_item 表映射。重跑提取整版本替换，故无 updateTime / deleted。
 * JSON 列以字符串承载，序列化 / 反序列化属于业务层职责。
 */
@Data
public class RequirementItemEntity {

    private Long id;

    private Long documentVersionId;

    /** 版本内序号，从 1 起，展示为 R{seq} */
    private Integer seq;

    private String title;

    /** 来源块 id，如 B1 */
    private String blockId;

    /** 标题路径，JSON 数组字符串 */
    private String headingPath;

    /** 来源块起始行，1-based 含 */
    private Integer lineStart;

    /** 来源块结束行，1-based 含 */
    private Integer lineEnd;

    /** 支撑需求的原文逐字引文 */
    private String sourceQuote;

    /** 业务规则，JSON 字符串数组 */
    private String businessRules;

    /** 验收条件，JSON 字符串数组 */
    private String acceptanceCriteria;

    /** 不确定性 [{type,description,quote}]，JSON 字符串 */
    private String uncertainties;

    private Long createBy;

    private LocalDateTime createTime;
}
