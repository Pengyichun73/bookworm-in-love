package com.huzhongiui.entity;

import com.huzhongiui.aop.annotation.DecryptField;
import com.huzhongiui.aop.annotation.EncryptField;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;


@Slf4j
@Data
public class Person {
 private Integer id;
 private String userName;
 private String loginNo;
 private String sex;
 private String address;

 @EncryptField
 @DecryptField(open = true,start = 3,offset = 4)
 private String phoneNumber; // 手机号

 @EncryptField
 @DecryptField(open = true,start = 6,offset = 8)
 private String card; // 身份证号

 @EncryptField
 @DecryptField(open = false,start = 0,offset = 3)
 private String houseNumber;
}
