package com.huzhongiui.service;

import com.huzhongiui.entity.Person;

import java.util.List;

public interface PersonService {
    Person registe(Person person);

    Person get(Integer id);

    List<Person> getPersonList(String phoneVal);

    void addBatch(List<Person> personList);
}
