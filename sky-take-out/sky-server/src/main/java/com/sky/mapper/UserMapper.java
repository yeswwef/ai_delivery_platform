package com.sky.mapper;

import com.sky.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Map;

@Mapper
public interface UserMapper {
    @Select("select * from user where openid = #{openid}")
    User getByOpenid(String openid);

    @Select("select * from user where username = #{username}")
    User getByUsername(String username);

    void insert(User user);

    @Select("select * from user where id = #{id}")
    User getById(Long id);

    @Update("update user set name = #{name}, phone = #{phone}, avatar = #{avatar} where id = #{id}")
    int updateProfile(User user);

    @Update("update user set password = #{password} where id = #{id}")
    int updatePassword(@org.apache.ibatis.annotations.Param("id") Long id,
                       @org.apache.ibatis.annotations.Param("password") String password);

    @Update("update user set avatar = #{avatar} where id = #{id}")
    int updateAvatar(@org.apache.ibatis.annotations.Param("id") Long id,
                     @org.apache.ibatis.annotations.Param("avatar") String avatar);
}
