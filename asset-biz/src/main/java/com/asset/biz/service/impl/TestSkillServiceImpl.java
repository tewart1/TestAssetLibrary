package com.asset.biz.service.impl;

import com.asset.biz.bo.TestSkillBO;
import com.asset.biz.bo.TestSkillBO.TestSkillContent;
import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.param.TestSkillSaveParam;
import com.asset.biz.service.TestSkillService;
import com.asset.biz.user.CurrentUserProvider;
import com.asset.dao.entity.TestSkillEntity;
import com.asset.dao.mapper.TestSkillMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

/**
 * 测试规范实现。纯提示词模式：contentJson 仅存 prompt；
 * 输出字段契约由 asset-ai 代码强制追加，业务层不校验提示词内容。
 */
@Service
@RequiredArgsConstructor
public class TestSkillServiceImpl implements TestSkillService {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String STATUS_ACTIVE = "ACTIVE";

    private final TestSkillMapper testSkillMapper;
    private final CurrentUserProvider currentUser;
    private final TransactionTemplate transactionTemplate;

    @Override
    public List<TestSkillBO> listActive() {
        return testSkillMapper.selectActiveList().stream()
                .map(entity -> toBO(entity, parseContent(entity.getContentJson())))
                .toList();
    }

    @Override
    public TestSkillBO getActiveByIdOrThrow(Long id) {
        TestSkillEntity entity = testSkillMapper.selectActiveById(id);
        if (entity == null) {
            throw new BizException(ErrorCodes.TEST_SKILL_NOT_FOUND, "测试规范不存在或未启用：" + id);
        }
        return toBO(entity, parseContent(entity.getContentJson()));
    }

    @Override
    public TestSkillBO create(TestSkillSaveParam param) {
        TestSkillSaveParam checked = validate(param);
        assertNameAvailable(checked.getName(), null);
        TestSkillEntity entity = toNewEntity(checked, 1);
        testSkillMapper.insert(entity);
        return getDetail(entity.getId());
    }

    @Override
    public TestSkillBO update(Long id, TestSkillSaveParam param) {
        TestSkillEntity old = testSkillMapper.selectById(id);
        if (old == null) {
            throw new BizException(ErrorCodes.TEST_SKILL_NOT_FOUND, "测试规范不存在：" + id);
        }
        TestSkillSaveParam checked = validate(param);
        assertNameAvailable(checked.getName(), old.getName());
        TestSkillEntity entity = toNewEntity(checked, old.getVersionNo() + 1);
        // 旧版本行退出 latest 与新行插入同事务，避免出现双 latest 或均非 latest
        transactionTemplate.executeWithoutResult(tx -> {
            testSkillMapper.clearLatestByName(old.getName());
            testSkillMapper.insert(entity);
        });
        return getDetail(entity.getId());
    }

    @Override
    public TestSkillBO getDetail(Long id) {
        TestSkillEntity entity = testSkillMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ErrorCodes.TEST_SKILL_NOT_FOUND, "测试规范不存在：" + id);
        }
        return toBO(entity, parseContent(entity.getContentJson()));
    }

    @Override
    public void disable(Long id) {
        TestSkillEntity entity = testSkillMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ErrorCodes.TEST_SKILL_NOT_FOUND, "测试规范不存在：" + id);
        }
        testSkillMapper.disableById(id);
    }

    /** 入参校验：名称必填且不超长，说明不超长；返回去除首尾空白后的副本 */
    private TestSkillSaveParam validate(TestSkillSaveParam param) {
        if (param == null || param.getName() == null || param.getName().isBlank()) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "测试规范名称不能为空");
        }
        String name = param.getName().strip();
        if (name.length() > 128) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "测试规范名称过长（最多 128 字）");
        }
        String description = param.getDescription() == null ? null : param.getDescription().strip();
        if (description != null && description.length() > 512) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "测试规范说明过长（最多 512 字）");
        }
        TestSkillSaveParam checked = new TestSkillSaveParam();
        checked.setName(name);
        checked.setDescription(description);
        checked.setPrompt(param.getPrompt());
        return checked;
    }

    /** 重名校验：同名已存在则拒绝；改名前后同名（编辑自身）放行 */
    private void assertNameAvailable(String name, String currentName) {
        if (name.equals(currentName)) {
            return;
        }
        if (!testSkillMapper.selectByName(name).isEmpty()) {
            throw new BizException(ErrorCodes.TEST_SKILL_NAME_DUPLICATED, "测试规范名称已存在：" + name);
        }
    }

    /** 构造新版本行；is_latest=1，create_by 取当前操作人 */
    private TestSkillEntity toNewEntity(TestSkillSaveParam param, int versionNo) {
        TestSkillEntity entity = new TestSkillEntity();
        entity.setName(param.getName());
        entity.setDescription(param.getDescription());
        entity.setStatus(STATUS_ACTIVE);
        entity.setContentJson(toJson(new TestSkillContent(param.getPrompt())));
        entity.setVersionNo(versionNo);
        entity.setIsLatest(1);
        entity.setCreateBy(currentUser.getUserId());
        return entity;
    }

    /** Content → JSON 字符串落库 */
    private String toJson(TestSkillContent content) {
        try {
            return JSON.writeValueAsString(content);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCodes.SYSTEM_ERROR, "测试规范配置序列化失败");
        }
    }

    /** JSON 字符串转固定结构；格式异常按系统错误收口，不暴露内部堆栈 */
    private TestSkillContent parseContent(String json) {
        try {
            return JSON.readValue(json, TestSkillContent.class);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCodes.SYSTEM_ERROR, "测试规范配置格式异常");
        }
    }

    /** Entity → BO：已完成 JSON 反序列化的内容一并放入展示对象 */
    private TestSkillBO toBO(TestSkillEntity entity, TestSkillContent content) {
        return TestSkillBO.builder()
                .id(entity.getId())
                .name(entity.getName())
                .description(entity.getDescription())
                .status(entity.getStatus())
                .versionNo(entity.getVersionNo())
                .createTime(entity.getCreateTime())
                .content(content)
                .build();
    }
}
