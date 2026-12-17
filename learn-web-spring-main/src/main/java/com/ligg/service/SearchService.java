package com.ligg.service;
import com.ligg.dto.SearchUserDto;
import com.ligg.pojo.PageBean;
import com.ligg.pojo.Video;
import com.ligg.pojo.Anime;
/**
 * 视频搜索业务接口。
 */
public interface SearchService {

    /**
     * 根据标题关键词分页搜索视频。
     */
    PageBean<Video> search(
            String keyword,
            Integer pageNum,
            Integer pageSize
    );


    PageBean<SearchUserDto> searchUsers(
            String keyword,
            Integer pageNum,
            Integer pageSize
    );

    /**
     * 根据番剧标题分页搜索番剧。
     */
    PageBean<Anime> searchAnime(
            String keyword,
            Integer pageNum,
            Integer pageSize
    );
}