package com.ligg.service.music;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

/**
 * 在配置的音乐目录中安全解析音频文件。
 *
 * 数据库只保存相对于 music.storage.root 的路径；
 * 本服务负责检查该路径，避免读取根目录之外的任意本机文件。
 */
@Service
public class MusicFileService {

    /**
     * 当前支持的音频扩展名。
     * 扩展名检查用于拒绝非音频文件，不代替文件内容格式校验。
     */
    private static final Set<String> ALLOWED_EXTENSIONS =
            Set.of(".mp3", ".wav", ".flac", ".ogg");

    /**
     * application.yml 中配置的音乐文件根目录。
     * 该目录可由 MUSIC_STORAGE_ROOT 环境变量覆盖。
     */
    @Value("${music.storage.root}")
    private String storageRoot;

    /**
     * 解析并验证歌曲文件路径。
     *
     * @param storedPath 数据库中保存的相对路径，例如歌曲文件名
     * @return 已验证的规范文件路径，供后端流式读取
     * @throws ResponseStatusException 路径无效或文件不可用时抛出
     */
    public Path resolveAudioFile(String storedPath) {
        if (storedPath == null || storedPath.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "歌曲音频文件未配置"
            );
        }

        String normalizedInput = storedPath.trim();

        /*
         * 旧测试数据可能是 test://... 这样的占位地址。
         * 数据库路径不允许包含 URI scheme，防止被误当成真实文件地址。
         */
        if (normalizedInput.contains("://")) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "歌曲音频文件尚未上传"
            );
        }

        try {
            Path relativePath = Path.of(normalizedInput);

            /*
             * 数据库只允许保存相对路径。
             * 绝对路径会绕过配置根目录，因此直接拒绝。
             */
            if (relativePath.isAbsolute()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "音频路径必须是相对路径"
                );
            }

            Path configuredRoot = Path.of(storageRoot)
                    .toAbsolutePath()
                    .normalize();

            /*
             * 先做词法规范化并确认路径仍在配置目录内。
             * 这会拒绝包含 .. 并试图离开根目录的路径。
             */
            Path candidate = configuredRoot.resolve(relativePath)
                    .normalize();

            if (!candidate.startsWith(configuredRoot)) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "音频路径超出存储目录范围"
                );
            }

            String filename = candidate.getFileName() == null
                    ? ""
                    : candidate.getFileName().toString()
                    .toLowerCase(Locale.ROOT);

            boolean supported = ALLOWED_EXTENSIONS.stream()
                    .anyMatch(filename::endsWith);

            if (!supported) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "音频文件格式不受支持"
                );
            }

            /*
             * toRealPath 会解析符号链接。
             * 再比较真实路径，防止根目录里的链接指向目录外文件。
             */
            Path realRoot = configuredRoot.toRealPath();
            Path realFile = candidate.toRealPath();

            if (!realFile.startsWith(realRoot)
                    || !Files.isRegularFile(realFile)
                    || !Files.isReadable(realFile)) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "音频文件不存在或不可读取"
                );
            }

            return realFile;

        } catch (InvalidPathException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "音频路径格式无效"
            );
        } catch (IOException exception) {
            /*
             * 根目录或文件不存在、无法解析时，对调用方统一返回 404，
             * 不把服务器本地路径或文件系统异常暴露出去。
             */
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "音频文件不存在或不可读取"
            );
        }
    }
}