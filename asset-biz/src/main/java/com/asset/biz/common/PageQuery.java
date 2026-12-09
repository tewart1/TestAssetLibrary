package com.asset.biz.common;

import lombok.Data;

/**
 * 分页查询入参基类：列表查询的 Query 对象统一继承本类，
 * 不再各自手工定义分页字段。页码从 1 起。
 */
@Data
public class PageQuery {

    /** 页码，从 1 起 */
    private Integer pageNum = 1;

    /** 每页条数，默认 20，允许 1-100 */
    private Integer pageSize = 20;

    /**
     * 分页参数校验：不合法直接抛 PARAM_INVALID，由全局异常收口返回失败信息。
     * Controller 与 Service 各调用一次（Service 不完全依赖上层校验）。
     */
    public void check() {
        if (pageNum == null || pageNum < 1) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "pageNum 非法：" + pageNum);
        }
        if (pageSize == null || pageSize < 1 || pageSize > 100) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "pageSize 非法（允许 1-100）：" + pageSize);
        }
    }

    /**
     * 计算 SQL LIMIT 偏移量。
     */
    public int offset() {
        return (pageNum - 1) * pageSize;
    }
}
