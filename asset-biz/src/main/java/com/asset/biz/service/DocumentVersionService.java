package com.asset.biz.service;

import com.asset.biz.bo.DocumentVersionBO;
import com.asset.biz.bo.UploadResultBO;
import com.asset.biz.param.DocumentUploadParam;

import java.util.List;

/**
 * 文档版本服务接口：PRD 1.1.1 十步主流程编排契约。
 *
 * <p>关键约定：
 * <ul>
 * <li>判重命中不写 TOS、不落库、不占版本号，流程在第 5 / 7 步终止，不走第 10 步分流</li>
 * <li>raw_sha256 在解码之前计算；normalized 哈希只作用于解析文本的规范化产物</li>
 * <li>先 OSS 后 DB；新建文档的 document 行先于 TOS 上传落库（对象键需要 id），
 *     失败走补偿删除。TOS 无事务，版本落库失败可能留下孤儿对象（已知接受，量小）</li>
 * <li>第 10 步分流（v1 → 1.2 / v≥2 → 第二章）当前只返回 versionNo，下游尚未实现</li>
 * </ul>
 */
public interface DocumentVersionService {

    /**
     * 上传主流程（PRD 1.1.1 十步）。三种结局：
     * <ul>
     * <li>判重命中：返回既有版本（deduplicated = true），不写 TOS、不落库、不占版本号</li>
     * <li>创建新版本：返回新 version_id，versionNo 供第 10 步分流（v1 / v≥2）</li>
     * <li>任一校验 / 处理失败：抛 BizException；新建文档场景触发空文档补偿删除</li>
     * </ul>
     *
     * @param param 上传入参（含文件字节与上传意图）
     * @return 上传结果（新建版本或判重命中）
     */
    UploadResultBO upload(DocumentUploadParam param);

    /**
     * 查询文档版本列表（version_no 倒序，最新在前）；文档不存在或已删除即拒绝。
     *
     * @param documentId 逻辑文档 id
     * @return 版本列表
     */
    List<DocumentVersionBO> listVersions(Long documentId);
}
