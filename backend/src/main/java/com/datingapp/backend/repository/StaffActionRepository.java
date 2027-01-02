package com.datingapp.backend.repository;

import com.datingapp.backend.model.StaffAction;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface StaffActionRepository extends JpaRepository<StaffAction, Long> {

    Page<StaffAction> findAllByOrderByIdDesc(Pageable pageable);
}
