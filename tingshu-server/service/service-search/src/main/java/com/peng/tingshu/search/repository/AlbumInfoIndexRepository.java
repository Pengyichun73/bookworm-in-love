package com.peng.tingshu.search.repository;

import com.peng.tingshu.model.album.AlbumInfo;
import com.peng.tingshu.model.search.AlbumInfoIndex;
import org.springframework.data.repository.CrudRepository;
import org.springframework.stereotype.Repository;

/**
 * @author love_ovo
 * @ClassName AlbumInfoIdexRepository.java
 * @createTime 2025年07月04日 16:30:00
 */
@Repository
public interface AlbumInfoIndexRepository extends CrudRepository<AlbumInfoIndex, Long> {

}
