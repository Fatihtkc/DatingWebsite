package com.datingapp.backend.service.impl;

import com.datingapp.backend.dto.complaint.ComplaintCreateDTO;
import com.datingapp.backend.dto.complaint.ComplaintDTO;
import com.datingapp.backend.enums.ComplaintCategory;
import com.datingapp.backend.enums.ComplaintStatus;
import com.datingapp.backend.exception.BadRequestException;
import com.datingapp.backend.exception.ConflictException;
import com.datingapp.backend.model.Message;
import com.datingapp.backend.repository.MessageRepository;
import com.datingapp.backend.service.ConversationService;
import com.datingapp.backend.exception.FieldValidationException;
import com.datingapp.backend.exception.ResourceNotFoundException;
import com.datingapp.backend.mapper.ComplaintMapper;
import com.datingapp.backend.model.Complaint;
import com.datingapp.backend.model.ComplaintImage;
import com.datingapp.backend.model.User;
import com.datingapp.backend.projection.ComplaintProjection;
import com.datingapp.backend.repository.ComplaintImageRepository;
import com.datingapp.backend.repository.ComplaintRepository;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.ComplaintService;
import com.datingapp.backend.service.FileDeletionService;
import com.datingapp.backend.service.FileStorageService;
import com.datingapp.backend.service.FileUploadResult;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
public class ComplaintServiceImpl implements ComplaintService{

    private final ComplaintRepository complaintRepository;
    private final ComplaintImageRepository complaintImageRepository;
    private final UserRepository userRepository;
    private final ComplaintMapper complaintMapper;
    private final FileStorageService storage;
    private final FileDeletionService fileDeletionService;
    private final Clock clock;
    private final ConversationService conversationService;
    private final MessageRepository messageRepository;

    @Override
    @Transactional(readOnly = true)
    public Page<ComplaintDTO> getComplaints(ComplaintStatus status, ComplaintCategory category, Pageable pageable){

        // The query fixes the order (newest first); a client sort would break the native ORDER BY.
        Page<ComplaintProjection> page = complaintRepository.findComplaintProjections(status != null ? status.name() : "",
            category != null ? category.name() : "",
            PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));

        Map<Long, List<String>> evidence = evidenceOf(page.getContent().stream().map(ComplaintProjection::getId).toList());

        return page.map(projection -> complaintMapper.toDTO(projection, evidence.getOrDefault(projection.getId(), List.of())));
    }

    @Override
    @Transactional(readOnly = true)
    public ComplaintDTO getComplaint(Long id){

        ComplaintProjection projection = complaintRepository.findComplaintProjectionById(id);

        if(projection == null){
            throw new ResourceNotFoundException("Complaint not found with id: " + id);
        }

        return complaintMapper.toDTO(projection, evidenceOf(List.of(id)).getOrDefault(id, List.of()));
    }

    @Override
    @Transactional
    public ComplaintDTO createComplaint(Long complainantId, ComplaintCreateDTO dto, List<MultipartFile> files){

        // F11: nobody reports themselves (checked before anything is stored).
        if(complainantId.equals(dto.getComplainedId())){
            throw new FieldValidationException("complainedId", "You can't report yourself.");
        }

        User complainant = userRepository.findById(complainantId).orElseThrow(() -> new ResourceNotFoundException("Complainant not found"));
        User complained = userRepository.findById(dto.getComplainedId())
            .filter(found -> !found.isDeleted())
            .orElseThrow(() -> new ResourceNotFoundException("Complained user not found"));

        Complaint complaint = new Complaint();
        complaint.setComplainant(complainant);
        complaint.setComplained(complained);
        complaint.setReason(dto.getReason());
        complaint.setComplaintDate(LocalDateTime.now(clock));
        complaint.setStatus(ComplaintStatus.OPEN);
        if(complaint.getImages() == null){
            complaint.setImages(new ArrayList<>());
        }

        if(files != null && !files.isEmpty()){
            for (MultipartFile file : files){
                // Not sent to Rekognition (Phase 7, F11): evidence of explicit content must still be reportable.
                // Only staff can ever read these files (MediaController).
                FileUploadResult result = storage.storeEvidenceFile(file);
                ComplaintImage image = new ComplaintImage();
                image.setImageUrl(result.url());
                complaint.addImage(image);
            }
        }

        Complaint savedComplaint = complaintRepository.saveAndFlush(complaint);

        return getComplaint(savedComplaint.getId());
    }

    @Override
    @Transactional
    public ComplaintDTO reportChatPhoto(Long reporterId, Long conversationId, Long messageId, String reason){

        // Membership and no block either way (404 otherwise), like reading the history.
        conversationService.getConversationForUser(conversationId, reporterId);

        Message message = messageRepository.findById(messageId)
            .filter(found -> found.getConversation().getId().equals(conversationId))
            .filter(found -> Boolean.TRUE.equals(found.getIsImage()) && found.getImageUrl() != null)
            .orElseThrow(() -> new ResourceNotFoundException("Photo not found"));

        User sender = message.getSender();
        if (sender.getId().equals(reporterId)){
            throw new BadRequestException("You can't report your own photo.");
        }
        if (sender.isDeleted()){
            throw new ResourceNotFoundException("Photo not found");
        }
        if (complaintRepository.existsByComplainantIdAndMessageId(reporterId, messageId)){
            throw new ConflictException("You have already reported this photo.");
        }

        User reporter = userRepository.findById(reporterId).orElseThrow(() -> new ResourceNotFoundException("Complainant not found"));

        // The evidence is a copy: the chat photo itself is deleted with the conversation (a block, an account
        // deletion), the complaint keeps its own file, readable by staff only (complaint_images).
        String evidenceUrl = storage.copyAsEvidence(message.getImageUrl()).url();
        try{
            Complaint complaint = new Complaint();
            complaint.setComplainant(reporter);
            complaint.setComplained(sender);
            complaint.setReason(reason == null || reason.isBlank() ? null : reason.trim());
            complaint.setComplaintDate(LocalDateTime.now(clock));
            complaint.setStatus(ComplaintStatus.OPEN);
            complaint.setCategory(ComplaintCategory.CHAT_PHOTO);
            complaint.setMessageId(messageId);
            complaint.setImages(new ArrayList<>());
            ComplaintImage image = new ComplaintImage();
            image.setImageUrl(evidenceUrl);
            complaint.addImage(image);

            Complaint saved = complaintRepository.saveAndFlush(complaint);
            return getComplaint(saved.getId());
        } catch (RuntimeException e){
            // Nothing refers to the copy when the report is not saved (for example a concurrent duplicate).
            storage.deleteFile(evidenceUrl);
            throw e;
        }
    }

    @Override
    @Transactional
    public ComplaintDTO resolveComplaint(Long id, CustomUserDetails staff, com.datingapp.backend.enums.ComplaintResolution resolution){

        Complaint complaint = complaintRepository.findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException("Complaint not found with id: " + id));

        if(complaint.getStatus() != ComplaintStatus.RESOLVED){
            complaint.setStatus(ComplaintStatus.RESOLVED);
            complaint.setResolvedAt(LocalDateTime.now(clock));
            complaint.setResolvedByType(staff.getRole());
            complaint.setResolvedById(staff.getId());
            complaint.setResolution(resolution);
            complaintRepository.saveAndFlush(complaint);
        }

        return getComplaint(id);
    }

    @Override
    @Transactional
    public void deleteComplaint(Long id){

        Complaint complaint = complaintRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Complaint not found with id: " + id));

        // Phase 7: the evidence files go too (outbox, after commit), instead of staying on disk (F11).
        List<String> evidence = complaint.getImages() == null ? List.of()
            : complaint.getImages().stream().map(ComplaintImage::getImageUrl).toList();
        fileDeletionService.schedule(evidence);

        complaintRepository.delete(complaint);
    }

    private Map<Long, List<String>> evidenceOf(List<Long> complaintIds){
        if(complaintIds.isEmpty()){
            return Map.of();
        }
        return complaintImageRepository.findByComplaintIds(complaintIds).stream()
            .filter(image -> image.getImageUrl() != null)
            .collect(Collectors.groupingBy(image -> image.getComplaint().getId(),
                Collectors.mapping(ComplaintImage::getImageUrl, Collectors.toList())));
    }
}
