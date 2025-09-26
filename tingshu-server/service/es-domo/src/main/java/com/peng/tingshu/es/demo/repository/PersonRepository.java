package com.peng.tingshu.es.demo.repository;

import com.peng.tingshu.es.demo.entity.Person;
import org.springframework.data.repository.CrudRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * @author love_ovo
 * @ClassName PersonRepository.java
 * @createTime 2025年07月02日 23:40:00
 */
/**
 * 此注解用于标识该接口为 Spring Data 仓库组件。
 * 在 Spring 框架中，@Repository 注解通常用于标注数据访问层的组件，
 * 它能将数据访问层的异常转换为 Spring 统一的异常体系，方便异常处理。
 * 同时，Spring 容器会自动扫描并管理带有此注解的组件，将其纳入 Spring 上下文。
 */
@Repository
public interface PersonRepository extends CrudRepository<Person, Long> {


    /**
     * 查询名字包含张三的文档信息(定义一个方法)
     * findXXX 或者getXXX 未来data底层才会用代理对象做实现 反之 没有实现
     */
    Person getByNameContains(String name);

    /**
     * 查询名字叫张三且年龄是18的文档信息
     */
    Person findByNameEqualsAndAgeEquals(String name, Integer age);

    /**
     * 查询地址包含市的模糊查询
     */
    List<Person> findByAddressContains(String address);

}
