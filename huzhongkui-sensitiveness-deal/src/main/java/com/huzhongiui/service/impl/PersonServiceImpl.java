package com.huzhongiui.service.impl;

import com.huzhongiui.aop.annotation.NeedEncrypt;
import com.huzhongiui.entity.Person;
import com.huzhongiui.mapper.PersonMapper;
import com.huzhongiui.service.PersonService;
import com.huzhongiui.util.EncryptAndDecryptUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class PersonServiceImpl implements PersonService {

    @Autowired
    private PersonMapper personMapper;

    @Override
    public Person registe(Person person) {
        this.personMapper.insert(person);
        String phone = EncryptAndDecryptUtils.decrypt(person.getPhoneNumber());
        String phoneKeywords = this.phoneKeywords(phone);
        this.personMapper.insertPhoneKeyworkds(person.getId(), phoneKeywords);
        return person;
    }

    @Override
    public Person get(Integer id) {
        Person person = personMapper.selectById(id);
        return person;
    }

    @Override
    public List<Person> getPersonList(String phoneVal) {
        if (phoneVal != null) {
            return this.personMapper.queryByPhoneEncrypt(EncryptAndDecryptUtils.encrypt(phoneVal));
        }
        return this.personMapper.queryList(phoneVal);
    }

    @Override
    @NeedEncrypt
    public void addBatch(List<Person> personList) {
        this.personMapper.insertBatch(personList);
        List<Map<String, Object>> list = new ArrayList<>();
        for (Person person : personList) {
            String phone = EncryptAndDecryptUtils.decrypt(person.getPhoneNumber());
            String phoneKeywords = this.phoneKeywords(phone);
            Map<String, Object> map = new HashMap<>();
            map.put("personId", person.getId());
            map.put("phoneKey", phoneKeywords);
            list.add(map);
        }
        this.personMapper.insertPhoneKeyworkdsBatch(list);
    }

    private String phoneKeywords(String phone) {
        String keywords = this.keywords(phone, 4);
        System.out.println(keywords.length());
        return keywords;
    }

    //分词组合加密
    private String keywords(String word, int len) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < word.length(); i++) {
            int start = i;
            int end = i + len;
            String sub1 = word.substring(start, end);
            sb.append(EncryptAndDecryptUtils.encrypt(sub1));
            if (end == word.length()) {
                break;
            }
        }
        return sb.toString();
    }


}
