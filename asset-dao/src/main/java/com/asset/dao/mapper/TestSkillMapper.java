package com.asset.dao.mapper;

import com.asset.dao.entity.TestSkillEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * test_skill 持久层。纯提示词模式：创建 / 编辑（新版本）/ 停用均经此层落库。
 */
@Mapper
public interface TestSkillMapper {

    /** 当前 active 且最新的规范列表 */
    List<TestSkillEntity> selectActiveList();

    /** active 规范版本；不存在或已下线返回 null */
    TestSkillEntity selectActiveById(@Param("id") Long id);

    /** 插入并回填自增主键；status / version_no / is_latest / create_by 由 Service 填充 */
    int insert(TestSkillEntity entity);

    /** 同名全部版本行；非空即重名，未命中返回空列表 */
    List<TestSkillEntity> selectByName(@Param("name") String name);

    /** 不限 status / is_latest 的详情查询，供编辑回填；未命中返回 null */
    TestSkillEntity selectById(@Param("id") Long id);

    /** 编辑新版本前，把同名旧版本行 is_latest 置 0 */
    int clearLatestByName(@Param("name") String name);

    /** 停用：status → INACTIVE，仅作用于当前行 */
    int disableById(@Param("id") Long id);
}
