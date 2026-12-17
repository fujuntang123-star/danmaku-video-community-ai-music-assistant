package com.ligg.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 用户搜索结果，只返回公开展示所需的资料。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SearchUserDto {

    private Long id;
    private String username;
    private String nickname;
    private String userPic;
    private String introduction;
    private Long fansCount;
    private Long videoCount;
}