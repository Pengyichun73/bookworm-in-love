package com.huzhongiui.controller;

import com.huzhongiui.aop.annotation.NeedDecrypt;
import com.huzhongiui.aop.annotation.NeedEncrypt;
import com.huzhongiui.entity.Person;
import com.huzhongiui.service.PersonService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.*;


@RestController
@RequestMapping("/person")
@Slf4j
public class PersonController {


    @Autowired
    private PersonService personService;

    @PostMapping("/registe")
    @NeedEncrypt
    public Person add(@RequestBody Person person, Model model) {
        System.out.println(person);
        Person result = this.personService.registe(person);
        log.info("//增加person执行完成");
        return result;
    }
    @PostMapping("/addBatch")
    public String addBatch() {
        List<Person> list = this.personData();
        this.personService.addBatch(list);
        return String.valueOf(System.currentTimeMillis());
    }
    private List<Person> personData() {
        List<Person> list = new ArrayList<>();
        Person person;
        List<String> bornData = this.bornData();
        for (int i = 0; i < 1000; i++) {
            person = new Person();
            person.setLoginNo(String.valueOf(10000 + i));
            person.setUserName(this.randomUserName());
            person.setAddress("河南省郑州市");
            person.setCard("411329" + bornData.get(i) + (1000 + i));
            person.setPhoneNumber("155" + (6000 + i) + (2000 + i));
            person.setSex("男");
            person.setHouseNumber(String.valueOf(3000 + i));
            list.add(person);
        }
        return list;
    }

    private String randomUserName() {
        String[] firstName = {"赵", "钱", "孙", "李", "张", "王", "李", "赵", "马"};
        Random random = new Random();
        String s1 = firstName[random.nextInt(firstName.length)];
        return s1 + "先生";
    }

    private List<String> bornData() {
        String startDateStr = "20000101";
        SimpleDateFormat simpleDateFormat = new SimpleDateFormat("yyyyMMdd");
        Date startDate = null;
        try {
            startDate = simpleDateFormat.parse(startDateStr);
        } catch (ParseException e) {
            e.printStackTrace();
        }
        Random random = new Random();
        int maxYear = 10;
        int maxDay = 365;
        Calendar instance = Calendar.getInstance();
        List<String> list = new ArrayList<>();
        for (int i = 0; i < 1000; i++) {
            instance.setTime(startDate);
            instance.add(Calendar.YEAR, random.nextInt(maxYear));
            instance.add(Calendar.DAY_OF_YEAR, random.nextInt(maxDay));
            Date time = instance.getTime();
            String tmpDate = simpleDateFormat.format(time);
            list.add(tmpDate);
        }
        return list;
    }

    @GetMapping("/list")
    @NeedDecrypt
    public List<Person> getPerson(String phoneVal) {
        List<Person> persons = this.personService.getPersonList(phoneVal);
        log.info("//查询person列表执行完成");
        return persons;
    }

    @GetMapping("/{id}")
    @NeedDecrypt
    public Person get(@PathVariable Integer id, String phoneVal) {
        Person person = this.personService.get(id);
        log.info("//查询person详情执行完成");
        return person;
    }
}
