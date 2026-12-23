package com.datingapp.backend.service.impl;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.UniqueConstraintViolationException;
import com.datingapp.backend.model.AccountEmail;
import com.datingapp.backend.repository.AccountEmailRepository;
import com.datingapp.backend.repository.ManagerRepository;
import com.datingapp.backend.repository.ModeratorRepository;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.security.EmailNormalizer;
import com.datingapp.backend.service.AccountEmailService;

import lombok.RequiredArgsConstructor;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

@Service
@RequiredArgsConstructor
public class AccountEmailServiceImpl implements AccountEmailService {

    static final String IN_USE = "Email is already in use";

    private final UserRepository userRepository;
    private final ModeratorRepository moderatorRepository;
    private final ManagerRepository managerRepository;
    private final AccountEmailRepository accountEmailRepository;

    @Override
    @Transactional(readOnly = true)
    public boolean isInUse(String email){
        return isInUseByAnotherAccount(email, null, null);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isInUseByAnotherAccount(String email, Role accountType, Long accountId){
        String candidate = EmailNormalizer.normalize(email);
        if(candidate == null || candidate.isEmpty()){
            return false;
        }

        boolean registered = accountEmailRepository.findById(candidate)
            .filter(row -> !(row.getAccountType() == accountType && Objects.equals(row.getAccountId(), accountId))).isPresent();

        boolean user = userRepository.findFirstByEmailIgnoreCase(candidate)
            .filter(u -> !(accountType == Role.USER && u.getId().equals(accountId))).isPresent();
        boolean moderator = moderatorRepository.findFirstByEmailIgnoreCase(candidate)
            .filter(m -> !(accountType == Role.MODERATOR && m.getId().equals(accountId))).isPresent();
        boolean manager = managerRepository.findFirstByEmailIgnoreCase(candidate)
            .filter(m -> !(accountType == Role.MANAGER && m.getId().equals(accountId))).isPresent();

        return registered || user || moderator || manager;
    }

    // MANDATORY: these only make sense inside the transaction that writes the account itself, so the account
    // and its registry row commit or roll back together.

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void register(String email, Role accountType, Long accountId){
        insert(new AccountEmail(EmailNormalizer.normalize(email), accountType, accountId));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void change(Role accountType, Long accountId, String newEmail){
        String normalized = EmailNormalizer.normalize(newEmail);
        AccountEmail current = accountEmailRepository.findByAccountTypeAndAccountId(accountType, accountId).orElse(null);
        if(current != null && current.getEmail().equals(normalized)){
            return;
        }
        if(current != null){
            accountEmailRepository.delete(current);
            accountEmailRepository.flush();
        }
        insert(new AccountEmail(normalized, accountType, accountId));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void release(Role accountType, Long accountId){
        accountEmailRepository.deleteByAccount(accountType, accountId);
    }

    /**
     * Inserts now (not at commit) so a conflict surfaces here as 409. If another transaction holds the same
     * address uncommitted, InnoDB makes this one wait for it, then fail: the database serialises the race.
     */
    private void insert(AccountEmail row){
        if(accountEmailRepository.existsById(row.getEmail())){
            throw new UniqueConstraintViolationException(IN_USE);
        }
        try{
            accountEmailRepository.saveAndFlush(row);
        } catch(DataIntegrityViolationException e){
            throw new UniqueConstraintViolationException(IN_USE);
        }
    }
}
