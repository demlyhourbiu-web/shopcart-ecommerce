package com.example.myproject.twd.repository;

import com.example.myproject.twd.entity.PasswordResetToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {

    Optional<PasswordResetToken> findFirstByEmailAndPurposeAndUsedFalseOrderByCreatedAtDesc(String email, String purpose);

    Optional<PasswordResetToken> findByResetTokenHashAndPurposeAndUsedFalse(String resetTokenHash, String purpose);

    List<PasswordResetToken> findByEmailAndPurposeAndUsedFalse(String email, String purpose);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update PasswordResetToken t set t.used = true where t.email = :email and t.used = false")
    void markAllUsed(@Param("email") String email);
}