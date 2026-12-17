package com.ligg.service.impl;

import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.ligg.mapper.SearchMapper;
import com.ligg.pojo.PageBean;
import com.ligg.pojo.Video;
import com.ligg.service.SearchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ligg.dto.SearchUserDto;
import java.util.List;
import com.ligg.pojo.Anime;
/**
 * 视频搜索业务实现。
 */
@Service
public class SearchServiceImpl implements SearchService {

    @Autowired
    private SearchMapper searchMapper;

    /**
     * 查询匹配的视频，并封装分页结果。
     */
    @Override
    public PageBean<Video> search(
            String keyword,
            Integer pageNum,
            Integer pageSize
    ) {
        try {
            // 设置分页后，立即执行需要分页的查询
            PageHelper.startPage(pageNum, pageSize);

            List<Video> videos = searchMapper.search(keyword);

            // 与前面的视频管理分页一致
            Page<Video> page = (Page<Video>) videos;

            PageBean<Video> result = new PageBean<>();

            // 匹配关键词的视频总数
            result.setTotal(page.getTotal());

            // 当前页的视频
            result.setItems(page.getResult());

            return result;
        } finally {
            // 确保分页上下文被清理
            PageHelper.clearPage();
        }
    }


    /**
     * 查询匹配用户，并封装分页结果。
     */
    @Override
    public PageBean<SearchUserDto> searchUsers(
            String keyword,
            Integer pageNum,
            Integer pageSize
    ) {
        try {
            // 设置分页后，立即执行用户查询
            PageHelper.startPage(pageNum, pageSize);

            List<SearchUserDto> users = searchMapper.searchUsers(keyword);
            Page<SearchUserDto> page = (Page<SearchUserDto>) users;

            PageBean<SearchUserDto> result = new PageBean<>();
            result.setTotal(page.getTotal());
            result.setItems(page.getResult());

            return result;
        } finally {
            // 避免分页上下文影响后续查询
            PageHelper.clearPage();
        }
    }


    /**
     * 查询匹配番剧，并封装分页结果。
     */
    @Override
    public PageBean<Anime> searchAnime(
            String keyword,
            Integer pageNum,
            Integer pageSize
    ) {
        try {
            // 设置分页后，立即执行番剧查询
            PageHelper.startPage(pageNum, pageSize);

            List<Anime> animeList = searchMapper.searchAnime(keyword);
            Page<Anime> page = (Page<Anime>) animeList;

            PageBean<Anime> result = new PageBean<>();
            result.setTotal(page.getTotal());
            result.setItems(page.getResult());

            return result;
        } finally {
            // 清理分页上下文，避免影响后续查询
            PageHelper.clearPage();
        }
    }
}