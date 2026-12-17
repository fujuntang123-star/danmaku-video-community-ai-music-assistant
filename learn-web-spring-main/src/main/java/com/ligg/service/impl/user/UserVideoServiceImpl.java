package com.ligg.service.impl.user;

import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.ligg.mapper.user.UserVideoMapper;
import com.ligg.pojo.PageBean;
import com.ligg.pojo.Video;
import com.ligg.service.User.UserVideoService;
import com.ligg.utils.ThreadLocalUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.ligg.mapper.anime.AnimeMapper;
import com.ligg.service.FileUploadService;
/**
 * 用户视频管理业务实现。
 */
@Slf4j
@Service
public class UserVideoServiceImpl implements UserVideoService {

    @Autowired
    private UserVideoMapper userVideoMapper;

    // 用于发布成功后清除首页视频和用户资料缓存
    @Autowired
    private StringRedisTemplate redisTemplate;
    @Autowired
    private AnimeMapper animeMapper;

    @Autowired
    private FileUploadService fileUploadService;
    /**
     * 根据登录身份查询当前用户的视频，并封装分页结果。
     */
    @Override
    public PageBean<Video> list(
            Integer pageNum,
            Integer pageSize,
            Integer categoryId,
            String state
    ) {
        // 用户 ID 来自已经验证的登录信息
        Map<String, Object> claims = ThreadLocalUtil.get();
        Long userId = Long.valueOf(String.valueOf(claims.get("id")));

        try {
            // 设置分页，紧接着执行需要分页的 Mapper 查询
            PageHelper.startPage(pageNum, pageSize);

            List<Video> videos = userVideoMapper.list(
                    userId,
                    categoryId,
                    state
            );

            // 沿用原项目：分页插件返回的列表实际是 Page 对象
            Page<Video> page = (Page<Video>) videos;

            PageBean<Video> result = new PageBean<>();

            // 全部匹配记录的数量，供前端计算总页数
            result.setTotal(page.getTotal());

            // 本次查询所在页的视频
            result.setItems(page.getResult());

            return result;
        } finally {
            // 确保本次分页上下文被清理
            PageHelper.clearPage();
        }
    }

    /**
     * 发布视频。
     * 发布者身份取自登录信息，不能由前端指定。
     */
    @Override
    public void add(Video video) {
        Map<String, Object> claims = ThreadLocalUtil.get();

        Long userId = Long.valueOf(String.valueOf(claims.get("id")));
        String username = String.valueOf(claims.get("username"));

        // 覆盖请求中的用户 ID，确保视频归属于当前登录用户
        video.setUserId(userId);

        // 先写入 MySQL；失败时异常会交给全局异常处理
        userVideoMapper.add(video);

        try {
            // 清除首页视频列表和当前用户的资料缓存
            // 下次查询时，重新从数据库读取最新内容
            redisTemplate.delete(List.of(
                    "video",
                    "userInfo:" + username,
                    "user:" + username
            ));
        } catch (Exception e) {
            // 视频已经保存，缓存清理失败不应误报为发布失败
            log.warn("视频已发布，但相关缓存清理失败", e);
        }
    }

    /**
     * 判断视频是否属于当前登录用户。
     */
    @Override
    public Boolean listByUserId(Video video) {
        Map<String, Object> claims = ThreadLocalUtil.get();
        Long userId = Long.valueOf(String.valueOf(claims.get("id")));

        // 查询数据库中真正的视频发布者
        Video savedVideo = userVideoMapper.findById(video);

        // 原项目这里没有处理空结果，补上检查，避免空指针异常
        if (savedVideo == null) {
            return false;
        }

        // 比较用户 ID 的数值，不能使用 == 比较两个 Long 对象
        return userId.equals(savedVideo.getUserId());
    }

    /**
     * 更新投稿资料，并在事务提交后清理不再使用的旧文件。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Video video) {
        Map<String, Object> claims = ThreadLocalUtil.get();

        Long userId = Long.valueOf(String.valueOf(claims.get("id")));
        String username = String.valueOf(claims.get("username"));

        // 锁定记录，同时读取更新前的封面和视频地址
        Video oldVideo = userVideoMapper.findByIdForUpdate(video.getId());

        if (oldVideo == null || !userId.equals(oldVideo.getUserId())) {
            throw new IllegalArgumentException("视频不存在或您没有权限编辑");
        }

        // 保存新地址前，记录哪些资源确实发生了变化
        boolean coverChanged =
                !Objects.equals(oldVideo.getCover(), video.getCover());
        boolean videoChanged =
                !Objects.equals(oldVideo.getVideoUrl(), video.getVideoUrl());

        // 所有者身份始终从登录信息获取
        video.setUserId(userId);
        userVideoMapper.update(video);

        // 数据库提交后再清缓存和旧文件，避免事务回滚却删掉文件
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            redisTemplate.delete(List.of(
                                    "video",
                                    "userInfo:" + username,
                                    "user:" + username
                            ));
                        } catch (Exception e) {
                            log.warn("视频已修改，但相关缓存清理失败", e);
                        }

                        if (coverChanged) {
                            deleteFileIfUnreferenced(oldVideo.getCover(), false);
                        }

                        if (videoChanged) {
                            deleteFileIfUnreferenced(
                                    oldVideo.getVideoUrl(),
                                    true
                            );
                        }
                    }
                }
        );
    }


    /**
     * 删除视频及关联数据。
     * 多条数据库删除操作放在一个事务中，任何一步失败都回滚。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public String delete(Long id) {
        Map<String, Object> claims = ThreadLocalUtil.get();

        Long userId = Long.valueOf(String.valueOf(claims.get("id")));
        String username = String.valueOf(claims.get("username"));

        // 查询并锁定目标视频，直到本次事务结束
        Video savedVideo = userVideoMapper.findByIdForUpdate(id);

        if (savedVideo == null) {
            return "该视频已经不存在";
        }

        // 必须先验证发布者，再删除任何关联数据
        if (!userId.equals(savedVideo.getUserId())) {
            return "您没有权限删除该视频";
        }

        // 普通评论和回复都保存在 comments 表，按视频 ID 一起删除
        userVideoMapper.deleteCommentsByVideoId(id);

        // 删除该视频的弹幕
        userVideoMapper.deleteBarrageByVideoId(id);

        // 最后删除视频记录，并再次通过 SQL 限制发布者身份
        int affectedRows = userVideoMapper.delete(id, userId);

        if (affectedRows != 1) {
            // 抛出异常，让前面的评论、弹幕删除操作一起回滚
            throw new IllegalStateException("视频删除失败");
        }

        // 数据库事务提交成功后，再清除相关缓存
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            redisTemplate.delete(List.of(
                                    "video",
                                    "userInfo:" + username,
                                    "user:" + username
                            ));
                        } catch (Exception e) {
                            // 数据已经删除，缓存问题不应误报为删除失败
                            log.warn("视频已删除，但相关缓存清理失败", e);
                        }
                        // 数据库提交后，再检查和清理不再被引用的云端文件
                        deleteFileIfUnreferenced(savedVideo.getCover(), false);
                        deleteFileIfUnreferenced(savedVideo.getVideoUrl(), true);
                    }
                }
        );

        return null;
    }

    /**
     * 只有数据库中已没有其他引用时，才删除七牛云文件。
     */
    private void deleteFileIfUnreferenced(
            String fileUrl,
            boolean videoFile
    ) {
        if (fileUrl == null || fileUrl.isBlank()) {
            return;
        }

        try {
            // 现有查询会检查视频、番剧、剧集、头像等记录是否仍引用此地址
            if (animeMapper.countFileReferences(fileUrl) > 0) {
                log.info("文件仍被其他内容引用，保留云端文件：{}", fileUrl);
                return;
            }

            if (videoFile) {
                fileUploadService.deleteVideo(fileUrl);
            } else {
                fileUploadService.deleteImage(fileUrl);
            }
        } catch (Exception e) {
            // 数据库记录已经删除，云端清理失败时记录日志，后续可排查
            log.error("视频已删除，但七牛云文件清理失败：{}", fileUrl, e);
        }
    }
}