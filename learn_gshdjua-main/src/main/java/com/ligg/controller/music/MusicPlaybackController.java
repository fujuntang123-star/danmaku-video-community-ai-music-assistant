package com.ligg.controller.music;

import com.ligg.mapper.music.AudioMapper;
import com.ligg.pojo.music.Audio;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

/**
 * 接收 8080 后端转发的歌曲播放记录。
 *
 * 请求流程：
 * 1. 浏览器发生真实播放事件后，请求已登录的 8080 后端。
 * 2. 8080 从已验证的登录凭证取得 userId。
 * 3. 8080 携带共享内部密钥和 userId 调用本接口。
 * 4. 本接口确认请求来自可信后端后，写入 user_audio_play。
 *
 * 浏览器不能直接调用本接口来指定 userId，否则可能伪造其他用户的播放记录。
 */
@RestController
@RequestMapping("/internal/music")
public class MusicPlaybackController {

    /**
     * 用于写入播放次数的数据库访问接口。
     * recordPlay 会按 user_id、audio_id 和当天日期累计播放次数。
     */
    private final AudioMapper audioMapper;

    /**
     * 8080 与 8082 之间的共享内部密钥。
     *
     * 该值由服务端环境变量 AGENT_CONTEXT_API_KEY 注入，
     * 不应返回给前端，也不应写入浏览器请求体。
     */
    @Value("${AGENT_CONTEXT_API_KEY:}")
    private String contextApiKey;

    /**
     * 通过构造器注入歌曲 Mapper，避免控制器自行创建数据库连接。
     */
    public MusicPlaybackController(AudioMapper audioMapper) {
        this.audioMapper = audioMapper;
    }

    /**
     * 为指定登录用户记录一次歌曲播放。
     *
     * 请求地址：POST /internal/music/play-record
     * 请求头：X-Agent-Context-Key，由 8080 后端提供
     * 请求体示例：{"userId":79,"audioId":3}
     *
     * 注意：userId 只可信于已认证的 8080 后端请求；
     * 不要从浏览器直接传来的 userId 建立播放记录。
     *
     * @param body 由 8080 后端转发的用户 ID 和歌曲 ID
     * @param suppliedKey 请求头中携带的内部认证密钥
     * @return 写入成功标记和歌曲 ID
     */
    @PostMapping("/play-record")
    public Map<String, Object> recordPlay(
            @RequestBody Map<String, Object> body,
            @RequestHeader(value = "X-Agent-Context-Key", required = false)
            String suppliedKey
    ) {
        /*
         * 先验证调用方，再读取和使用请求体中的 userId。
         * 缺少密钥、服务端未配置密钥或密钥不一致时一律拒绝，
         * 防止外部请求冒充 8080 后端写入任意用户的播放记录。
         */
        if (!isAuthorized(suppliedKey)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "内部播放记录请求认证失败"
            );
        }

        /*
         * 该接口只接受正整数 ID。
         * userId 应由 8080 从当前登录凭证中取得；
         * audioId 则来自实际播放的歌曲。
         */
        int userId = positiveInteger(body.get("userId"), "userId");
        int audioId = positiveInteger(body.get("audioId"), "audioId");

        /*
         * 在写播放记录之前确认歌曲存在。
         * 这样无效 audioId 会返回 404，而不是依赖数据库外键异常。
         * findDetailById 仅用于存在性检查，本接口不会返回歌曲路径。
         */
        Audio audio = audioMapper.findDetailById(audioId);
        if (audio == null) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "歌曲不存在"
            );
        }

        /*
         * 写入一次真实播放事件。
         * Mapper 使用当天日期作为唯一键的一部分：
         * 同一用户当天再次播放同一首歌时，play_count 加一；
         * 到了新的一天，则新增一条每日记录。
         */
        audioMapper.recordPlay(userId, audioId);

        /*
         * 只返回写入状态和歌曲 ID，不回传用户资料或文件存储路径。
         */
        return Map.of(
                "recorded", true,
                "audioId", audioId
        );
    }

    /**
     * 使用恒定时间比较校验内部密钥，避免直接字符串比较带来的时序差异。
     *
     * 如果任一端没有配置密钥，本接口保持拒绝状态，
     * 避免误配置时退化成不受保护的写入接口。
     *
     * @param suppliedKey 8080 请求头提供的密钥
     * @return 密钥已配置且两端一致时返回 true
     */
    private boolean isAuthorized(String suppliedKey) {
        if (contextApiKey == null
                || contextApiKey.isBlank()
                || suppliedKey == null) {
            return false;
        }

        return MessageDigest.isEqual(
                contextApiKey.getBytes(StandardCharsets.UTF_8),
                suppliedKey.getBytes(StandardCharsets.UTF_8)
        );
    }

    /**
     * 将请求体中的 ID 转成正整数。
     *
     * 参数名会放入错误信息，方便区分 userId 与 audioId 的输入问题。
     * 此处只做格式和范围检查；用户身份的真实性由内部密钥和 8080
     * 从登录凭证取得 userId 的流程共同保证。
     *
     * @param value 请求体中的原始值
     * @param fieldName 字段名称，用于返回明确的参数错误
     * @return 校验后的正整数 ID
     */
    private int positiveInteger(Object value, String fieldName) {
        final int parsed;

        try {
            parsed = Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    fieldName + " 必须是正整数"
            );
        }

        if (parsed < 1) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    fieldName + " 必须是正整数"
            );
        }

        return parsed;
    }
}