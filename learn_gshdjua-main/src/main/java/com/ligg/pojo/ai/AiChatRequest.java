package com.ligg.pojo.ai;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
@Data
public class AiChatRequest {

    @NotBlank(message = "消息不能为空")
    @Size(max = 2000, message = "消息不能超过2000个字符")
    private String message;

    // 只接受经 8080 内部密钥认证后传来的用户 ID。
    private Long userId;
    @Size(max = 100)
    private String conversationId;
    @Size(max = 191)
    private String modelId;
    @Size(max = 2000)
    private String conversationSummary;
    // 接收前端传来的最近对话记录，最多保留 20 条。
    @Size(max = 20, message = "历史消息不能超过20条")
    private List<Map<String, String>> history = new ArrayList<>();
}