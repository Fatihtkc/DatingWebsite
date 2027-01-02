package com.datingapp.backend.repository;

import com.datingapp.backend.model.AccountDecision;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AccountDecisionRepository extends JpaRepository<AccountDecision, Long> {

    List<AccountDecision> findTop50ByUserIdOrderByIdDesc(Long userId);
}
