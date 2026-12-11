package com.peng.tingshu.search.repository;

import com.peng.tingshu.model.search.SuggestIndex;
import org.springframework.data.repository.CrudRepository;
import org.springframework.stereotype.Repository;


@Repository
public interface SuggestIndexRepository extends CrudRepository<SuggestIndex, String> {
}
