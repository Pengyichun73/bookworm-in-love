package com.peng.tingshu.es.demo.entity;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.elasticsearch.annotations.Document;
import org.springframework.data.elasticsearch.annotations.Field;
import org.springframework.data.elasticsearch.annotations.FieldType;

/**
 * @author love_ovo
 * @ClassName Person.java
 * @createTime 2025年07月02日 23:39:00
 */
@Document(indexName = "person")
@Data
public class Person {

    @Id
    private Long id;
    @Field(name = "name",type = FieldType.Text,index = true,analyzer = "ik_smart")
    private String name;
    @Field(name = "age",type = FieldType.Integer,index = true)
    private Integer age;
    @Field(name = "address",type = FieldType.Text,index = true,analyzer = "ik_smart")
    private String address;
}
