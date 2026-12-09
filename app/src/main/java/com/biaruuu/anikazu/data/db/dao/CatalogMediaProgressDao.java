package com.biaruuu.anikazu.data.db.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.biaruuu.anikazu.extensions.data.CatalogMediaProgress;

import java.util.List;

@Dao
public interface CatalogMediaProgressDao {

	@Insert(onConflict = OnConflictStrategy.REPLACE)
	void insert(CatalogMediaProgress progress);

	@Query("SELECT * FROM media_progress WHERE global_id = :globalId")
	CatalogMediaProgress get(String globalId);

	@Query("SELECT * FROM media_progress WHERE (';;;' || IFNULL(lists, '') || ';;;') LIKE '%;;;' || :list || ';;;%'")
	List<CatalogMediaProgress> getAllFromList(String list);
}