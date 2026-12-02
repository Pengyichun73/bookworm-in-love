package com.huzhongiui.mapper;

import com.huzhongiui.entity.Person;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface PersonMapper {

    Integer insert(Person person);

    Person selectById(Integer id);

    List<Person> queryList(String phoneVal);

    Integer insertBatch(List<Person> list);

    Integer insertPhoneKeyworkds(Integer personId, String phoneKey);

    Integer insertPhoneKeyworkdsBatch(List<Map<String, Object>> list);

    List<Person> queryByPhoneEncrypt(@Param("phoneVal") String phoneVal);
}
