package com.asset.dao.mapper;

import com.asset.dao.entity.TestCaseReviewRecordEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * test_case_review_record 持久层。审核记录一次提交一条，只增不改。
 */
@Mapper
public interface TestCaseReviewRecordMapper {

    int insert(TestCaseReviewRecordEntity record);

    TestCaseReviewRecordEntity selectLatestByVersionId(@Param("documentVersionId") Long documentVersionId);
}
