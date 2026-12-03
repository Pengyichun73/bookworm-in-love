package com.peng.tingshu.user.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface WebUserRoleMapper {

    @Select("SELECT r.role_code FROM user_role r JOIN user_info u ON u.id = r.user_id "
            + "WHERE r.user_id = #{userId} AND u.status = '1' AND u.is_deleted = 0")
    List<String> findRoles(@Param("userId") Long userId);
}
