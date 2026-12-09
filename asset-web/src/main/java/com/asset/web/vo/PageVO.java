package com.asset.web.vo;

import com.asset.biz.bo.PageBO;
import com.asset.biz.common.BeanUtilX;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 分页结果 VO：列表接口统一返回载体，由 Controller 从 PageBO 转换。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PageVO<T> {

    /** 总条数 */
    private Long total;

    /** 当前页码，从 1 起 */
    private Integer pageNum;

    /** 每页条数 */
    private Integer pageSize;

    /** 当前页记录 */
    private List<T> records;

    /**
     * 通用分页转换：分页元信息同名拷贝，记录条目按给定 VO 类型逐条转换。
     *
     * @param page       分页 BO，null 时返回 null
     * @param recordType 当前页记录的目标 VO 类型
     * @return 分页 VO
     */
    public static <T, R> PageVO<R> of(PageBO<T> page, Class<R> recordType) {
        if (page == null) {
            return null;
        }
        return of(page, BeanUtilX.mapList(page.getRecords(), recordType));
    }

    /**
     * 通用分页转换（记录预转换版）：记录由调用方先行转换（嵌套类型不一致等必要场景），
     * 分页元信息同名拷贝。
     *
     * @param page    分页 BO，null 时返回 null
     * @param records 已完成转换的当前页记录
     * @return 分页 VO
     */
    public static <T, R> PageVO<R> of(PageBO<T> page, List<R> records) {
        if (page == null) {
            return null;
        }
        return PageVO.<R>builder()
                .total(page.getTotal())
                .pageNum(page.getPageNum())
                .pageSize(page.getPageSize())
                .records(records)
                .build();
    }
}
