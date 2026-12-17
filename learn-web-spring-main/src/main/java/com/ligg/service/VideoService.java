package com.ligg.service;

import com.ligg.pojo.Video;

import java.util.List;

/**
 * 视频业务接口。
 */
public interface VideoService {

    /**
     * 根据视频 ID 查询视频及发布者信息。
     */
    Video findById(Long id);

    List<Video> list();
}