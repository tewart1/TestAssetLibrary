package com.asset.dao.mapper;

import com.asset.dao.entity.TestCaseDraftEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * test_case_draft 持久层。重跑生成 = deleteByVersionId + insertBatch，有意不提供单条 update。
 */
@Mapper
public interface TestCaseDraftMapper {

    int insertBatch(@Param("items") List<TestCaseDraftEntity> items);

    int deleteByVersionId(@Param("documentVersionId") Long documentVersionId);

    List<TestCaseDraftEntity> selectByVersionId(@Param("documentVersionId") Long documentVersionId);
}
