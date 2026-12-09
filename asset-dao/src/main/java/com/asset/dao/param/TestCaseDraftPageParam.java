package com.asset.dao.param;

import lombok.Data;

/**
 * 测试用例草稿分页查询参数：Mapper 统一对象传参（不使用多入参）。
 */
@Data
public class TestCaseDraftPageParam {

    /** 文档版本 id */
    private Long documentVersionId;

    /** 偏移量（(pageNum - 1) * pageSize） */
    private Integer offset;

    /** 每页条数 */
    private Integer pageSize;
}
