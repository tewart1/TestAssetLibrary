package com.asset.dao.mapper;

import com.asset.dao.entity.TestCaseReviewReportEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * test_case_review_report 持久层。执行记录只增不改，最新一条即当前报告。
 */
@Mapper
public interface TestCaseReviewReportMapper {

    int insert(TestCaseReviewReportEntity record);

    TestCaseReviewReportEntity selectLatestByVersionId(@Param("documentVersionId") Long documentVersionId);
}
