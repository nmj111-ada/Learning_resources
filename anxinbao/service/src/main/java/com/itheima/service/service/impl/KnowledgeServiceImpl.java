package com.itheima.service.service.impl;

import com.itheima.service.service.AuthService;
import com.itheima.service.service.KnowledgeService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;

@Service
public class KnowledgeServiceImpl implements KnowledgeService {
    private static final int MAX_PDF_BYTES = 20 * 1024 * 1024;
    private final AuthService auth;
    private final RestClient agent;

    public KnowledgeServiceImpl(AuthService auth,
            @Value("${anxinbao.agent-url:http://127.0.0.1:18081}") String agentUrl) {
        this.auth = auth;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(4));
        factory.setReadTimeout(Duration.ofSeconds(20));
        agent = RestClient.builder().baseUrl(agentUrl).requestFactory(factory).build();
    }

    /** 每次都校验数据库中的管理员角色，随后转发到 Python。 */
    @Override
    public String request(String token, String method, String path) {
        auth.requireAdmin(token);
        return send(agent.method(HttpMethod.valueOf(method)).uri(path).headers(headers -> headers.setBearerAuth(token)));
    }

    /** 转发管理配置，调用方负责限定允许访问的内部路径。 */
    @Override
    public String requestJson(String token, String path, String body) {
        auth.requireAdmin(token);
        return send(agent.post().uri(path).headers(headers -> headers.setBearerAuth(token))
                .contentType(MediaType.APPLICATION_JSON).body(body));
    }

    /** 限制文件大小，随后把 PDF 交给 Python 保存和解析。 */
    @Override
    public String upload(String token, long productId, String filename, InputStream body) {
        auth.requireAdmin(token);
        if (productId <= 0 || filename.isBlank() || filename.length() > 240) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "商品或文件名无效");
        }
        try {
            byte[] bytes = body.readNBytes(MAX_PDF_BYTES + 1);
            if (bytes.length > MAX_PDF_BYTES) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "PDF 最大 20 MB");
            return send(agent.post().uri(builder -> builder.path("/internal/knowledge/jobs")
                    .queryParam("product_id", "{id}").queryParam("filename", "{name}").build(productId, filename))
                    .headers(headers -> headers.setBearerAuth(token)).contentType(MediaType.APPLICATION_PDF).body(bytes));
        } catch (IOException failure) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "无法读取 PDF");
        }
    }

    /** 保留 Python 的业务状态码，隐藏连接故障中的内部信息。 */
    private String send(RestClient.RequestHeadersSpec<?> request) {
        try {
            return request.retrieve().body(String.class);
        } catch (RestClientResponseException failure) {
            throw new ResponseStatusException(failure.getStatusCode(), switch (failure.getStatusCode().value()) {
                case 400 -> "请选择有效的 PDF 和商品";
                case 404 -> "知识库任务或商品不存在";
                case 409 -> "任务状态已变更，请刷新后重试";
                case 422 -> "配置格式无效，请检查模型名称和提示词长度";
                case 413 -> "PDF 最大 20 MB";
                default -> "知识库服务暂时无法完成请求";
            });
        } catch (RestClientException failure) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "知识库服务暂时不可用，请检查 Python 服务是否启动");
        }
    }
}
