package com.ligg.controller.assistant;
import com.ligg.service.assistant.AssistantModelCatalogService;
import java.util.List;
import com.fasterxml.jackson.databind.JsonNode;
import com.ligg.mapper.assistant.MusicAssistantConversationMapper;
import com.ligg.pojo.Result;
import com.ligg.utils.ThreadLocalUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.time.Duration;
import java.util.Map;

@RestController
@RequestMapping("/assistant")
public class AssistantModelController {

    private final MusicAssistantConversationMapper conversationMapper;
    private final AssistantModelCatalogService modelCatalog;

    public AssistantModelController(
            MusicAssistantConversationMapper conversationMapper,
            AssistantModelCatalogService modelCatalog
    ) {
        this.conversationMapper = conversationMapper;
        this.modelCatalog = modelCatalog;
    }

    @GetMapping("/models")
    public Result<List<AssistantModelCatalogService.ModelOption>> listModels() {
        if (currentUserId() == null) {
            return Result.error("请先登录");
        }

        try {
            return Result.success(modelCatalog.list(false));
        } catch (RestClientException | IllegalArgumentException error) {
            return Result.error("暂时无法读取可选模型");
        }
    }

    @PutMapping("/conversations/{conversationId}/model")
    public Result<Map<String, String>> saveModel(
            @PathVariable Long conversationId,
            @RequestBody ModelSelection selection
    ) {
        Long userId = currentUserId();
        if (userId == null) {
            return Result.error("请先登录");
        }

        if (selection.modelId() == null || selection.modelId().length() > 191) {
            return Result.error("模型选项无效");
        }

        String modelId = selection.modelId();
        if (!modelId.isEmpty()) {
            try {
                if (!isSelectable(modelId)) {
                    return Result.error("当前模型不可选");
                }
            } catch (RestClientException | IllegalArgumentException error) {
                return Result.error("暂时无法读取可选模型");
            }
        }

        int matched = conversationMapper.updateSelectedModel(conversationId, userId, modelId);
        if (matched == 0 && !modelId.equals(conversationMapper.findSelectedModel(conversationId, userId))) {
            return Result.error("会话不存在或无权操作");
        }

        return Result.success(Map.of("selectedModelId", modelId));
    }

    private boolean isSelectable(String modelId) {
        return modelCatalog.list(false).stream().anyMatch(option -> modelId.equals(option.id()));
    }
    private Long currentUserId() {
        Map<String, Object> claims = ThreadLocalUtil.get();
        return claims == null || claims.get("id") == null
                ? null
                : Long.valueOf(claims.get("id").toString());
    }

    public record ModelSelection(String modelId) {}
}