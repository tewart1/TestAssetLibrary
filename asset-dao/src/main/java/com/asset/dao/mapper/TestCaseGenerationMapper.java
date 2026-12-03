package com.asset.dao.mapper;

import com.asset.dao.entity.TestCaseGenerationEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * test_case_generation 持久层。执行记录只增不改，无 update / delete。
 */
@Mapper
public interface TestCaseGenerationMapper {

    int insert(TestCaseGenerationEntity entity);

    TestCaseGenerationEntity selectLatestByVersionId(@Param("documentVersionId") Long documentVersionId);
}
