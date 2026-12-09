package com.asset.biz.common;

import lombok.Data;

/**
 * 分页查询入参基类：列表查询的 Query 对象统一继承本类，
 * 不再各自手工定义分页字段。页码从 1 起。
 */
@Data
public class PageQuery {

    /**
     * 页码，从 1 起
     */
    private Integer pageNum = 1;

    /**
     * 每页条数，默认 20，允许 1-100
     */
    private Integer pageSize = 20;

    /**
     * 分页参数校验（Controller 调用，返回错误信息，null 表示通过）。
     * Controller 与 Service 各调用一次（Service 不完全依赖上层校验）。
     *
     * @return 错误信息，null 表示通过
     */
    public String check() {
        if (pageNum == null || pageNum < 1) {
            return "参数错误，pageNum 非法：" + pageNum;
        }
        if (pageSize == null || pageSize < 1 || pageSize > 100) {
            return "参数错误，pageSize 非法（允许 1-100）：" + pageSize;
        }
        return null;
    }

    /**
     * 计算 SQL LIMIT 偏移量。
     *
     * @return 偏移量
     */
    public int offset() {
        return (pageNum - 1) * pageSize;
    }
}
