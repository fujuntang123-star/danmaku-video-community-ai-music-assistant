package com.ligg.controller.music;

import com.ligg.mapper.music.AudioMapper;
import com.ligg.pojo.music.Audio;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import com.ligg.service.music.MusicFileService;
import org.springframework.http.MediaType;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaTypeFactory;
/**
 * 提供歌曲基础资料查询接口。
 * 这里只返回歌曲元数据，不返回音频文件和歌词存储路径。
 */
@RestController
@RequestMapping("/music/songs")
public class MusicCatalogController {

    private final AudioMapper audioMapper;
    private final MusicFileService musicFileService;

    /**
     * 注入歌曲数据库访问接口和本地音频文件校验服务。
     */
    public MusicCatalogController(
            AudioMapper audioMapper,
            MusicFileService musicFileService
    ) {
        this.audioMapper = audioMapper;
        this.musicFileService = musicFileService;
    }

    /**
     * 根据歌曲 ID 查询详情。
     * 请求地址：GET /music/songs/{audioId}
     */
    @GetMapping("/{audioId}")
    public ResponseEntity<Map<String, Object>> getSongDetail(
            @PathVariable Integer audioId
    ) {
        // 歌曲 ID 必须是正整数。
        if (audioId == null || audioId < 1) {
            return ResponseEntity.badRequest().body(
                    Map.of("message", "歌曲 ID 必须是正整数")
            );
        }

        // 从数据库查询歌曲。
        Audio audio = audioMapper.findDetailById(audioId);

        // 查不到时返回 404，不暴露数据库内部信息。
        if (audio == null) {
            return ResponseEntity.notFound().build();
        }

        // 只组装前端需要的安全字段。
        Map<String, Object> song = new LinkedHashMap<>();
        song.put("id", audio.getId());
        song.put("songName", audio.getSongName());
        song.put("singer", audio.getSinger());
        song.put("genre", audio.getGenre());
        song.put("source", audio.getSource());
        song.put("introduction", audio.getIntroduction());

        return ResponseEntity.ok(song);
    }


    /**
     * 根据歌曲 ID 流式返回音频文件。
     *
     * 浏览器可使用 Range 请求分段读取音频，支持播放器进度拖动。
     * Spring MVC 会把 Resource 的 Range 请求转换为 206 Partial Content。
     * 响应只包含音频流，不会暴露数据库路径或服务器本地路径。
     */
    @GetMapping("/{audioId}/audio")
    public ResponseEntity<Resource> streamAudio(
            @PathVariable Integer audioId
    ) {
        // 拒绝无效 ID，避免对数据库执行无意义查询。
        if (audioId == null || audioId < 1) {
            return ResponseEntity.badRequest().build();
        }

        // 从数据库读取内部使用的相对路径；不把它放进响应 JSON。
        String storedPath = audioMapper.findAudioPathById(audioId);
        if (storedPath == null || storedPath.isBlank()) {
            return ResponseEntity.notFound().build();
        }

        // 只允许读取配置根目录内、存在且格式受支持的音频文件。
        java.nio.file.Path audioPath =
                musicFileService.resolveAudioFile(storedPath);
        Resource resource = new FileSystemResource(audioPath);

        // 根据扩展名选择音频 MIME 类型；无法识别时使用通用二进制类型。
        MediaType mediaType = MediaTypeFactory
                .getMediaType(resource)
                .orElse(MediaType.APPLICATION_OCTET_STREAM);

        return ResponseEntity.ok()
                .contentType(mediaType)
                // 告知浏览器该响应支持按字节范围读取。
                .header("Accept-Ranges", "bytes")
                .body(resource);
    }
}