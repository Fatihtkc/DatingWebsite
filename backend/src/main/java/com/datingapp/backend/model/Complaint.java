package com.datingapp.backend.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.AllArgsConstructor;
import java.time.LocalDateTime;
import java.util.List;

@Entity
@Table(
    name = "complaints",
    indexes = {
        @Index(name = "idx_complaint_date_id", columnList = "complaint_date, id"),
        @Index(name = "idx_complaint_complainant", columnList = "complainant_id"),
        @Index(name = "idx_complaint_complained", columnList = "complained_id")
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Complaint {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "complainant_id")
    private User complainant;
    
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "complained_id")
    private User complained;
    
    @Column(length = 1000) // V4 (A9)
    private String reason;

    private LocalDateTime complaintDate;

    /** V10 (F11): OPEN until a moderator resolves it. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private com.datingapp.backend.enums.ComplaintStatus status = com.datingapp.backend.enums.ComplaintStatus.OPEN;

    private LocalDateTime resolvedAt;

    /** The staff account that resolved it: table and id (ids repeat across the account tables). */
    @Enumerated(EnumType.STRING)
    @Column(name = "resolved_by_type")
    private com.datingapp.backend.enums.Role resolvedByType;

    @Column(name = "resolved_by_id")
    private Long resolvedById;

    /** V17: the outcome; null while open and for complaints resolved earlier (they may have a note). */
    @Enumerated(EnumType.STRING)
    private com.datingapp.backend.enums.ComplaintResolution resolution;

    @Column(name = "resolution_note", length = 1000)
    private String resolutionNote;

    /** V14: PROFILE (the report form) or CHAT_PHOTO (a reported chat photo; its copy is the evidence). */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private com.datingapp.backend.enums.ComplaintCategory category = com.datingapp.backend.enums.ComplaintCategory.PROFILE;

    /** V14: the reported chat message (no foreign key: the conversation can be deleted later). */
    @Column(name = "message_id")
    private Long messageId;

    @OneToMany(mappedBy = "complaint", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ComplaintImage> images;

    public void addImage(ComplaintImage image) {
        images.add(image);
        image.setComplaint(this);
    }
}
