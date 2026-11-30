package com.enterprise.config.storage;

import io.minio.MinioClient;
import lombok.extern.slf4j.Slf4j;
import okhttp3.OkHttpClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

/**
 * MinioClient 配置。
 *
 * <p>Bean 创建阶段只构造客户端，不发起任何网络请求，因此 MinIO 暂时不可用时
 * 应用仍能正常启动；实际连接错误在调用存储方法时才抛出并被转换成业务异常。</p>
 */
@Slf4j
@Configuration
public class MinioConfig {

    @Bean
    public MinioClient minioClient(MinioProperties properties) {
        OkHttpClient httpClient = new OkHttpClient.Builder()
                // 连接超时 3s：MinIO 停机时快速失败，不阻塞上传/访问线程
                .connectTimeout(properties.getConnectTimeoutMs(), TimeUnit.MILLISECONDS)
                .readTimeout(properties.getReadTimeoutMs(), TimeUnit.MILLISECONDS)
                .writeTimeout(properties.getReadTimeoutMs(), TimeUnit.MILLISECONDS)
                .retryOnConnectionFailure(false)
                .build();

        MinioClient client = MinioClient.builder()
                .endpoint(properties.getEndpoint())
                .credentials(properties.getAccessKey(), properties.getSecretKey())
                .region(properties.getRegion())
                .httpClient(httpClient)
                .build();

        // 只打印端点与 bucket，不打印密钥
        log.info("MinioClient 初始化完成 endpoint={} bucket={} region={} connectTimeout={}ms",
                properties.getEndpoint(), properties.getBucket(), properties.getRegion(),
                properties.getConnectTimeoutMs());
        return client;
    }
}
