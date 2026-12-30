package com.femcoders.tico.repository;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.femcoders.tico.entity.Label;

@Repository
public interface LabelRepository extends JpaRepository<Label, Long> {

    public Page<Label> findByNameContainingIgnoreCase(String name, Pageable pageable);

    public boolean existsByNameIgnoreCase(String name);

    public boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);

    public List<Label> findByIsActiveTrue();

}