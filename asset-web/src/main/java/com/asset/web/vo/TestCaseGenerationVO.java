package com.asset.web.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 测试用例生成结果 = 最近一次执行摘要 + 当前生效草稿。
 *
 * @Builder：Lombok 提供的建造者模式注解，自动生成一个内部静态类，提供链式调用 builder().xxx(..).yyy(..).build() 创建对象
 *          对字段多、可选字段多的 VO/DTO 特别友好，可读性远好于全参构造。生成 build() 时会调用全参构造
 * @NoArgsConstructor：Lombok 提供的无参构造注解，自动生成一个无参构造方法
 * @AllArgsConstructor：Lombok 提供的全参构造注解，自动生成一个全参构造方法
 *
 * 所以：@Builder + @NoArgsConstructor + @AllArgsConstructor 是最常见的「三件套」
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TestCaseGenerationVO {

    private Long versionId;

    private String status;

    private Long testSkillId;

    private Integer testSkillVersion;

    private String model;

    private Integer promptVersion;

    private Integer caseCount;

    private String errorMessage;

    private Long durationMs;
    // Jackson 的序列化/反序列化格式注解 输出 JSON 时 对数据进行格式化
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime generationTime;

    private List<TestCaseDraftVO> drafts;
}
