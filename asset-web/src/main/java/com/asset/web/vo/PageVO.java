package com.asset.web.vo;

import lombok.Data;

import java.util.List;

/**
 * 分页结果 VO：列表接口统一返回载体，由 Controller 从 PageBO 转换。
 */
@Data
public class PageVO<T> {

    /**
     * 总条数
     */
    private Long total;

    /**
     * 当前页码，从 1 起
     */
    private Integer pageNum;

    /**
     * 每页条数
     */
    private Integer pageSize;

    /**
     * 当前页记录
     */
    private List<T> records;

    public PageVO() {
    }

    /**
     * 分页元信息构造：记录由 Controller 转换后设置。
     *
     * @param pageNum  当前页码
     * @param pageSize 每页条数
     */
    public PageVO(Integer pageNum, Integer pageSize) {
        this.pageNum = pageNum;
        this.pageSize = pageSize;
    }
}
