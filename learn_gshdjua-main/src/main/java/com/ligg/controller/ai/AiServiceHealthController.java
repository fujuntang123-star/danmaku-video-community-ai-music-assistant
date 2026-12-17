package com.ligg.controller.ai;

import com.ligg.pojo.Result;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/ai")
public class AiServiceHealthController {

    @Value("${ai.agent.base-url}")
    private String agentBaseUrl;

    @Value("${ai.rag.base-url}")
    private String ragBaseUrl;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();

    @GetMapping("/health")
    public Result<Map<String, Object>> health() {
        Map<String, Object> data = new LinkedHashMap<>();

        Map<String, Object> agent = checkService(agentBaseUrl);
        Map<String, Object> rag = checkService(ragBaseUrl);

        data.put("agent", agent);
        data.put("rag", rag);
        data.put(
                "allAvailable",
                Boolean.TRUE.equals(agent.get("available"))
                        && Boolean.TRUE.equals(rag.get("available"))
        );

        return Result.success(data);
    }

    private Map<String, Object> checkService(String baseUrl) {
        Map<String, Object> result = new LinkedHashMap<>();
        String healthUrl = baseUrl.replaceAll("/+$", "") + "/health";

        result.put("url", healthUrl);

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(healthUrl))
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString()
            );

            boolean available = response.statusCode() >= 200
                    && response.statusCode() < 300;

            result.put("available", available);
            result.put("httpStatus", response.statusCode());
            result.put("response", response.body());

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            result.put("available", false);
            result.put("error", "请求被中断");

        } catch (Exception e) {
            result.put("available", false);
            result.put("error", "服务暂时无法访问");
        }

        return result;
    }
}