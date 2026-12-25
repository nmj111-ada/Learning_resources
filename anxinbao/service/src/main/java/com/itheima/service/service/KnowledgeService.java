package com.itheima.service.service;

import java.io.InputStream;

public interface KnowledgeService {
    /** 校验管理员身份后，读取知识库任务或触发任务操作。 */
    String request(String token, String method, String path);

    /** 校验管理员身份并向 Python 转发管理配置 JSON。 */
    String requestJson(String token, String path, String body);

    /** 校验管理员身份和 PDF 大小后，将文件交给知识库服务。 */
    String upload(String token, long productId, String filename, InputStream body);
}
