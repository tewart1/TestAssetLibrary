package com.asset.biz.bo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 分页结果 BO：Service 层分页查询的统一返回载体，Controller 层转 PageVO。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PageBO<T> {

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
}
