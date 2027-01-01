package com.datingapp.backend.repository;

import com.datingapp.backend.model.ComplaintImage;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Phase 7: lets MediaController recognise a complaint's evidence file by its URL. */
public interface ComplaintImageRepository extends JpaRepository<ComplaintImage, Long> {

    boolean existsByImageUrl(String imageUrl);

    /** F11: every evidence image of the given complaints, in upload order (one query per page). */
    @Query("SELECT i FROM ComplaintImage i WHERE i.complaint.id IN :complaintIds ORDER BY i.id ASC")
    List<ComplaintImage> findByComplaintIds(@Param("complaintIds") Collection<Long> complaintIds);
}
