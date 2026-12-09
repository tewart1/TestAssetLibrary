package com.asset.dao.mapper;

import com.asset.dao.entity.TestCaseDraftEntity;
import com.asset.dao.param.TestCaseDraftPageParam;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * test_case_draft 持久层。重跑生成 = deleteByVersionId + insertBatch；
 * 单条 update 仅限 1.4 人工审核阶段的草稿编辑（编辑后草稿集指纹变化，旧评审报告即失效）。
 */
@Mapper
public interface TestCaseDraftMapper {

    int insertBatch(@Param("items") List<TestCaseDraftEntity> items);

    int deleteByVersionId(@Param("documentVersionId") Long documentVersionId);

    List<TestCaseDraftEntity> selectByVersionId(@Param("documentVersionId") Long documentVersionId);

    /** 人工审核阶段单条编辑；需求追溯快照字段不在可编辑范围，不参与更新 */
    int updateEditableFields(TestCaseDraftEntity entity);

    /** 分页查询当前页草稿，seq 升序；分页参数对象统一传递 */
    List<TestCaseDraftEntity> selectPageByVersionId(TestCaseDraftPageParam param);

    /** 分页总数统计；与分页查询共用同一查询条件 */
    long countByVersionId(TestCaseDraftPageParam param);
}
