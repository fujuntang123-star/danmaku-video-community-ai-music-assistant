package com.ligg.mapper;
import com.ligg.dto.SearchUserDto;
import com.ligg.pojo.Anime;
import com.ligg.pojo.Video;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 搜索相关数据库访问接口。
 */
@Mapper
public interface SearchMapper {

    /**
     * 根据视频标题查询，关联返回发布者资料。
     * SQL 在 SearchMapper.xml 中实现。
     */
    List<Video> search(@Param("keyword") String keyword);

    List<SearchUserDto> searchUsers(@Param("keyword") String keyword);

    /**
     * 根据番剧标题搜索番剧。
     * SQL 在 SearchMapper.xml 中实现。
     */
    List<Anime> searchAnime(@Param("keyword") String keyword);
}