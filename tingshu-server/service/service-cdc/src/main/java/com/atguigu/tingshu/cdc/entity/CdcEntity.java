package com.atguigu.tingshu.cdc.entity;

import lombok.Data;

import javax.persistence.Column;


/**
 * @author love_ovo
 * @ClassName CdcEntity.java
 * @createTime 2025年07月13日 22:21:00
 */
@Data
public class CdcEntity {
    @Column(name = "id")
    private Long id;  // 我们只需要监听到表中的id字段。所以只用定义一个属性就可以
}
