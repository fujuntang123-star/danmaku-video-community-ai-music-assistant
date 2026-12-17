package com.ligg.service.impl;

import com.ligg.mapper.VideoMapper;
import com.ligg.pojo.Video;
import com.ligg.service.VideoService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import com.ligg.mapper.user.VideoActionMapper;
import java.util.List;
import java.util.concurrent.TimeUnit;


/**
 * 视频查询业务实现。
 */
@Slf4j
@Service
public class VideoServiceImpl implements VideoService {

    // 将视频列表转换为 JSON，或从 JSON 还原列表
    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private VideoActionMapper videoActionMapper;

    // 读取和保存视频列表缓存
    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private VideoMapper videoMapper;

    /**
     * 查询视频详情，并统计该视频的点赞、收藏和投币数。
     */
    @Override
    public Video findById(Long id) {
        Video video = videoMapper.findById(id);

        // 视频不存在时不查询操作记录
        if (video == null) {
            return null;
        }

        // 从操作记录表统计总数，刷新页面后计数也能保持正确
        video.setLikesCount(
                videoActionMapper.countVideoAction(id, "like")
        );
        video.setFavoriteCount(
                videoActionMapper.countVideoAction(id, "favorite")
        );
        video.setCoinCount(
                videoActionMapper.countVideoAction(id, "coin")
        );

        return video;
    }
    /**
     * 查询视频列表。
     * 沿用原项目：缓存未命中时查数据库，并缓存一小时。
     */
    @Override
    public List<Video> list() {
        // 首页和相关推荐共用这个缓存键
        String cacheKey = "video";

        String cachedJson =
                redisTemplate.opsForValue().get(cacheKey);

        if (cachedJson != null) {
            try {
                // 明确指定：还原为列表，列表中的元素类型为 Video
                return objectMapper.readValue(
                        cachedJson,
                        objectMapper.getTypeFactory()
                                .constructCollectionType(
                                        List.class,
                                        Video.class
                                )
                );
            } catch (Exception e) {
                // 缓存转换失败，继续查询数据库
                log.warn("视频列表缓存解析失败，改查数据库", e);
            }
        }

        // 没有可用缓存时，查询 MySQL
        List<Video> videos = videoMapper.list();

        try {
            // 将查询结果转换成 JSON，保存一小时
            redisTemplate.opsForValue().set(
                    cacheKey,
                    objectMapper.writeValueAsString(videos),
                    1,
                    TimeUnit.HOURS
            );
        } catch (Exception e) {
            // 缓存写入失败，仍返回已经查到的视频列表
            log.warn("视频列表缓存写入失败", e);
        }

        return videos;
    }

}
